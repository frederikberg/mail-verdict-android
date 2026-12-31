package com.frederikberg.mailverdict.kit.unlock

import com.frederikberg.mailverdict.contract.AiProvider
import com.frederikberg.mailverdict.contract.DeviceApprovalRequest
import com.frederikberg.mailverdict.contract.DeviceIssued
import com.frederikberg.mailverdict.contract.NewDeviceRequest
import com.frederikberg.mailverdict.contract.OpenParkedRequest
import com.frederikberg.mailverdict.contract.ParkedMailbox
import com.frederikberg.mailverdict.contract.PersonStanding
import com.frederikberg.mailverdict.contract.SealedFields
import com.frederikberg.mailverdict.contract.StartOverSummary
import com.frederikberg.mailverdict.contract.UnlockState
import com.frederikberg.mailverdict.contract.WithProof
import com.frederikberg.mailverdict.kit.api.addDeviceWithMailKey
import com.frederikberg.mailverdict.kit.api.answerAiProviders
import com.frederikberg.mailverdict.kit.api.askToBeLetIn
import com.frederikberg.mailverdict.kit.api.getApprovalState
import com.frederikberg.mailverdict.kit.api.getMe
import com.frederikberg.mailverdict.kit.api.getStartOverSummary
import com.frederikberg.mailverdict.kit.api.getUnlockState
import com.frederikberg.mailverdict.kit.api.makeMailKey
import com.frederikberg.mailverdict.kit.api.openParkedMailbox
import com.frederikberg.mailverdict.kit.api.proveMailKey
import com.frederikberg.mailverdict.kit.api.setUpPerson
import com.frederikberg.mailverdict.kit.api.startOver
import com.frederikberg.mailverdict.kit.api.withdrawApproval
import com.frederikberg.mailverdict.kit.net.ApiClient
import com.frederikberg.mailverdict.kit.net.ApiError
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** One screen between the sign-in and the mailbox. */
sealed interface SetupStep {
    data object Checking : SetupStep

    /** The server or this phone's store could not answer; [sentence] says which. */
    data class Failed(
        val sentence: String,
    ) : SetupStep

    /** The person's Mail Key, shown this once. */
    data class ShowingMailKey(
        val mailKey: MailKey,
    ) : SetupStep

    /** The key shown before could not be replaced, so it still works. */
    data object MailKeyNotReplaced : SetupStep

    /** Set up elsewhere, new here. */
    data object Choosing : SetupStep

    /** The first set-up was begun on another device and never finished: there is nothing there that could let this phone in. */
    data object Unfinished : SetupStep

    /** Shows the digits another device is asked for. */
    data class Waiting(
        val request: DeviceApprovalRequest,
    ) : SetupStep

    /** The request to be let in ended without a yes. */
    data class NotLetIn(
        val expired: Boolean,
    ) : SetupStep

    /** [earlier] is the mailbox set aside that the key is for, null for the one in use. */
    data class EnteringMailKey(
        val earlier: ParkedMailbox? = null,
    ) : SetupStep

    /** No way in left: what stays and what is set aside. */
    data class NothingLeft(
        val summary: StartOverSummary,
    ) : SetupStep

    /** This phone opens a mailbox that was set aside earlier. */
    data class Reopening(
        val parked: ParkedMailbox,
    ) : SetupStep

    data object Done : SetupStep
}

/**
 * What the person did with the Mail Key on show. Copying alone does not count, a clipboard is gone with the next copy;
 * filling it in from wherever it was put does.
 */
enum class MailKeyKept {
    /** The password manager answered that it has it. */
    InPasswordManager,

    /** Written to a file the person chose, or sent to a printer. */
    OnPaper,

    /** Filled back in and accepted by the server: a proven way back in. */
    Proven,
}

