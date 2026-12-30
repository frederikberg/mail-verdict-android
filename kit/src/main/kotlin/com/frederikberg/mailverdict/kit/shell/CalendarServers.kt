package com.frederikberg.mailverdict.kit.shell

import com.frederikberg.mailverdict.contract.DavAccountResponse
import com.frederikberg.mailverdict.contract.DavAccountState
import com.frederikberg.mailverdict.contract.DavAccountUpdateRequest
import com.frederikberg.mailverdict.contract.DavCollectionKind
import com.frederikberg.mailverdict.contract.DavStateProblem
import com.frederikberg.mailverdict.kit.api.listDavAccounts
import com.frederikberg.mailverdict.kit.api.syncDavAccount
import com.frederikberg.mailverdict.kit.api.updateDavAccount
import com.frederikberg.mailverdict.kit.format.MailFormat
import com.frederikberg.mailverdict.kit.live.LiveEvent
import com.frederikberg.mailverdict.kit.live.LiveInvalidation
import com.frederikberg.mailverdict.kit.live.OfflineNotice
import com.frederikberg.mailverdict.kit.net.ApiClient
import com.frederikberg.mailverdict.kit.net.ApiError
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicInteger

/** The routes the calendar servers' section reads and writes through. */
interface CalendarServersBackend {
    suspend fun list(): List<DavAccountResponse>

    suspend fun sync(id: String)

    /** Sends the new password alone; the server reconnects with it. */
    suspend fun changePassword(
        id: String,
        password: String,
    ): DavAccountResponse
}

class ApiCalendarServersBackend(
    private val api: ApiClient,
) : CalendarServersBackend {
    override suspend fun list(): List<DavAccountResponse> = api.listDavAccounts()

    override suspend fun sync(id: String) = api.syncDavAccount(id)

    override suspend fun changePassword(
        id: String,
        password: String,
    ): DavAccountResponse = api.updateDavAccount(id, DavAccountUpdateRequest(password = password))
}

