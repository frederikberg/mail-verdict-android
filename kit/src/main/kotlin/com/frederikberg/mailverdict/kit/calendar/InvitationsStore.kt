package com.frederikberg.mailverdict.kit.calendar

import com.frederikberg.mailverdict.contract.ContractJson
import com.frederikberg.mailverdict.contract.ImportInvitationRequest
import com.frederikberg.mailverdict.contract.InvitationItemOut
import com.frederikberg.mailverdict.contract.InvitationListResponse
import com.frederikberg.mailverdict.contract.InvitationResponse
import com.frederikberg.mailverdict.contract.InvitationStatus
import com.frederikberg.mailverdict.kit.api.importInvitation
import com.frederikberg.mailverdict.kit.api.listInvitations
import com.frederikberg.mailverdict.kit.api.setInvitationsAside
import com.frederikberg.mailverdict.kit.live.LiveEvent
import com.frederikberg.mailverdict.kit.live.LiveInvalidation
import com.frederikberg.mailverdict.kit.live.Reachability
import com.frederikberg.mailverdict.kit.net.ApiClient
import com.frederikberg.mailverdict.kit.net.ApiError
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.io.File

/** The server calls the invitations list makes; a fixture run and the tests stand in for it. */
interface InvitationsBackend {
    suspend fun invitations(): InvitationListResponse

    /** "Not now", or its Undo; answers the new count. */
    suspend fun setAside(
        items: List<String>,
        setAside: Boolean,
    ): Int

    /** Applies an organizer's change or cancellation (an empty request), or files an invitation in the calendar named. */
    suspend fun import(
        messageId: String,
        request: ImportInvitationRequest,
    ): InvitationResponse
}

class ApiInvitationsBackend(
    private val api: ApiClient,
) : InvitationsBackend {
    override suspend fun invitations() = api.listInvitations()

    override suspend fun setAside(
        items: List<String>,
        setAside: Boolean,
    ) = api.setInvitationsAside(items, setAside)

    override suspend fun import(
        messageId: String,
        request: ImportInvitationRequest,
    ) = api.importInvitation(messageId, request)
}

/** The list as last read from the server. */
@Serializable
data class SavedInvitations(
    val items: List<InvitationItemOut>,
    @SerialName("saved_at_ms") val savedAtMs: Long,
)

/** Where the list is kept on the phone, so it opens at once and reads offline. */
interface InvitationsCopy {
    suspend fun read(): SavedInvitations?

    suspend fun save(saved: SavedInvitations)
}

/** Keeps nothing: a fixture run. */
object NoInvitationsCopy : InvitationsCopy {
    override suspend fun read(): SavedInvitations? = null

    override suspend fun save(saved: SavedInvitations) = Unit
}

/** `invitations.json` in [root], the calendar's own directory, so it leaves with it on sign-out. */
class FileInvitationsCopy(
    private val root: File,
) : InvitationsCopy {
    private val lock = Mutex()
    private val file get() = File(root, "invitations.json")

    override suspend fun read(): SavedInvitations? =
        lock.withLock {
            withContext(Dispatchers.IO) {
                runCatching {
                    ContractJson.decodeFromString(SavedInvitations.serializer(), file.readText())
                }.getOrNull()
            }
        }

    override suspend fun save(saved: SavedInvitations) {
        lock.withLock {
            withContext(Dispatchers.IO) {
                // The server holds the list: one that could not be written is read again from it.
                runCatching {
                    root.mkdirs()
                    val temporary = File(root, "invitations.json.tmp")
                    temporary.writeText(ContractJson.encodeToString(SavedInvitations.serializer(), saved))
                    temporary.renameTo(file)
                }
            }
        }
    }
}

/**
 * Everything that waits for the person's answer, as one list: the server's items, drawn from the copy on the
 * phone at once and read again whenever something may have changed what waits (the `calendar.invitations` and
 * `calendar.object` live events, the calendars changing, a resync, the connection coming back).
 *
 * The count is the number of rows the list draws, never taken from a second source, and handed to the calendar
 * ([countChanged]) after every change of the list, so the line above the List and the tab's badge say the number
 * opening the list shows. "Not now" leaves the count at once and is undone through the same route; an answer
 * given in the list takes its row away at once; a read that left before a write landed is never applied over it.
 * Every write runs on [scope], the connection's, so it lands whatever happens to the screen that started it, and
 * what it did waits in [State.message] for the screen that shows next.
 */
