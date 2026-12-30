package com.frederikberg.mailverdict.kit.share

import com.frederikberg.mailverdict.contract.AccountResponse
import com.frederikberg.mailverdict.contract.OutboxCreateRequest
import com.frederikberg.mailverdict.kit.alerts.mailServerProblem
import com.frederikberg.mailverdict.kit.api.OutboxUpload
import com.frederikberg.mailverdict.kit.compose.Unaccepted
import com.frederikberg.mailverdict.kit.compose.unaccepted
import com.frederikberg.mailverdict.kit.net.ApiError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

sealed interface SharePhase {
    /** What was shared is being copied out of the app that shared it. */
    data object Reading : SharePhase

    data object Choosing : SharePhase

    data class Sending(
        val destination: ShareDestination,
        val done: Int,
        val total: Int,
    ) : SharePhase

    data class Sent(
        val destination: ShareDestination,
    ) : SharePhase

    /** Some files may have arrived already. Sending again resumes with the rest. */
    data class Failed(
        val destination: ShareDestination,
        val message: String,
    ) : SharePhase
}

data class ShareState(
    val phase: SharePhase = SharePhase.Reading,
    val items: List<ShareItem> = emptyList(),
    /** Why some of what was shared is not in [items], or null when all of it is. */
    val refusal: String? = null,
    /** The previous share ended partway through its send, with the app. */
    val previousAttemptDied: Boolean = false,
    /** Active accounts only, the one used last first. */
    val accounts: List<AccountResponse> = emptyList(),
    val accountsError: String? = null,
    val accountsLoaded: Boolean = false,
) {
    /** Why this selection cannot become a draft, or null when it can. */
    val draftRefusal: String?
        get() {
            if (items.size >
                ShareLimits.MAX_DRAFT_FILES
            ) {
                return "A draft takes up to ${ShareLimits.MAX_DRAFT_FILES} files."
            }
            if (items.sumOf { it.sizeBytes } > ShareLimits.MAX_DRAFT_BYTES) {
                val limit = ShareLimits.MAX_DRAFT_BYTES / 1_048_576
                return "Together these are too large for a draft from here ($limit MB). " +
                    "Attach them in MailVerdict instead."
            }
            return null
        }
}

/** A send that failed while nobody was looking at the share screen; [missing] names the files that did not arrive. */
data class ShareFailureNotice(
    val destination: ShareDestination,
    val missing: List<String>,
    val message: String,
)

/**
 * Everything the share screen shows and does, from reading what was shared to the last upload.
 *
 * Work runs in [scope], which outlives the screen: leaving the screen while files go out does not
 * stop them, and a failure nobody is looking at goes to [onUnattendedFailure] instead.
 */