/** One calendar server as its row says it: the name, how it is, one line of detail and the one thing the phone can do about it. */
data class CalendarServerRow(
    val id: String,
    val name: String,
    val status: Status,
    val detail: String,
    val action: Action?,
) {
    /**
     * How the server is, as its row's mark shows it. [Empty]: synced and listing nothing, which is also how a server
     * that stopped letting MailVerdict in can look, so it is no "all well".
     */
    enum class Status { Healthy, Empty, Syncing, Retrying, Failing, Paused }

    enum class Action { SyncNow, ChangePassword }

    /** What a server's error text says went wrong, as far as its words tell. */
    enum class Problem { SignInRefused, AccountNotFound, Unreachable, Unknown }

    companion object {
        /**
         * What went wrong with [account]: the server's own reading of its error (`state_problem`) when the answer
         * carries it, a kind this phone does not know being unknown; [problem]'s word rule only for a server older
         * than the field.
         */
        fun problem(account: DavAccountResponse): Problem =
            when (account.stateProblem) {
                null -> problem(account.stateError)
                DavStateProblem.SignInRefused -> Problem.SignInRefused
                DavStateProblem.AccountNotFound -> Problem.AccountNotFound
                DavStateProblem.Unreachable -> Problem.Unreachable
                else -> Problem.Unknown
            }

        /**
         * An older server only hands over its error as free text, so the sign-in counts as refused only where the
         * text says so: an HTTP 401 or 403, or the words a refusal is reported in. A network failure is named
         * by the errors the server's fetch and socket layers write. A server that answers without showing the
         * account (no principal found) is what a refused sign-in reads as when no status reaches the text, so it
         * is its own kind. Anything else is unknown, never a password problem.
         */
        fun problem(error: String?): Problem {
            val text = error?.lowercase() ?: return Problem.Unknown
            return when {
                REFUSED_STATUS.containsMatchIn(text) || REFUSED_WORDS.any { it in text } -> Problem.SignInRefused
                UNREACHABLE_WORDS.any { it in text } -> Problem.Unreachable
                ACCOUNT_NOT_FOUND_WORDS.any { it in text } -> Problem.AccountNotFound
                else -> Problem.Unknown
            }
        }

        private val REFUSED_STATUS = Regex("""\b40[13]\b""")
        private val REFUSED_WORDS =
            listOf("unauthorized", "forbidden", "authentication failed", "invalid credentials", "login failed")
        private val ACCOUNT_NOT_FOUND_WORDS = listOf("current-user-principal")
        private val UNREACHABLE_WORDS =
            listOf(
                "fetch failed",
                "econnrefused",
                "econnreset",
                "enotfound",
                "eai_again",
                "getaddrinfo",
                "ehostunreach",
                "enetunreach",
                "etimedout",
                "timed out",
                "timeout",
                "socket hang up",
            )

        /**
         * The server's state in words. Change password is offered only when the server's error says the sign-in
         * was refused or the server did not show the account; a server that cannot be reached says so and offers
         * Sync now, and any other error shows
         * the server's own words with Sync now, never a guessed cause.
         */
        fun of(
            account: DavAccountResponse,
            nowMs: Long,
        ): CalendarServerRow {
            val syncedBefore = account.collections.any { it.initialSyncDone }
            val error = account.stateError?.trim()?.ifEmpty { null }
            val state = if (account.isActive) account.state else DavAccountState.Disabled

            fun row(
                status: Status,
                detail: String,
                action: Action?,
            ) = CalendarServerRow(account.id, account.name, status, detail, action)
            val failing = if (syncedBefore) Status.Retrying else Status.Failing
            return when (state) {
                DavAccountState.Disabled -> row(Status.Paused, "Paused. It is resumed on the web.", null)
                DavAccountState.Error ->
                    when (problem(account)) {
                        Problem.SignInRefused ->
                            row(failing, "The server refused the sign-in.", Action.ChangePassword)
                        Problem.AccountNotFound ->
                            row(
                                failing,
                                "The server did not show this account. A changed password is the usual reason.",
                                Action.ChangePassword,
                            )
                        Problem.Unreachable ->
                            {
                                val never = if (syncedBefore) "" else " It never connected so far."
                                row(
                                    failing,
                                    "The server cannot be reached. It is tried again by itself.$never",
                                    Action.SyncNow,
                                )
                            }
                        Problem.Unknown ->
                            if (syncedBefore) {
                                row(failing, "Reconnecting after: ${error ?: "an error"}", Action.SyncNow)
                            } else {
                                row(failing, error ?: "Could not connect.", Action.SyncNow)
                            }
                    }
                DavAccountState.Locked -> row(Status.Syncing, "Catching up after a restart of the server…", null)
                DavAccountState.Created, DavAccountState.Syncing ->
                    row(
                        Status.Syncing,
                        if (syncedBefore) contents(account, nowMs) else "Fetching calendars and contacts…",
                        Action.SyncNow,
                    )
                else ->
                    row(
                        if (listsNothing(account)) Status.Empty else Status.Healthy,
                        contents(account, nowMs),
                        Action.SyncNow,
                    )
            }
        }

        /** Synced, and the server lists no calendar and no address book. */
        private fun listsNothing(account: DavAccountResponse): Boolean =
            MailFormat.parseInstant(account.lastPolledAt) != null &&
                account.collections.none {
                    it.kind == DavCollectionKind.Calendar || it.kind == DavCollectionKind.Addressbook
                }

        /**
         * "7 calendars, 2 address books · synced 2 min ago". A server that was synced and lists nothing says so: "yet"
         * would promise something is coming, and a server that stopped letting MailVerdict in reads exactly like this.
         */
        private fun contents(
            account: DavAccountResponse,
            nowMs: Long,
        ): String {
            val calendars = account.collections.count { it.kind == DavCollectionKind.Calendar }
            val books = account.collections.count { it.kind == DavCollectionKind.Addressbook }
            val polled = MailFormat.parseInstant(account.lastPolledAt)
            val what =
                listOfNotNull(
                    calendars.takeIf { it > 0 }?.let { if (it == 1) "1 calendar" else "$it calendars" },
                    books.takeIf { it > 0 }?.let { if (it == 1) "1 address book" else "$it address books" },
                ).joinToString(", ").ifEmpty {
                    if (listsNothing(account)) "No calendars or address books found" else "Nothing to show yet"
                }
            val synced =
                polled?.let { "synced ${OfflineNotice.relativeAgo(nowMs - it.toEpochMilli())}" } ?: "not synced yet"
            return "$what · $synced"
        }
    }
}