class InvitationsStore(
    private val backend: InvitationsBackend,
    private val copy: InvitationsCopy,
    private val scope: CoroutineScope,
    private val countChanged: (Int) -> Unit,
    val clockMs: () -> Long = System::currentTimeMillis,
) {
    sealed interface Failure {
        data object Unreachable : Failure

        data class Failed(
            val message: String,
        ) : Failure
    }

    /** What the list was opened for from outside: an item's key, an invitation mail, or the event a held change is about. */
    sealed interface Target {
        data class Item(
            val key: String,
        ) : Target

        data class Message(
            val messageId: String,
        ) : Target

        data class Event(
            val objectId: String,
        ) : Target
    }

    /** What a "Not now", its Undo or a confirmation did, in words; [undo] the items to send again with the opposite flag. */
    data class Change(
        val text: String,
        val failed: Boolean,
        val undo: Undo? = null,
        /** When the write landed, set by [launch]: its Undo is offered for a while counted from here. */
        val atMs: Long? = null,
    ) {
        data class Undo(
            val items: List<String>,
            val setAside: Boolean,
        )
    }

    data class State(
        /** The server's items as last read (or saved on the phone), every "Not now" under way already applied. */
        val items: List<InvitationItemOut> = emptyList(),
        val hasList: Boolean = false,
        /** When the list on screen was read from the server. */
        val savedAtMs: Long? = null,
        /** How the last read ended; null after a success. */
        val failure: Failure? = null,
        /** Items with a confirmation or a filing under way. */
        val working: Set<String> = emptySet(),
        /** A read under way. */
        val reading: Boolean = false,
        /** The server has no invitations list (an older server). */
        val unsupported: Boolean = false,
        val target: Target? = null,
        /** What the last write did, kept until a screen said it. */
        val message: Change? = null,
    ) {
        /** The items the list counts: neither set aside nor from mail marked as spam. */
        val counted: List<InvitationItemOut> get() = items.filter { !it.setAside && !it.fromSpam }

        val count: Int get() = counted.size

        /** The items set aside, which "Bring all back" returns to the list. */
        val setAsideItems: List<InvitationItemOut> get() = items.filter { it.setAside && !it.fromSpam }

        /** The server cannot be reached and what shows is the copy read at [savedAtMs]. */
        val isOffline: Boolean get() = failure == Failure.Unreachable

        /** The last read failed for another reason than the server being unreachable, over a list on screen. */
        val refreshFailed: Boolean get() = hasList && failure is Failure.Failed

        /** The row the list owes a scroll to, once it is in the list. */
        val targetRow: InvitationItemOut?
            get() =
                when (val target = target) {
                    null -> null
                    is Target.Item -> items.firstOrNull { it.item == target.key }
                    is Target.Message -> items.firstOrNull { it.messageId.equals(target.messageId, ignoreCase = true) }
                    // A held change is a mail item about the event; an answer owed is the event itself.
                    is Target.Event ->
                        items
                            .filter { it.objectId.equals(target.objectId, ignoreCase = true) }
                            .minByOrNull { if (it.kind == InvitationItemOut.PENDING_REVIEW) 0 else 1 }
                }
    }

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private var serverItems: List<InvitationItemOut> = emptyList()

    /** "Not now" or its Undo on its way: item key to the flag sent. */
    private val pendingAside = HashMap<String, Boolean>()

    /** Items answered in the list, kept off it until the next read, which says what still waits. */
    private val answeredHere = HashSet<String>()

    /** Counts finished writes: a read that began before the last one finished is not applied. */
    private var writeSerial = 0
    private var writesInFlight = 0
    private val lock = Mutex()
    private val readLock = Mutex()
    private var readAskedAgain = false
    private var loaded = false

    /** Shows the copy saved on the phone, then reads the server; only the first call reads the copy. */
    suspend fun load() {
        val first =
            lock.withLock {
                val first = !loaded
                loaded = true
                first
            }
        if (first && !_state.value.hasList) {
            copy.read()?.let { saved ->
                lock.withLock {
                    if (!_state.value.hasList) {
                        serverItems = saved.items
                        _state.update { it.copy(hasList = true, savedAtMs = saved.savedAtMs) }
                        applyItems()
                    }
                }
            }
        }
        refresh()
    }

    /** Reads the list; one read at a time, and a request while reading reads once more after it. */
    suspend fun refresh() {
        if (readLock.isLocked) {
            lock.withLock { readAskedAgain = true }
            readLock.withLock { }
            return
        }
        readLock.withLock {
            _state.update { it.copy(reading = true) }
            do {
                lock.withLock { readAskedAgain = false }
                readOnce()
            } while (lock.withLock { readAskedAgain })
            _state.update { it.copy(reading = false) }
        }
    }

    private suspend fun readOnce() {
        val startedAt = lock.withLock { writeSerial }
        try {
            val answer = backend.invitations()
            val now = clockMs()
            lock.withLock {
                // A write finished or is under way since this read left: its answer may predate it.
                if (startedAt != writeSerial || writesInFlight > 0) {
                    readAskedAgain = true
                    return
                }
                answeredHere.clear()
                serverItems = answer.items
                _state.update { it.copy(savedAtMs = now, failure = null, unsupported = false, hasList = true) }
                applyItems()
                // A row answered or gone elsewhere before the list showed it: a later opening must not jump to it.
                if (_state.value.target != null && _state.value.targetRow == null) {
                    _state.update { it.copy(target = null) }
                }
            }
            copy.save(SavedInvitations(answer.items, now))
        } catch (e: ApiError) {
            lock.withLock {
                if (e.statusCode == 404) {
                    serverItems = emptyList()
                    _state.update { it.copy(unsupported = true, hasList = true) }
                    applyItems()
                } else {
                    val failure = if (e is ApiError.Transport) Failure.Unreachable else Failure.Failed(e.userMessage)
                    _state.update { it.copy(failure = failure) }
                }
            }
        }
    }

    /** Call with [lock] held. */
    private fun applyItems() {
        val shown =
            serverItems
                .filter { it.item !in answeredHere }
                .map { item ->
                    val aside = pendingAside[item.item]
                    if (aside != null && aside != item.setAside) item.copy(setAside = aside) else item
                }
        _state.update { it.copy(items = shown) }
        val state = _state.value
        if (!state.hasList || state.unsupported) return
        // Every time, not only when this list's own number moved: the calendar also takes the server's count and
        // its live events, and compares for itself.
        countChanged(state.count)
    }

    /** The list opens with this item in view; set before the list is shown. */
    fun reveal(target: Target) {
        _state.update { it.copy(target = target) }
    }

    /** The list brought the target row into view. */
    fun targetShown() {
        _state.update { it.copy(target = null) }
    }

    /** The screen on show said [message]. */
    fun took(message: Change) {
        _state.update { if (it.message == message) it.copy(message = null) else it }
    }

    /** The screen saying [message] stopped being in front before the person saw it through: it waits again, unless a newer one came. */
    fun giveBack(message: Change) {
        _state.update { if (it.message == null) it.copy(message = message) else it }
    }

    /**
     * Runs [write] on the connection's scope: it lands whatever happens to the screen, and what it did waits in
     * [State.message] for the screen that shows.
     */
    fun launch(write: suspend InvitationsStore.() -> Change?) {
        scope.launch {
            write()?.let { change -> _state.update { it.copy(message = change.copy(atMs = clockMs())) } }
        }
    }

    // Answered here

    /**
     * The reply confirmation of [item] closed with an answer the server took: the row leaves at once, and the next
     * read says whether anything of it still waits (an answer for one occurrence of a series leaves it waiting).
     */
    suspend fun answered(item: String) {
        lock.withLock {
            answeredHere += item
            writeSerial++
            applyItems()
        }
        refresh()
    }

    // Not now

    /** "Not now" on one item, or "Bring back" with [setAside] false. The row moves at once. */
    suspend fun setAside(
        item: InvitationItemOut,
        setAside: Boolean = true,
    ): Change = write(listOf(item), setAside, isUndo = false)

    /** "Set all aside": every counted item at once, undone together. */
    suspend fun setAllAside(): Change? =
        _state.value.counted
            .takeIf { it.isNotEmpty() }
            ?.let { write(it, true, false) }

    /** "Bring all back": every item set aside, back among the counted ones at once, undone together. */
    suspend fun bringAllBack(): Change? =
        _state.value.setAsideItems
            .takeIf { it.isNotEmpty() }
            ?.let { write(it, false, false) }

    /** The Undo of a change: the same items with the opposite flag. */
    suspend fun undo(change: Change): Change? {
        val undo = change.undo ?: return null
        val undone = lock.withLock { serverItems.filter { it.item in undo.items } }
        if (undone.isEmpty()) return null
        return write(undone, undo.setAside, isUndo = true)
    }

    private suspend fun write(
        chosen: List<InvitationItemOut>,
        setAside: Boolean,
        isUndo: Boolean,
    ): Change {
        val keys = chosen.map { it.item }
        if (_state.value.isOffline) return Change(OFFLINE_NOT_NOW, failed = true)
        lock.withLock {
            for (key in keys) pendingAside[key] = setAside
            writesInFlight++
            applyItems()
        }
        var remaining: Int? = null
        var failure: ApiError? = null
        // The server takes at most 500 items in one request.
        for (batch in keys.chunked(BATCH)) {
            try {
                remaining = backend.setAside(batch, setAside)
            } catch (e: ApiError) {
                failure = e
                break
            }
        }
        lock.withLock {
            writesInFlight--
            writeSerial++
            if (failure == null) {
                // The server holds it now; until the next read the rows keep the new flag.
                serverItems = serverItems.map { if (it.item in keys) it.copy(setAside = setAside) else it }
            }
            for (key in keys) pendingAside.remove(key)
            if (failure is ApiError.Transport) _state.update { it.copy(failure = Failure.Unreachable) }
            applyItems()
        }
        if (failure != null) return Change(refusal(chosen, setAside, reason(failure)), failed = true)
        scope.launch { refresh() }
        return Change(
            done(chosen, setAside, remaining ?: _state.value.count),
            failed = false,
            undo = if (isUndo) null else Change.Undo(keys, !setAside),
        )
    }

    // Changes and invitations in no calendar

    /** "Update my calendar" or "Mark as cancelled": the organizer's mail is applied to the calendar. */
    suspend fun confirm(item: InvitationItemOut): Change? {
        val title = EventPage.title(item.summary)
        val done =
            if (item.method == CANCEL) {
                "“$title” is marked as cancelled in your calendar."
            } else {
                "“$title” has the organizer's new time in your calendar."
            }
        return file(item, ImportInvitationRequest(), done)
    }

    /** "Add to calendar…" with the calendar picked. */
    suspend fun add(
        item: InvitationItemOut,
        calendarId: String,
        calendarName: String,
    ): Change? =
        file(
            item,
            ImportInvitationRequest(calendarId),
            "“${EventPage.title(item.summary)}” added to $calendarName.",
        )

    private suspend fun file(
        item: InvitationItemOut,
        request: ImportInvitationRequest,
        done: String,
    ): Change? {
        val messageId = item.messageId ?: return Change(MAIL_GONE, failed = true)
        if (_state.value.isOffline) return Change(OFFLINE_FILE, failed = true)
        lock.withLock {
            if (item.item in _state.value.working) return null
            _state.update { it.copy(working = it.working + item.item) }
            writesInFlight++
        }
        val outcome =
            try {
                val result = backend.import(messageId, request)
                // The server answers with the outcome, which can itself be a refusal.
                if (result.status == InvitationStatus.Failed || result.status == InvitationStatus.Unauthorized) {
                    val reason = result.error?.let { " ${sentence(it)}" }.orEmpty()
                    Change("Not filed.$reason The invitation is still in the list.", failed = true)
                } else {
                    Change(done, failed = false)
                }
            } catch (e: ApiError) {
                if (e is ApiError.Transport) _state.update { it.copy(failure = Failure.Unreachable) }
                Change("Nothing was changed. ${reason(e)} The invitation is still in the list.", true)
            }
        lock.withLock {
            writesInFlight--
            writeSerial++
            _state.update { it.copy(working = it.working - item.item) }
        }
        scope.launch { refresh() }
        return outcome
    }

    // Live

    /** Follows the server's live changes and whether it can be reached; once per store. */
    fun follow(
        live: Flow<List<LiveEvent>>,
        reachability: Flow<Reachability>,
    ) {
        scope.launch {
            live.collect { batch ->
                if (_state.value.hasList && batch.any { reads(it.invalidation) }) refresh()
            }
        }
        scope.launch {
            var wasOnline = true
            reachability.map { it == Reachability.Online }.distinctUntilChanged().collect { online ->
                if (online && !wasOnline && _state.value.hasList) refresh()
                wasOnline = online
            }
        }
    }

    /** The count route's event, and an event changed anywhere: an answer given in another app changes what waits. */
    private fun reads(invalidation: LiveInvalidation): Boolean =
        when (invalidation) {
            is LiveInvalidation.CalendarInvitationsChanged,
            is LiveInvalidation.CalendarObjectChanged,
            is LiveInvalidation.CalendarsChanged,
            is LiveInvalidation.CalendarServersChanged,
            LiveInvalidation.CalendarLinksChanged,
            LiveInvalidation.Resync,
            -> true
            else -> false
        }

    companion object {
        const val BATCH = 500
        const val CANCEL = "CANCEL"
        const val OFFLINE_NOT_NOW = "Not now needs a connection. Nothing was changed."
        const val OFFLINE_FILE = "This needs a connection. Nothing was changed."
        const val MAIL_GONE = "The mail of this invitation is gone. Nothing was changed."

        private fun name(items: List<InvitationItemOut>): String =
            if (items.size == 1) "“${EventPage.title(items[0].summary)}”" else "${items.size} invitations"

        /** "“Quarterly planning Q1” set aside · 3 still wait": the number is the server's answer to the write. */
        fun done(
            items: List<InvitationItemOut>,
            setAside: Boolean,
            remaining: Int,
        ): String {
            if (setAside) {
                val waits =
                    when (remaining) {
                        0 -> "nothing else waits"
                        1 -> "1 still waits"
                        else -> "$remaining still wait"
                    }
                return "${name(items)} set aside · $waits"
            }
            return "${name(items)} back in the list · $remaining ${if (remaining == 1) "waits" else "wait"}"
        }

        /** "Not set aside. <why> “Quarterly planning Q1” is still in the list." */
        fun refusal(
            items: List<InvitationItemOut>,
            setAside: Boolean,
            reason: String,
        ): String {
            val verb = if (items.size == 1) "is" else "are"
            return if (setAside) {
                "Not set aside. $reason ${name(items)} $verb still in the list."
            } else {
                "Not moved back. $reason ${name(items)} $verb still set aside."
            }
        }

        /**
         * Why the server did not do it, as a sentence: its own words, or for a bare status (a status line, or a
         * `detail` that is only its phrase) what that status means here.
         */
        fun reason(error: ApiError): String {
            if (error is ApiError.Transport) return "The server cannot be reached."
            val bare = error is ApiError.Http || (error as? ApiError.Detail)?.detail?.trim() in STATUS_PHRASES
            if (!bare) return sentence(error.userMessage)
            return when (error.statusCode) {
                404 -> "The server no longer has it."
                403 -> "The server does not allow it."
                else -> "The server could not do it (${error.statusCode})."
            }
        }

        private val STATUS_PHRASES =
            setOf("Not Found", "Forbidden", "Bad Request", "Internal Server Error", "Conflict", "Unprocessable Entity")

        /** A reason as a sentence of its own: its first letter kept as the server wrote it, a full stop at its end. */
        private fun sentence(reason: String): String {
            val trimmed = reason.trim()
            return if (trimmed.endsWith(".") || trimmed.endsWith("!") || trimmed.endsWith("?")) trimmed else "$trimmed."
        }
    }
}
