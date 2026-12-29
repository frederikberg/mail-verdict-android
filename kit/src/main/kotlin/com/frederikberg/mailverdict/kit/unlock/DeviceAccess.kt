package com.frederikberg.mailverdict.kit.unlock

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.withTimeoutOrNull

/** What the connection learnt about the server's keys, for whoever shows it. */
enum class DeviceAccessEvent {
    /** The server answered that it holds no keys of this person. This phone is already unlocking it. */
    Locked,

    /** It has them again. */
    Unlocked,

    /**
     * This phone's way in opens, and still the server does not count its session for the person who is signed in: it may be
     * the way into a mailbox that was set aside meanwhile.
     */
    NotCounted,

    /** This phone has no way in any more, or none yet: set-up decides what comes next. */
    Refused,
}

/**
 * The second proof beside the sign-in: the device session every request carries, and the unlocking that keeps
 * a person from ever meeting a locked server.
 *
 * Single-flight: however many requests find the server locked at once, it is unlocked once and all of them go on.
 * The work runs in [scope], so a caller that gives up waiting does not end it for the others.
 */
class DeviceAccess(
    private val serverOrigin: String,
    private val store: DeviceKeyStore,
    private val unlocker: KeyUnlocker,
    private val scope: CoroutineScope,
    private val onEvent: (DeviceAccessEvent) -> Unit = {},
) {
    /** Read at send time by the request factory. */
    @Volatile
    var session: String? = storedSession()
        private set

    private val lock = Any()
    private var unlocking: Deferred<UnlockOutcome>? = null
    private var renewing: Deferred<UnlockOutcome>? = null
    private var saidLocked = false

    /**
     * [noticedLocked] when the server said it is locked, which is what the person may see; without it this is the
     * quiet precaution after a wake.
     */
    suspend fun unlock(noticedLocked: Boolean = false): UnlockOutcome {
        val work =
            synchronized(lock) {
                if (noticedLocked && !saidLocked) {
                    saidLocked = true
                    onEvent(DeviceAccessEvent.Locked)
                }
                renewing?.takeIf { it.isActive }
                    ?: unlocking?.takeIf { it.isActive }
                    ?: scope.async { settle(ask(wantsSession = false)) }.also { unlocking = it }
            }
        // Joined a renewal that settled before the server was found locked: say so now.
        return work.await().also { if (it is UnlockOutcome.Unlocked) toldUnlocked() }
    }

    /** [unlock] for a caller that cannot wait: null once [patienceMs] have passed, while the unlocking itself goes on. */
    suspend fun unlockWithin(patienceMs: Long): UnlockOutcome? =
        withTimeoutOrNull(patienceMs) { unlock(noticedLocked = true) }

    /**
     * The server did not count [refused] as a session. Answers [UnlockOutcome.Unlocked] when another one is in
     * place, which the request may be repeated with.
     */
    suspend fun renewSession(refused: String?): UnlockOutcome {
        session?.takeIf { it != refused }?.let { return UnlockOutcome.Unlocked(it) }
        return comeIn()
    }

    /** Unlocks with the way in now in use and takes a session for it. */
    suspend fun comeIn(): UnlockOutcome =
        synchronized(lock) {
            renewing?.takeIf { it.isActive }
                ?: scope.async { settle(ask(wantsSession = true)) }.also { renewing = it }
        }.await()

    /** The server said it has the keys again. False when nobody here was told it lacked them. */
    fun serverIsUnlocked(): Boolean = toldUnlocked()

    /** A session taken a moment ago was refused again. */
    fun sessionNotCounted() = onEvent(DeviceAccessEvent.NotCounted)

    /** Takes over what set-up stored. */
    fun reload() {
        session = storedSession()
    }

    private fun storedSession(): String? =
        try {
            store.ring(serverOrigin).current?.session
        } catch (_: DeviceKeyStoreException) {
            null
        }

    private suspend fun ask(wantsSession: Boolean): UnlockOutcome {
        val key =
            try {
                store.ring(serverOrigin).current ?: return UnlockOutcome.Refused
            } catch (_: DeviceKeyStoreException) {
                return UnlockOutcome.Unavailable
            }
        val outcome = unlocker.unlock(key, wantsSession)
        val issued = (outcome as? UnlockOutcome.Unlocked)?.session ?: return outcome
        session = issued
        try {
            store.update(serverOrigin) { ring ->
                val current = ring.current
                if (current?.openerId == key.openerId) ring.using(current.copy(session = issued)) else ring
            }
        } catch (_: DeviceKeyStoreException) {
            // It holds in memory; a failed write costs one more unlock at the next start.
        }
        return outcome
    }

    private fun settle(outcome: UnlockOutcome): UnlockOutcome {
        when (outcome) {
            is UnlockOutcome.Unlocked -> toldUnlocked()
            UnlockOutcome.Refused -> onEvent(DeviceAccessEvent.Refused)
            UnlockOutcome.Unavailable -> Unit
        }
        return outcome
    }

    private fun toldUnlocked(): Boolean =
        synchronized(lock) {
            if (!saidLocked) return false
            saidLocked = false
            onEvent(DeviceAccessEvent.Unlocked)
            true
        }

    companion object {
        /**
         * How long a read waits for the unlocking before it fails and the screen draws its saved copy. Unlocking takes
         * two short requests, so an ordinary read never notices.
         */
        const val READ_PATIENCE_MS = 1_000L
    }
}