data class DeviceSetupState(
    val step: SetupStep = SetupStep.Checking,
    /** Who is signed in, as the password manager files the Mail Key. */
    val account: String? = null,
    val kept: MailKeyKept? = null,
    /** The Mail Key on show takes the place of one that was on show before and may have been written down. */
    val replacesShownKey: Boolean = false,
    /** A button is waiting for the server. */
    val isBusy: Boolean = false,
    /** One sentence under the field or button the last attempt came from. */
    val problem: String? = null,
    /** The AI providers in use, for somebody who sets themselves up: the Mail Key scene asks about all of them at once. */
    val providers: List<AiProvider> = emptyList(),
    /** The answer to that, on until the person turns it off. */
    val useAi: Boolean = true,
) {
    val canContinue: Boolean get() = kept != null && !isBusy
}

/**
 * Between the sign-in and the mailbox: gives this phone its way in, or finds that it has one.
 *
 * Most of the time nothing of this is seen: a phone that holds a secret unlocks with it and is let through. The steps
 * are what is left for a person who is new, a phone that is new, or a mailbox nobody can open any more. The order
 * is the server's docs/unlock.md, *What a client does*.
 *
 * A secret is stored before it is sent anywhere. Whatever ends the app in between, the next start finds it and asks the
 * server with it, so no way in is ever made that nobody holds.
 */
