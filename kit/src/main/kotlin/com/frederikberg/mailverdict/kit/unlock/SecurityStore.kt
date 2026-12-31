package com.frederikberg.mailverdict.kit.unlock

import com.frederikberg.mailverdict.contract.AgentKeyResponse
import com.frederikberg.mailverdict.contract.ChangeLocksRequest
import com.frederikberg.mailverdict.contract.MailKeyStanding
import com.frederikberg.mailverdict.contract.OperatorView
import com.frederikberg.mailverdict.contract.PersonDevice
import com.frederikberg.mailverdict.contract.StartOverSummary
import com.frederikberg.mailverdict.contract.UnlockHistoryEntry
import com.frederikberg.mailverdict.contract.UnlockState
import com.frederikberg.mailverdict.contract.WithProof
import com.frederikberg.mailverdict.kit.api.changeAllLocks
import com.frederikberg.mailverdict.kit.api.getOperatorView
import com.frederikberg.mailverdict.kit.api.getUnlockState
import com.frederikberg.mailverdict.kit.api.listAgentKeys
import com.frederikberg.mailverdict.kit.api.listDevices
import com.frederikberg.mailverdict.kit.api.listUnlockHistory
import com.frederikberg.mailverdict.kit.api.makeMailKey
import com.frederikberg.mailverdict.kit.api.proveMailKey
import com.frederikberg.mailverdict.kit.api.removeAgentKey
import com.frederikberg.mailverdict.kit.api.removeDevice
import com.frederikberg.mailverdict.kit.api.renameDevice
import com.frederikberg.mailverdict.kit.format.MailFormat
import com.frederikberg.mailverdict.kit.live.LiveEvent
import com.frederikberg.mailverdict.kit.live.LiveInvalidation
import com.frederikberg.mailverdict.kit.net.ApiClient
import com.frederikberg.mailverdict.kit.net.ApiError
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.time.Instant

data class SecurityState(
    val hasLoaded: Boolean = false,
    /** Why there is nothing to show; a page that has loaded once keeps what it shows. */
    val loadError: String? = null,
    val unlock: UnlockState? = null,
    /** This phone first, then the one used last. */
    val devices: List<PersonDevice> = emptyList(),
    val agentKeys: List<AgentKeyResponse> = emptyList(),
    /** The times one of the person's devices unlocked the server after a restart, newest first. */
    val restarts: List<UnlockHistoryEntry> = emptyList(),
    /** A Mail Key just made, until the person is done with it. */
    val newMailKey: MailKey? = null,
    /** It was filled in once from where it was kept. */
    val newMailKeyIsProven: Boolean = false,
    val isBusy: Boolean = false,
    /** One sentence about the last thing the person tried. */
    val problem: String? = null,
    /** What was done, where the page itself does not show it. */
    val notice: String? = null,
)

/**
 * Settings > Security: the ways back in, the devices, the Mail Key, and what happened after the server restarted. Each
 * action commits by itself and re-reads what it changed.
 */
