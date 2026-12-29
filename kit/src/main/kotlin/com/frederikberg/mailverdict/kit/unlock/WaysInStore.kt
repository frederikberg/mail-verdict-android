package com.frederikberg.mailverdict.kit.unlock

import com.frederikberg.mailverdict.contract.ApproveRequest
import com.frederikberg.mailverdict.contract.PersonDevice
import com.frederikberg.mailverdict.contract.ProofRequest
import com.frederikberg.mailverdict.contract.UnlockState
import com.frederikberg.mailverdict.contract.WaitingDevice
import com.frederikberg.mailverdict.kit.api.getUnlockState
import com.frederikberg.mailverdict.kit.api.letDeviceIn
import com.frederikberg.mailverdict.kit.api.listWaitingDevices
import com.frederikberg.mailverdict.kit.api.proveDevice
import com.frederikberg.mailverdict.kit.api.refuseDevice
import com.frederikberg.mailverdict.kit.live.LiveEvent
import com.frederikberg.mailverdict.kit.live.LiveInvalidation
import com.frederikberg.mailverdict.kit.net.ApiClient
import com.frederikberg.mailverdict.kit.net.ApiError
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** When the ways-in card may show again, remembered per server across starts. */
interface WaysInCardMemory {
    fun hiddenUntilMs(serverOrigin: String): Long

    fun hideUntil(
        serverOrigin: String,
        atMs: Long,
    )
}

class InMemoryWaysInCardMemory : WaysInCardMemory {
    private val until = HashMap<String, Long>()

    override fun hiddenUntilMs(serverOrigin: String): Long = until[serverOrigin] ?: 0

    override fun hideUntil(
        serverOrigin: String,
        atMs: Long,
    ) {
        until[serverOrigin] = atMs
    }
}

data class WaysInState(
    val unlock: UnlockState? = null,
    /** Devices that ask to be let in, oldest first. */
    val waiting: List<WaitingDevice> = emptyList(),
    /** Those the person has seen the question for; they are not asked about again by themselves, the Security page keeps them. */
    val putOff: Set<String> = emptySet(),
    /** Shown while only one way in is proven: this phone lost would mean the mailbox lost. */
    val showsCard: Boolean = false,
) {
    /** The device the app asks about by itself. */
    val asking: WaitingDevice? get() = waiting.firstOrNull { it.id !in putOff }
}

/** How letting a device in ended. */
sealed interface LettingIn {
    data object LetIn : LettingIn

    data object WrongDigits : LettingIn

    /** The request ended meanwhile: the other device shows new digits when it asks again. */
    data object Over : LettingIn

    data object NotConfirmed : LettingIn

    data class Failed(
        val sentence: String,
    ) : LettingIn
}

/**
 * What the whole app needs to know of the person's ways in, one instance per connection: whether a device waits to
 * be let in, and whether the one card about ways back in shows. It also does what nobody has to see: unlocks a server
 * that would like the keys, and shows about once a month that this phone's way in still opens.
 */
