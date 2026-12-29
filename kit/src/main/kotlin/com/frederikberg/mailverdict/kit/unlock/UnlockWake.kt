package com.frederikberg.mailverdict.kit.unlock

import com.frederikberg.mailverdict.contract.ContractJson
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.Serializable
import java.util.Base64

/**
 * What a server sends when everything restarted at once and nobody's device has unlocked it yet. Locked, the
 * server cannot seal an alert: the phone's content key is among what it lost. So this one push carries no secret
 * and says only what it is.
 */
enum class UnlockWake {
    /** Nothing is shown, whatever comes of it. */
    Silent,

    /** Shown without a sound: the phone most likely settles it by itself. */
    Quiet,

    /** The person is asked to open the app if this one does not settle it either. */
    Plain,

    ;

    /** The notification once [outcome] is known; null when the phone ran out of time first. */
    fun notice(outcome: UnlockOutcome?): UnlockNotice? =
        when {
            this == Silent -> null
            outcome is UnlockOutcome.Unlocked ->
                UnlockNotice("Mail is arriving again. There is nothing to do.", isQuiet = true)
            this == Quiet && outcome != UnlockOutcome.Refused ->
                UnlockNotice("Catching up after a restart. This continues by itself.", isQuiet = true)
            else -> UnlockNotice("Open MailVerdict to keep receiving mail.", isQuiet = this == Quiet)
        }

    @Serializable
    private class Wire(
        val v: Int = 0,
        val wake: String? = null,
        val step: String? = null,
    )

    companion object {
        /** The one tag of the whole ladder: a later step replaces an earlier one, and it is how the notice is taken back. */
        const val TAG = "mv-unlock"

        private const val KEYS = "keys"

        /** The wake in a push's blob, or null. A sealed alert starts with its version byte, never with a brace, so the two cannot be mistaken for each other. */
        fun ofBlob(blob: String?): UnlockWake? {
            val wire =
                runCatching {
                    ContractJson.decodeFromString(Wire.serializer(), Base64.getDecoder().decode(blob).decodeToString())
                }.getOrNull() ?: return null
            return if (wire.v == 1) of(wire.wake, wire.step) else null
        }

        /** An unknown step still is a wake; asking plainly is the safe reading. */
        fun of(
            wake: String?,
            step: String?,
        ): UnlockWake? =
            if (wake != KEYS) null else entries.firstOrNull { it.name.equals(step, ignoreCase = true) } ?: Plain

        /**
         * Unlocks every server this phone is set up on, since the push does not say which one asks; normally there is
         * one. Answers the worst outcome; a phone set up on none can do nothing.
         */
        suspend fun unlockAll(
            store: DeviceKeyStore,
            unlocker: KeyUnlocker,
            timeoutMs: Long = PER_REQUEST_MS,
        ): UnlockOutcome {
            val keys =
                try {
                    store
                        .rings()
                        .values
                        .mapNotNull { it.current }
                        .filter { it.stage.opens }
                } catch (_: DeviceKeyStoreException) {
                    return UnlockOutcome.Unavailable
                }
            if (keys.isEmpty()) return UnlockOutcome.Refused
            val outcomes = coroutineScope { keys.map { async { unlocker.unlock(it, false, timeoutMs) } }.awaitAll() }
            return outcomes.firstOrNull { it is UnlockOutcome.Refused }
                ?: outcomes.firstOrNull { it is UnlockOutcome.Unavailable }
                ?: outcomes.first()
        }

        private const val PER_REQUEST_MS = 6_000L
    }
}

data class UnlockNotice(
    val body: String,
    /** No sound, and no lighting up the screen. */
    val isQuiet: Boolean,
)