class SecurityStore(
    private val api: ApiClient,
    private val prover: DeviceProver,
) {
    private val _state = MutableStateFlow(SecurityState())
    val state: StateFlow<SecurityState> = _state.asStateFlow()

    suspend fun load() {
        try {
            coroutineScope {
                val unlock = async { api.getUnlockState() }
                val devices = async { api.listDevices() }
                val agentKeys = async { api.listAgentKeys() }
                val history = async { api.listUnlockHistory() }
                val sorted =
                    devices.await().sortedWith(
                        compareByDescending<PersonDevice> { it.current }
                            .thenByDescending { MailFormat.parseInstant(it.lastUsedAt ?: it.createdAt) },
                    )
                val restarts = history.await().filter { it.cause == "cold_start" }
                val keys = agentKeys.await()
                val standing = unlock.await()
                _state.update {
                    it.copy(
                        hasLoaded = true,
                        loadError = null,
                        unlock = standing,
                        devices = sorted,
                        agentKeys = keys,
                        restarts = restarts,
                    )
                }
            }
        } catch (e: ApiError) {
            _state.update { if (it.hasLoaded) it else it.copy(loadError = e.userMessage) }
        }
    }

    suspend fun follow(events: Flow<List<LiveEvent>>) =
        events.collect { batch ->
            if (batch.any {
                    it.invalidation is LiveInvalidation.DevicesChanged || it.invalidation is LiveInvalidation.Resync
                }
            ) {
                load()
            }
        }

    // The Mail Key

    /** True once the server accepted the saved Mail Key, which makes it a way back in to count on. */
    suspend fun prove(typed: String): Boolean {
        val given =
            when (val reading = MailKey.read(typed)) {
                is MailKey.Reading.Read -> reading.key
                is MailKey.Reading.Problem -> {
                    _state.update { it.copy(problem = reading.message) }
                    return false
                }
            }
        return busy {
            api.saying(
                "wrong_mail_key",
                "This is another Mail Key. Only the newest one counts.",
            ) {
                proveMailKey(given.text)
            }
        }
    }

    suspend fun makeMailKey(): Boolean =
        busy {
            val made =
                try {
                    prover.prove("Make a new Mail Key") { api.makeMailKey(WithProof(it)) }
                } catch (e: ApiError) {
                    throw Said(if (e is ApiError.Transport) KEY_MAY_BE_REPLACED else KEY_NOT_REPLACED)
                }
            val mailKey = MailKey.orNull(made.mailKey) ?: throw ApiError.Decoding("not a Mail Key")
            _state.update { it.copy(newMailKey = mailKey, newMailKeyIsProven = false) }
        }

    /** The key just made, filled in from where the person put it. */
    suspend fun checkNewMailKey(typed: String) {
        val shown = _state.value.newMailKey ?: return
        val given = MailKey.orNull(typed)
        if (given != null && given != shown) {
            _state.update {
                it.copy(problem = "This is another Mail Key. The one shown here is the one that counts.")
            }
            return
        }
        if (prove(typed)) _state.update { it.copy(newMailKeyIsProven = true) }
    }

    fun doneWithNewMailKey() =
        _state.update { it.copy(newMailKey = null, newMailKeyIsProven = false, problem = null) }

    fun clearProblem() = _state.update { it.copy(problem = null) }

    // Devices

    suspend fun rename(
        device: PersonDevice,
        name: String,
    ) {
        val label = name.trim().take(MAX_LABEL)
        if (label.isEmpty() || label == device.label) return
        busy { api.renameDevice(device.id, label) }
    }

    /** For a device the person still has, or gave away in good order. */
    suspend fun remove(device: PersonDevice) {
        busy {
            api.saying(
                "last_way_in",
                "This is your last way in. Check your Mail Key or set up another device first.",
            ) { removeDevice(device.id) }
        }
    }

    /**
     * For one lost or stolen: removes it and changes every lock, so what it knew opens nothing the server stores from now
     * on.
     */
    suspend fun removeLost(device: PersonDevice) {
        busy {
            prover.prove("Remove ${device.shownName} and change all locks") {
                api.changeAllLocks(ChangeLocksRequest(listOf(device.id), it))
            }
        }
    }

    /** For when somebody may have got hold of a copy of the server or of a key: every key is replaced, every device stays. */
    suspend fun changeLocks() {
        val changed =
            busy { prover.prove("Change all locks") { api.changeAllLocks(ChangeLocksRequest(emptyList(), it)) } }
        if (changed) _state.update { it.copy(notice = "All locks are changed") }
    }

    suspend fun remove(key: AgentKeyResponse) {
        busy { api.removeAgentKey(key.id) }
    }

    /** Runs [work], and says [sentence] where the server refuses with [detail]. */
    private suspend fun ApiClient.saying(
        detail: String,
        sentence: String,
        work: suspend ApiClient.() -> Unit,
    ) = try {
        work()
    } catch (e: ApiError) {
        throw if (e is ApiError.Detail && e.detail == detail) Said(sentence) else e
    }

    private class Said(
        val sentence: String,
    ) : Exception(sentence)

    private suspend fun busy(work: suspend () -> Unit): Boolean {
        val taken = _state.value
        val started = taken.copy(isBusy = true, problem = null, notice = null)
        if (taken.isBusy || !_state.compareAndSet(taken, started)) return false
        try {
            work()
        } catch (_: NotConfirmed) {
            return false
        } catch (e: Said) {
            _state.update { it.copy(problem = e.sentence) }
            return false
        } catch (e: ApiError) {
            _state.update { it.copy(problem = e.userMessage) }
            return false
        } catch (_: DeviceKeyStoreException) {
            _state.update { it.copy(problem = "This phone could not read its part of the lock. Try again.") }
            return false
        } finally {
            _state.update { it.copy(isBusy = false) }
        }
        load()
        return true
    }

    private companion object {
        const val MAX_LABEL = 200
        const val KEY_NOT_REPLACED = "The server made no new key. The one you have still works."
        const val KEY_MAY_BE_REPLACED =
            "The server did not answer, and may have replaced your Mail Key all the same. Make a new one before you " +
                "rely on it."
    }
}