class WaysInStore(
    private val api: ApiClient,
    private val prover: DeviceProver,
    private val access: DeviceAccess,
    private val serverOrigin: String,
    private val card: WaysInCardMemory,
    private val nowMs: () -> Long = System::currentTimeMillis,
) {
    private val _state = MutableStateFlow(WaysInState())
    val state: StateFlow<WaysInState> = _state.asStateFlow()

    /** On connecting and on every return to the front. */
    suspend fun load() {
        val answer = orNull { api.getUnlockState() } ?: return
        _state.update { it.copy(unlock = answer) }
        judgeCard()
        if (answer.wanted || answer.locked) access.unlock(noticedLocked = answer.locked)
        if (answer.device?.proofDue == true) drill()
        loadWaiting()
    }

    private suspend fun drill() {
        try {
            prover.prove(reason = null) { api.proveDevice(ProofRequest("drill", it)) }
        } catch (_: ApiError) {
            // Still due, so the next return to the front asks again.
        } catch (_: DeviceKeyStoreException) {
            // The same.
        }
    }

    private suspend fun loadWaiting() {
        val devices = orNull { api.listWaitingDevices() } ?: return
        _state.update { it.copy(waiting = devices, putOff = it.putOff intersect devices.map { d -> d.id }.toSet()) }
    }

    private suspend fun <T> orNull(read: suspend () -> T): T? =
        try {
            read()
        } catch (_: ApiError) {
            null
        }

    suspend fun follow(events: Flow<List<LiveEvent>>) =
        events.collect { batch ->
            val concerns =
                batch.any {
                    it.invalidation is LiveInvalidation.DeviceAsksToBeLetIn ||
                        it.invalidation is LiveInvalidation.DevicesChanged ||
                        it.invalidation is LiveInvalidation.Resync
                }
            if (concerns) load()
        }

    // Letting a device in

    /** Shown once, however the person leaves the question. */
    fun putOff(device: WaitingDevice) = _state.update { it.copy(putOff = it.putOff + device.id) }

    /** Asked for from the Security page. */
    fun askAgain(device: WaitingDevice) = _state.update { it.copy(putOff = it.putOff - device.id) }

    /** A notification about a waiting device was opened: it is asked about whether or not it was before. */
    suspend fun askAboutAll() {
        loadWaiting()
        _state.update { it.copy(putOff = emptySet()) }
    }

    suspend fun letIn(
        device: WaitingDevice,
        digits: String,
    ): LettingIn =
        try {
            prover.prove(
                "Let ${device.shownName} in",
                device.copy,
            ) { api.letDeviceIn(device.id, ApproveRequest(digits, it)) }
            _state.update { it.copy(waiting = it.waiting.filterNot { d -> d.id == device.id }) }
            LettingIn.LetIn
        } catch (_: NotConfirmed) {
            LettingIn.NotConfirmed
        } catch (_: DeviceKeyStoreException) {
            LettingIn.Failed("This phone could not read its part of the lock. Try again.")
        } catch (e: ApiError) {
            when {
                e is ApiError.Detail && e.detail == WRONG_DIGITS -> {
                    // The third wrong entry ends the request.
                    loadWaiting()
                    if (_state.value.waiting.any { it.id == device.id }) LettingIn.WrongDigits else LettingIn.Over
                }
                e.isTransportChanged || e.statusCode == NOT_FOUND -> {
                    loadWaiting()
                    LettingIn.Over
                }
                else -> LettingIn.Failed(e.userMessage)
            }
        }

    /** False when the server did not hear the no: the request then ends by itself after its ten minutes. */
    suspend fun refuse(device: WaitingDevice): Boolean {
        val heard = orNull { api.refuseDevice(device.id) } != null
        if (heard) _state.update { it.copy(waiting = it.waiting.filterNot { d -> d.id == device.id }) }
        return heard
    }

    // The card

    /** A Mail Key saved a minute ago is not asked for at once. */
    fun wasJustSetUp() = hideCard(FIRST_QUIET_MS)

    fun later() = hideCard(LATER_QUIET_MS)

    private fun hideCard(forMs: Long) {
        card.hideUntil(serverOrigin, nowMs() + forMs)
        judgeCard()
    }

    private fun judgeCard() =
        _state.update {
            val waysIn = it.unlock?.waysIn
            it.copy(
                showsCard = waysIn != null && waysIn.proven < 2 && nowMs() >= card.hiddenUntilMs(serverOrigin),
            )
        }

    companion object {
        const val FIRST_QUIET_MS = 24L * 3600 * 1000
        const val LATER_QUIET_MS = 7 * FIRST_QUIET_MS
        private const val WRONG_DIGITS = "wrong_digits"
        private const val NOT_FOUND = 404
    }
}

/** "Firefox on the laptop", or what kind of device it is. */
val WaitingDevice.shownName: String get() = shownDeviceName(label, kind)

val PersonDevice.shownName: String get() = shownDeviceName(label, kind)

private fun shownDeviceName(
    label: String?,
    kind: String,
): String = label?.takeIf { it.isNotBlank() } ?: if (kind == "phone") "a phone" else "a browser"