data class CalendarServersState(
    /** As the server last answered, by name; null until it has. */
    val servers: List<DavAccountResponse>? = null,
    /** The servers could not be read and nothing is known. */
    val loadFailure: String? = null,
    /** The server a request is on its way for. */
    val working: String? = null,
    /** What went wrong with the last Sync now, by server. */
    val actionFailure: Map<String, String> = emptyMap(),
) {
    /** Null until the first answer. */
    val hasCalendarServer: Boolean? get() = servers?.isNotEmpty()

    fun rows(nowMs: Long): List<CalendarServerRow> = servers.orEmpty().map { CalendarServerRow.of(it, nowMs) }
}

/**
 * The person's calendar servers: the answer to "has this person a calendar server" that the bar shows by, and
 * the rows of the servers' section with Sync now and Change password. Read again when the stream says a server
 * or its collections changed, on a resync, and when the network comes back after a failed read.
 */
class CalendarServersStore(
    private val backend: CalendarServersBackend,
    private val scope: CoroutineScope,
    private val nowMs: () -> Long = System::currentTimeMillis,
) {
    private val _state = MutableStateFlow(CalendarServersState())
    val state: StateFlow<CalendarServersState> = _state.asStateFlow()
    private val generation = AtomicInteger()
    private var started = false

    fun rows(): List<CalendarServerRow> = _state.value.rows(nowMs())

    /** The first read; once per store. */
    @Synchronized
    fun start() {
        if (started) return
        started = true
        scope.launch { load() }
    }

    suspend fun load() {
        val asked = generation.incrementAndGet()
        try {
            val read = backend.list().sortedBy { it.name.lowercase() }
            if (asked != generation.get()) return
            _state.update { it.copy(servers = read, loadFailure = null) }
        } catch (e: ApiError) {
            if (asked != generation.get()) return
            _state.update { if (it.servers == null) it.copy(loadFailure = e.userMessage) else it }
        }
    }

    fun syncNow(id: String) {
        if (!claim(id)) return
        scope.launch {
            try {
                backend.sync(id)
                _state.update { it.copy(actionFailure = it.actionFailure - id) }
                load()
            } catch (e: ApiError) {
                _state.update {
                    it.copy(actionFailure = it.actionFailure + (id to "Sync was not started: ${e.userMessage}"))
                }
            } finally {
                release()
            }
        }
    }

    /** The new password, sent alone. Null when it was taken, else the reason it was not, for the form to keep the typed text beside. */
    suspend fun changePassword(
        id: String,
        password: String,
    ): String? {
        if (password.isEmpty()) return "Enter the new password."
        if (!claim(id)) return "Another change is still on its way."
        return try {
            val updated = backend.changePassword(id, password)
            _state.update { state ->
                state.copy(
                    servers = state.servers?.map { if (it.id == id) updated else it },
                    actionFailure = state.actionFailure - id,
                )
            }
            null
        } catch (e: ApiError) {
            "The password was not changed: ${e.userMessage}"
        } finally {
            release()
        }
    }

    fun follow(
        events: Flow<List<LiveEvent>>,
        pathRestored: Flow<Unit>,
    ) {
        scope.launch {
            events.collect { batch -> if (batch.any { concerns(it.invalidation) }) load() }
        }
        scope.launch { pathRestored.collect { if (_state.value.loadFailure != null) load() } }
    }

    private fun concerns(invalidation: LiveInvalidation): Boolean =
        when (invalidation) {
            is LiveInvalidation.CalendarServersChanged,
            is LiveInvalidation.CalendarsChanged,
            is LiveInvalidation.AddressbooksChanged,
            LiveInvalidation.Resync,
            -> true
            else -> false
        }

    @Synchronized
    private fun claim(id: String): Boolean {
        if (_state.value.working != null) return false
        _state.update { it.copy(working = id) }
        return true
    }

    @Synchronized
    private fun release() {
        _state.update { it.copy(working = null) }
    }
}