/** "What the operator can see", read each time the page opens. */
suspend fun ApiClient.operatorView(): Result<OperatorView> =
    try {
        Result.success(getOperatorView())
    } catch (e: ApiError) {
        Result.failure(e)
    }

/** The sentences of the Security page and of starting over, the same as on the web and the iPhone. */
object SecurityWords {
    fun mailKey(state: UnlockState?): String =
        when (state?.waysIn?.mailKey) {
            MailKeyStanding.Proven -> "Saved and checked"
            MailKeyStanding.Unproven -> "Made, not checked yet"
            else -> "None yet"
        }

    /** What the page says at its top about getting back in. */
    fun waysBack(state: UnlockState?): String {
        val waysIn = state?.waysIn ?: return ""
        return when {
            waysIn.custody ->
                "Not protected yet. Whoever runs this server can still open your mailbox, until you have two ways " +
                    "in of your own: this phone, and your Mail Key or a second device."
            waysIn.proven < 2 && waysIn.mailKey == MailKeyStanding.Unproven ->
                "Your Mail Key was made, but you have not checked it yet. Check it once, so that you can rely on it " +
                    "if this phone is lost, or set up a second device."
            waysIn.proven < 2 ->
                "If this phone is lost, there is no sure way back into this mailbox. " +
                    "Check your Mail Key, or set up a second device."
            else -> "You have ${waysIn.proven} ways in. Losing one of them loses nothing."
        }
    }

    /** "Last used 14:02", "Just this visit, until 18:30", and what a device that is signed in or set up lacks. */
    fun activity(
        device: PersonDevice,
        now: Instant = Instant.now(),
    ): String {
        val used = MailFormat.parseInstant(device.lastUsedAt)?.let { "Last used ${MailFormat.moment(it, now)}" }
        val until = MailFormat.parseInstant(device.expiresAt)
        return when {
            device.visit && until != null -> "Just this visit, until ${MailFormat.moment(until, now)}"
            !device.setUp ->
                "${used ?: "Not used yet"}. Signed in, not let in: it opens nothing. " +
                    "Remove it to end its notifications too."
            !device.signedIn && !device.current -> "${used ?: "Not used yet"}. Signed out"
            else -> used ?: "Not used yet"
        }
    }

    /** "03:04, unlocked by Mum's phone · waiting since 03:02". */
    fun unlockedBy(
        entry: UnlockHistoryEntry,
        devices: List<PersonDevice>,
        now: Instant = Instant.now(),
    ): String {
        val by =
            devices.firstOrNull { it.id == entry.openerId }?.shownName
                ?: when (entry.kind) {
                    "phone" -> "a phone"
                    "browser" -> "a browser"
                    "mail_key" -> "your Mail Key"
                    "agent" -> "an agent"
                    else -> "a device"
                }
        val at = MailFormat.parseInstant(entry.at)?.let { MailFormat.moment(it, now) }.orEmpty()
        val since = MailFormat.parseInstant(entry.lockedSince)?.let { " · waiting since ${MailFormat.moment(it, now)}" }
        return "$at, unlocked by $by${since.orEmpty()}"
    }

    /** "18,234 mails in 2 accounts, from your mail provider"; null for a person without an account. */
    fun comesBack(summary: StartOverSummary): String? {
        if (summary.accounts <= 0) return null
        val mails = counted(summary.atProvider.messages, "mail")
        return "$mails in ${counted(summary.accounts, "account")}, from your mail provider"
    }

    /** What exists only on this server, leaving out what there is none of. */
    fun setAside(summary: StartOverSummary): List<String> =
        listOf(
            summary.onlyHere.archivedMessages to "archived mail",
            summary.onlyHere.orders to "order",
            summary.onlyHere.rules to "rule",
            summary.onlyHere.chats to "chat",
        ).filter { it.first > 0 }.map { (count, noun) -> counted(count, noun) }

    private fun counted(
        count: Int,
        noun: String,
    ) = "%,d %s%s".format(java.util.Locale.ENGLISH, count, noun, if (count == 1) "" else "s")
}