class ShareStore(
    private val backend: ShareBackend,
    private val attemptMark: ShareAttemptMark,
    private val accountMemory: ShareAccountMemory,
    private val scope: CoroutineScope,
    private val onUnattendedFailure: (ShareFailureNotice) -> Unit,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    private val _state = MutableStateFlow(ShareState(previousAttemptDied = attemptMark.isShareAttemptSet()))
    val state: StateFlow<ShareState> = _state.asStateFlow()

    private val started = AtomicBoolean(false)
    private val busy = AtomicBoolean(false)
    private val delivered = mutableSetOf<String>()

    @Volatile
    private var attended = true

    /** One key per share, so a draft whose answer was lost is the same row when sent again. */
    private var draftKey = UUID.randomUUID().toString()

    init {
        attemptMark.setShareAttempt(false)
    }

    /** Reads what was shared with [read], then the accounts. Once per store: a recreated screen calls it again. */
    fun start(read: () -> SharedFiles): Job? {
        if (!started.compareAndSet(false, true)) return null
        return scope.launch {
            val files =
                try {
                    withContext(io) { read() }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    SharedFiles(emptyList(), "What was shared could not be read.")
                }
            _state.update { it.copy(phase = SharePhase.Choosing, items = files.items, refusal = files.refusal) }
            loadAccounts()
        }
    }

    private suspend fun loadAccounts() {
        try {
            val last = accountMemory.lastDraftAccount()
            val found = backend.accounts().filter { it.isActive }.sortedBy { if (it.id == last) 0 else 1 }
            _state.update { it.copy(accounts = found, accountsError = null, accountsLoaded = true) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _state.update { it.copy(accountsError = message(e), accountsLoaded = true) }
        }
    }

    /** Whether the share screen is in front of the person, so a failure is seen there rather than notified. */
    fun setAttended(onScreen: Boolean) {
        attended = onScreen
    }

    /** Sends everything to [destination]. A retry after a failure sends only what is missing; a second tap does nothing. */
    fun send(destination: ShareDestination): Job =
        scope.launch {
            val phase = _state.value.phase
            if (phase !is SharePhase.Choosing && phase !is SharePhase.Failed) return@launch
            if (!busy.compareAndSet(false, true)) return@launch
            attemptMark.setShareAttempt(true)
            try {
                when (destination) {
                    ShareDestination.Orders -> sendToOrders()
                    is ShareDestination.Draft -> sendDraft(destination)
                }
            } finally {
                attemptMark.setShareAttempt(false)
                busy.set(false)
            }
        }

    /**
     * One file at a time. A file the server will not take (type, size) is reported at the end and the rest
     * still go; a refused credential or a lost connection stops the run, since the next file would meet
     * the same thing.
     */
    private suspend fun sendToOrders() {
        val destination = ShareDestination.Orders
        val items = _state.value.items
        val failures = mutableListOf<String>()
        for ((index, item) in items.withIndex()) {
            setPhase(SharePhase.Sending(destination, index, items.size))
            if (item.id in delivered) continue
            try {
                backend.addToOrders(prepare(item, ShareFitPolicy.Orders))
                delivered += item.id
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (endsTheRun(e)) {
                    fail(destination, message(e), items.filter { it.id !in delivered })
                    return
                }
                failures += "${item.name}: ${message(e)}"
            }
        }
        if (failures.isEmpty()) {
            setPhase(SharePhase.Sent(destination))
        } else {
            fail(destination, failures.joinToString("\n"), items.filter { it.id !in delivered })
        }
    }

    private suspend fun sendDraft(destination: ShareDestination.Draft) {
        val state = _state.value
        state.draftRefusal?.let {
            fail(destination, it, state.items)
            return
        }
        setPhase(SharePhase.Sending(destination, 0, state.items.size))
        try {
            val uploads =
                state.items.map { item ->
                    prepare(item, ShareFitPolicy.Draft).let { OutboxUpload(it.filename, it.contentType, it.data) }
                }
            val request =
                OutboxCreateRequest(
                    accountId = destination.accountId,
                    kind = "draft",
                    to = emptyList(),
                    subject = draftSubject(state.items.map { it.name }),
                    idempotencyKey = draftKey,
                )
            val refused = backend.saveDraft(request, uploads).unaccepted
            if (refused != null) {
                draftKey = UUID.randomUUID().toString()
                fail(destination, draftNotSaved(refused), state.items)
                return
            }
            accountMemory.rememberDraftAccount(destination.accountId)
            setPhase(SharePhase.Sent(destination))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            fail(destination, message(e), state.items)
        }
    }

    private fun fail(
        destination: ShareDestination,
        message: String,
        missing: List<ShareItem>,
    ) {
        setPhase(SharePhase.Failed(destination, message))
        if (!attended) onUnattendedFailure(ShareFailureNotice(destination, missing.map { it.name }, message))
    }

    private fun setPhase(phase: SharePhase) = _state.update { it.copy(phase = phase) }

    private suspend fun prepare(
        item: ShareItem,
        policy: ShareFitPolicy,
    ): ShareFile {
        val file = withContext(io) { item.prepare(policy) }
        if (file.data.size > ShareLimits.MAX_FILE_BYTES) throw ShareTooLarge(item.name)
        return file
    }

    companion object {
        private fun draftNotSaved(refused: Unaccepted): String {
            val why =
                when (refused) {
                    is Unaccepted.GivenUp ->
                        mailServerProblem(refused.row.errorClass, refused.row.error)?.let { "Not saved: $it" }
                    is Unaccepted.Changed -> "An earlier version was saved as a draft, without your latest changes."
                    Unaccepted.TakenBack -> null
                }
            return "${why?.trimEnd('.') ?: "Not saved"}. Send it again."
        }

        /** The draft's subject, so it can be told apart in Drafts: the file's name, or the first one's with a count. */
        fun draftSubject(names: List<String>): String? {
            val first = names.firstOrNull() ?: return null
            return if (names.size == 1) first else "$first and ${names.size - 1} more"
        }

        private fun endsTheRun(e: Exception): Boolean =
            e is ApiError &&
                (e.isNotReached || e.isDeviceRequired || e.endsSession || e is ApiError.ProxyRequiresBrowserLogin)

        fun message(e: Exception): String =
            when {
                e is ShareTooLarge -> e.message.orEmpty()
                e is ApiError && (e.endsSession || e is ApiError.ProxyRequiresBrowserLogin) ->
                    "MailVerdict could not sign in. Open the app, sign in, and share again."
                e is ApiError && e.statusCode == 413 -> "This file is larger than the server takes."
                e is ApiError -> e.userMessage
                e is IOException || e is SecurityException -> "This file could not be read."
                else -> e.message ?: "Something went wrong."
            }
    }
}