class DeviceSetupStore(
    private val api: ApiClient,
    private val keys: DeviceKeyStore,
    private val access: DeviceAccess,
    private val serverUrl: String,
    private val label: String,
    private val scope: CoroutineScope,
    private val pollEveryMs: Long = 2_000,
    /** The phone is let in; [newMailKey] when this visit showed the person a Mail Key. */
    private val onDone: suspend (newMailKey: Boolean) -> Unit = {},
) {
    private val serverOrigin = ServerOrigin.of(serverUrl)
    private val _state = MutableStateFlow(DeviceSetupState())
    val state: StateFlow<DeviceSetupState> = _state.asStateFlow()

    private var polling: Job? = null
    private var showedMailKey = false

    private val step get() = _state.value.step

    // Finding out

    /** Reads where the person and this phone stand and goes as far as it can without asking. */
    suspend fun start() {
        stopPolling()
        _state.update { it.copy(step = SetupStep.Checking, problem = null) }
        try {
            goOn(offeringEarlier = true)
        } catch (e: ApiError) {
            show(SetupStep.Failed(sentence(e)))
        } catch (_: DeviceKeyStoreException) {
            show(SetupStep.Failed(STORE_PROBLEM))
        }
    }

    private suspend fun goOn(offeringEarlier: Boolean) {
        val answer = api.getUnlockState()
        loadAccount()
        val ring = keys.ring(serverOrigin)
        val own = ring.keyOf(answer.userId)
        val earlier = answer.parked.firstOrNull { ring.keyOf(it.id) != null }
        _state.update { it.copy(providers = answer.aiProviders.orEmpty()) }
        when {
            // Also while the server holds a key of its own for the person: a way in that opens is never replaced.
            answer.person != PersonStanding.New && own != null -> comeIn(own, answer)
            // Started over somewhere else, and this phone still opens what was set aside.
            offeringEarlier && earlier != null -> show(SetupStep.Reopening(earlier))
            answer.person == PersonStanding.SetUp -> show(withoutWayIn(answer))
            // A request without its answer is repeated with the same way in, which the server recognises.
            else -> setUp(answer.userId, own)
        }
    }

    private fun withoutWayIn(answer: UnlockState) = if (answer.unfinished) SetupStep.Unfinished else SetupStep.Choosing

    private suspend fun loadAccount() {
        if (_state.value.account != null) return
        val me =
            try {
                api.getMe()
            } catch (_: ApiError) {
                return
            }
        _state.update { it.copy(account = me.email ?: me.displayName) }
    }

    /** Uses a secret this phone already holds. */
    private suspend fun comeIn(
        key: DeviceKey,
        answer: UnlockState,
    ) {
        store { it.using(key) }
        when (access.comeIn()) {
            is UnlockOutcome.Unlocked ->
                if (key.stage == DeviceKey.Stage.SettingUp || key.stage == DeviceKey.Stage.ShowingMailKey) {
                    // The Mail Key made with this phone was never seen, or never kept. It cannot be read again, so a new
                    // one takes its place.
                    val wasShown = key.stage == DeviceKey.Stage.ShowingMailKey
                    try {
                        showNewMailKey(replacesShown = wasShown)
                    } catch (e: ApiError) {
                        if (!wasShown || e.isServerUnreachable) throw e
                        show(SetupStep.MailKeyNotReplaced)
                    }
                } else {
                    finish()
                }
            UnlockOutcome.Refused -> {
                store { it.forgetting(key.openerId) }
                // A person the server still holds a key for is set up from here, with nobody else to ask.
                if (answer.person == PersonStanding.SetUp) {
                    show(withoutWayIn(answer))
                } else {
                    setUp(answer.userId, own = null)
                }
            }
            UnlockOutcome.Unavailable -> throw ApiError.catchingUp()
        }
    }

    // First set-up

    private suspend fun setUp(
        userId: String,
        own: DeviceKey?,
    ) {
        val key = own?.takeIf { it.stage == DeviceKey.Stage.SettingUp } ?: newKey(userId, DeviceKey.Stage.SettingUp)
        store { it.using(key) }
        val issued =
            try {
                api.sealing(key) { api.setUpPerson(newDevice(it)) }
            } catch (e: ApiError) {
                if (e !is ApiError.Detail || e.detail != ALREADY_SET_UP) throw e
                // Another device was a moment faster.
                store { it.forgetting(key.openerId) }
                show(SetupStep.Choosing)
                return
            }
        take(issued, DeviceKey.Stage.ShowingMailKey)
        MailKey.orNull(issued.mailKey)?.let(::showMailKey) ?: showNewMailKey()
    }

    /** Sets the person up here after all; the Mail Key of the set-up nobody finished then opens nothing. */
    suspend fun setUpHere() {
        if (step is SetupStep.Unfinished) busy { setUp(api.getUnlockState().userId, own = null) }
    }

    private suspend fun showNewMailKey(replacesShown: Boolean = false) {
        val key = keys.ring(serverOrigin).current ?: throw ApiError.Detail("device_required", 403)
        val made = api.sealing(key) { api.makeMailKey(WithProof(it)) }
        setStage(DeviceKey.Stage.ShowingMailKey)
        showMailKey(MailKey.orNull(made.mailKey) ?: throw ApiError.Decoding("not a Mail Key"), replacesShown)
    }

    private fun showMailKey(
        mailKey: MailKey,
        replacesShown: Boolean = false,
    ) {
        showedMailKey = true
        _state.update {
            it.copy(
                step = SetupStep.ShowingMailKey(mailKey),
                kept = null,
                problem = null,
                replacesShownKey = replacesShown,
            )
        }
    }

    /** On to the mailbox with the key shown before, which the server did not replace. */
    fun keepEarlierShownKey() {
        if (step !is SetupStep.MailKeyNotReplaced) return
        scope.launch { busy { finish() } }
    }

    // The Mail Key on show

    fun useAi(on: Boolean) = _state.update { it.copy(useAi = on) }

    /**
     * A key put somewhere stays the key: ended before Continue, the next start goes to the mailbox instead of making
     * another one, which would turn the saved one into a key that opens nothing.
     */
    fun kept(how: MailKeyKept) {
        _state.update { if (it.kept == MailKeyKept.Proven) it else it.copy(kept = how) }
        try {
            setStage(DeviceKey.Stage.Ready)
        } catch (_: DeviceKeyStoreException) {
            // Continue stores it again, and says so when it cannot.
        }
    }

    /** The key filled back in where it was just saved: the one sure sign that it was. */
    suspend fun check(typed: String) {
        val shown = (step as? SetupStep.ShowingMailKey)?.mailKey ?: return
        val given = read(typed) ?: return
        if (given != shown) {
            _state.update { it.copy(problem = "This is another Mail Key. Only the newest one counts.") }
            return
        }
        busy {
            api.proveMailKey(given.text)
            kept(MailKeyKept.Proven)
        }
    }

    /** Goes on to the mailbox. Until the key was proven, the ways-in card asks for it another day. */
    suspend fun finishWithMailKey() {
        if (_state.value.canContinue && step is SetupStep.ShowingMailKey) {
            busy {
                sendAiAnswer()
                finish()
            }
        }
    }

    /** Lost on the way, it is asked again above the mail. */
    private suspend fun sendAiAnswer() {
        val state = _state.value
        if (state.providers.isEmpty()) return
        try {
            api.answerAiProviders(state.providers.associate { it.address to state.useAi })
        } catch (_: ApiError) {
            // The question stays open, so the mail asks it.
        }
    }

    // A new device

    suspend fun askAnotherDevice() =
        busy {
            val key = askingKey()
            val request = api.sealing(key) { api.askToBeLetIn(newDevice(it)) }
            show(SetupStep.Waiting(request))
            poll(request)
        }

    /** Back to the choice; the other device stops being asked. */
    suspend fun stopWaiting() {
        val request = (step as? SetupStep.Waiting)?.request ?: return
        stopPolling()
        show(SetupStep.Choosing)
        forgetAsking()
        try {
            api.withdrawApproval(request.id)
        } catch (_: ApiError) {
            // It ends by itself after ten minutes.
        }
    }

    fun chooseMailKey() = show(SetupStep.EnteringMailKey())

    /** Opens a mailbox set aside earlier with its Mail Key, for a phone that holds no secret for it. */
    suspend fun openEarlier(parked: ParkedMailbox) {
        show(SetupStep.EnteringMailKey(parked))
        loadAccount()
    }

    fun chooseAgain() = show(SetupStep.Choosing)

    suspend fun enter(typed: String) {
        val earlier = (step as? SetupStep.EnteringMailKey ?: return).earlier
        val given = read(typed) ?: return
        busy {
            try {
                if (earlier != null) {
                    api.openParkedMailbox(earlier.id, OpenParkedRequest(mailKey = given.text))
                    // Open now, whatever comes next: a retry must not look for it among the parked.
                    show(SetupStep.EnteringMailKey())
                }
                val key = askingKey()
                val issued = api.sealing(key) { api.addDeviceWithMailKey(newDevice(it).copy(mailKey = given.text)) }
                take(issued, DeviceKey.Stage.Ready)
                finish()
            } catch (e: ApiError) {
                if (!e.isRefusedKey) throw e
                forgetAsking()
                _state.update {
                    it.copy(
                        problem = "This Mail Key does not open this mailbox. If you made a newer one, use that.",
                    )
                }
            }
        }
    }

    /** Looks every [pollEveryMs]; a missed answer is asked for again, since the other device's yes stays with the server. */
    private fun poll(request: DeviceApprovalRequest) {
        stopPolling()
        polling =
            scope.launch {
                while (step == SetupStep.Waiting(request)) {
                    delay(pollEveryMs)
                    val answer =
                        try {
                            api.getApprovalState(request.id)
                        } catch (_: ApiError) {
                            continue
                        }
                    if (step != SetupStep.Waiting(request)) return@launch
                    when (answer) {
                        "waiting" -> Unit
                        // Kept waiting when the server does not answer: the next look tries again.
                        "approved" -> if (letIn()) return@launch
                        else -> {
                            forgetAsking()
                            show(SetupStep.NotLetIn(expired = answer == "expired"))
                        }
                    }
                }
            }
    }

    private suspend fun letIn(): Boolean {
        if (access.comeIn() !is UnlockOutcome.Unlocked) return false
        try {
            finish()
        } catch (_: DeviceKeyStoreException) {
            show(SetupStep.Failed(STORE_PROBLEM))
        }
        return true
    }

    // Nothing left, and coming back

    suspend fun showWhatStartingOverMeans() = busy { show(SetupStep.NothingLeft(api.getStartOverSummary())) }

    suspend fun startOver() {
        busy { api.startOver() }
        // The person's id is another one now, so everything is read again.
        if (_state.value.problem == null) start()
    }

    /** Opens the mailbox set aside with the secret this phone kept for it. */
    suspend fun reopen() {
        val parked = (step as? SetupStep.Reopening)?.parked ?: return
        busy {
            val key = keys.ring(serverOrigin).keyOf(parked.id) ?: return@busy
            try {
                api.sealing(key) {
                    val request =
                        OpenParkedRequest(
                            openerId = it.openerId,
                            copy = it.copy,
                            secret = it.secret,
                            classic = it.classic,
                        )
                    api.openParkedMailbox(parked.id, request)
                }
            } catch (e: ApiError) {
                if (!e.isRefusedKey) throw e
                store { it.forgetting(key.openerId) }
            }
        }
        if (_state.value.problem == null) start()
    }

    /** Leaves the earlier mailbox where it is and goes on to the one in use now. */
    suspend fun leaveEarlier() {
        if (step is SetupStep.Reopening) busy { goOn(offeringEarlier = false) }
    }

    /** The person signed out from here: a device that was asked stops being asked. */
    suspend fun abandon() {
        if (step is SetupStep.Waiting) stopWaiting()
        stopPolling()
    }

    // Shared

    private fun show(step: SetupStep) = _state.update { it.copy(step = step, problem = null) }

    private fun store(change: (DeviceKeyRing) -> DeviceKeyRing) {
        keys.update(serverOrigin, change)
        access.reload()
    }

    /** Drops a way in the server was asked to take and did not. */
    private fun forgetAsking() {
        try {
            store { ring ->
                ring.current?.takeIf { it.stage == DeviceKey.Stage.Asking }?.let { ring.forgetting(it.openerId) }
                    ?: ring
            }
        } catch (_: DeviceKeyStoreException) {
            // Replaced by the next request to be let in.
        }
    }

    private fun newKey(
        userId: String,
        stage: DeviceKey.Stage,
    ) = DeviceKey.generate(userId, serverUrl, stage)

    /** A new way in for a request to be let in, stored before it is sent. */
    private suspend fun askingKey(): DeviceKey {
        val key = newKey(api.getUnlockState().userId, DeviceKey.Stage.Asking)
        store { it.using(key) }
        return key
    }

    private fun newDevice(sealed: SealedFields) =
        NewDeviceRequest(label, sealed.openerId, sealed.copy, sealed.secret, sealed.classic)

    private fun take(
        issued: DeviceIssued,
        stage: DeviceKey.Stage,
    ) = store { ring ->
        val key = ring.current
        if (key?.openerId == issued.openerId) ring.using(key.copy(session = issued.session, stage = stage)) else ring
    }

    private fun setStage(stage: DeviceKey.Stage) =
        store { ring -> ring.current?.let { ring.using(it.copy(stage = stage)) } ?: ring }

    private suspend fun finish() {
        setStage(DeviceKey.Stage.Ready)
        show(SetupStep.Done)
        onDone(showedMailKey)
    }

    private fun stopPolling() {
        polling?.cancel()
        polling = null
    }

    private fun read(typed: String): MailKey? =
        when (val reading = MailKey.read(typed)) {
            is MailKey.Reading.Read -> reading.key
            is MailKey.Reading.Problem -> {
                _state.update { it.copy(problem = reading.message) }
                null
            }
        }

    private fun sentence(error: ApiError): String =
        when {
            error.isServerUnreachable ->
                "The server does not answer right now. Try again in a moment."
            error.statusCode == TOO_MANY -> "That was a lot of tries. Wait a few minutes."
            else -> error.userMessage
        }

    /** For what the person tapped: a failure is one sentence where they are. */
    private suspend fun busy(work: suspend () -> Unit) {
        val taken = _state.value
        if (taken.isBusy || !_state.compareAndSet(taken, taken.copy(isBusy = true, problem = null))) return
        try {
            work()
        } catch (e: ApiError) {
            _state.update { it.copy(problem = sentence(e)) }
        } catch (_: DeviceKeyStoreException) {
            _state.update { it.copy(problem = STORE_PROBLEM) }
        } finally {
            _state.update { it.copy(isBusy = false) }
        }
    }

    private companion object {
        const val ALREADY_SET_UP = "already_set_up"
        const val TOO_MANY = 429
        const val STORE_PROBLEM = "This phone could not keep its part of the lock. Restart it and try again."
    }
}
