package com.frederikberg.mailverdict.kit.calendar

import com.frederikberg.mailverdict.contract.CalendarResponse
import com.frederikberg.mailverdict.contract.EventInstanceOut
import com.frederikberg.mailverdict.contract.EventSearchHitOut
import com.frederikberg.mailverdict.contract.EventSearchMatchOut
import com.frederikberg.mailverdict.contract.EventSearchResponse
import com.frederikberg.mailverdict.kit.api.searchEvents
import com.frederikberg.mailverdict.kit.format.MailFormat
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
import java.text.Normalizer
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId

/** The server call event search makes; the tests stand in for it. */
interface EventSearchBackend {
    suspend fun search(
        text: String,
        cursor: String?,
        limit: Int,
        zone: ZoneId,
    ): EventSearchResponse
}

class ApiEventSearchBackend(
    private val api: ApiClient,
) : EventSearchBackend {
    override suspend fun search(
        text: String,
        cursor: String?,
        limit: Int,
        zone: ZoneId,
    ) = api.searchEvents(text, zone, limit, cursor)
}

/** The last searches, kept on this phone. */
interface EventSearchRecents {
    fun load(): List<String>

    fun save(queries: List<String>)
}

class MemoryEventSearchRecents(
    private var queries: List<String> = emptyList(),
) : EventSearchRecents {
    @Synchronized override fun load() = queries

    @Synchronized override fun save(queries: List<String>) {
        this.queries = queries
    }
}

/**
 * Searching events: the server's search over every calendar and year, asked after a pause in the typing, upcoming
 * hits before past ones. Without a connection it searches what the phone holds (the months the calendar has saved)
 * and says that this is all it searched; it never presents a search of the saved months as a search of the
 * calendar. The iPhone kit's `MVEventSearchStore`.
 */
class EventSearchStore(
    private val backend: EventSearchBackend,
    private val calendar: CalendarStore,
    private val recents: EventSearchRecents,
    private val scope: CoroutineScope,
    private val now: () -> Instant,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
    private val debounceMs: Long = 300,
) {
    sealed interface Source {
        data object Server : Source

        /** The calendar's copy on this phone, while the server cannot be reached; [savedAtMs] the newest month's save. */
        data class Phone(
            val savedAtMs: Long?,
        ) : Source
    }

    data class State(
        val query: String = "",
        /** The hits of the query searched last, in the order drawn. */
        val hits: List<EventSearchHitOut> = emptyList(),
        val source: Source = Source.Server,
        /** The server ran out of time before it read every event: a hit may be missing. */
        val truncated: Boolean = false,
        val nextCursor: String? = null,
        val searching: Boolean = false,
        val loadingMore: Boolean = false,
        /** The query the hits belong to; null before the first search ends. */
        val searchedQuery: String? = null,
        /** The last search failed for another reason than the server being unreachable. */
        val failure: String? = null,
        /** A further page could not be read: the hits stay, the end of the list says so, and Try again asks for it again. */
        val moreFailure: String? = null,
        /** The server has no event search (an older server). */
        val unsupported: Boolean = false,
        val recent: List<String> = emptyList(),
    ) {
        /** Every hit there is was read: the server's search, not cut short, every page in. Only then do the sections count. */
        val isComplete: Boolean
            get() = source == Source.Server && !truncated && nextCursor == null && moreFailure == null

        /** Fewer than two characters search nothing: the last searches show instead. */
        val showsRecent: Boolean get() = query.trim().length < 2
    }

    private val _state = MutableStateFlow(State(recent = recents.load()))
    val state: StateFlow<State> = _state.asStateFlow()

    private var debounce: Job? = null

    @Volatile private var generation = 0

    /** Typing: the search runs once the typing pauses, and a search under way for an older text is dropped when it answers. */
    fun queryChanged(text: String) {
        if (text == _state.value.query) return
        debounce?.cancel()
        generation++
        _state.update { it.copy(query = text) }
        if (_state.value.showsRecent) {
            _state.update {
                it.copy(
                    hits = emptyList(),
                    searchedQuery = null,
                    truncated = false,
                    nextCursor = null,
                    failure = null,
                    moreFailure = null,
                    searching = false,
                )
            }
            return
        }
        _state.update { it.copy(searching = true) }
        debounce =
            scope.launch {
                delay(debounceMs)
                search()
            }
    }

    /** Return on the keyboard, a recent search tapped, or Search again: at once, and remembered. */
    suspend fun submit(text: String? = null) {
        debounce?.cancel()
        if (text != null) _state.update { it.copy(query = text) }
        remember(_state.value.query)
        search()
    }

    /** A hit opened: its query is worth keeping among the last searches. */
    fun opened() = remember(_state.value.query)

    private fun remember(text: String) {
        val trimmed = text.trim()
        if (trimmed.length < 2) return
        val recent =
            (
                listOf(
                    trimmed,
                ) + _state.value.recent.filterNot { it.equals(trimmed, ignoreCase = true) }
            ).take(RECENT_COUNT)
        recents.save(recent)
        _state.update { it.copy(recent = recent) }
    }

    suspend fun search() {
        if (_state.value.showsRecent) return
        val mine = ++generation
        val text = _state.value.query.trim()
        _state.update { it.copy(searching = true, failure = null, moreFailure = null) }
        try {
            val answer = backend.search(text, null, PAGE_SIZE, zone())
            if (mine != generation) return
            _state.update {
                it.copy(
                    hits = ordered(answer.hits + birthdays(text)),
                    truncated = answer.truncated,
                    nextCursor = answer.nextCursor,
                    source = Source.Server,
                    unsupported = false,
                    searchedQuery = text,
                    searching = false,
                )
            }
        } catch (e: ApiError) {
            if (mine != generation) return
            val unsupported = e.statusCode == 404
            // Without a server the phone answers from its saved months: read from the copy first, so a search
            // brought back after the process ended never answers from a calendar not restored yet.
            if (e is ApiError.Transport) calendar.knowCalendars()
            if (mine != generation) return
            val calendarState = calendar.state.value
            _state.update {
                when {
                    e is ApiError.Transport ->
                        it.copy(
                            hits =
                                ordered(
                                    EventSearchStore.search(
                                        text,
                                        calendarState.events.values.flatten(),
                                        calendarState.calendars.orEmpty(),
                                        now(),
                                    ) + birthdays(text),
                                ),
                            source =
                                Source.Phone(newestSave(calendarState)),
                            truncated = false,
                            nextCursor = null,
                            unsupported = false,
                        )
                    else ->
                        it.copy(
                            hits = emptyList(),
                            truncated = false,
                            nextCursor = null,
                            unsupported = unsupported,
                            failure = if (unsupported) null else InvitationsStore.reason(e),
                        )
                }.copy(searchedQuery = text, searching = false)
            }
        }
    }

    /** The phone's own Birthdays matching [text]: no server holds them, so both searches add them. */
    private fun birthdays(text: String): List<EventSearchHitOut> {
        val state = calendar.state.value
        val today = now().atZone(zone()).toLocalDate()
        return BirthdayCalendar.searchHits(state.birthdays, text, today, state.showsBirthdays)
    }

    /** Forgets the last searches on this phone. */
    fun clearRecent() {
        recents.save(emptyList())
        _state.update { it.copy(recent = emptyList()) }
    }

    /** When the newest of the months the phone holds was saved. */
    private fun newestSave(state: CalendarState): Long? =
        state.months.values
            .filterIsInstance<MonthStatus.Loaded>()
            .maxOfOrNull { it.savedAtMs }

    /** The next page, when the end of the list comes into view. */
    suspend fun loadMore() {
        val current = _state.value
        val cursor = current.nextCursor ?: return
        val searched = current.searchedQuery ?: return
        if (current.loadingMore) return
        val mine = generation
        _state.update { it.copy(loadingMore = true, moreFailure = null) }
        try {
            val answer = backend.search(searched, cursor, PAGE_SIZE, zone())
            if (mine != generation) return
            _state.update { state ->
                val known = state.hits.map { it.objectId }.toSet()
                state.copy(
                    hits = ordered(state.hits + answer.hits.filterNot { it.objectId in known }),
                    truncated = state.truncated || answer.truncated,
                    nextCursor = answer.nextCursor,
                    loadingMore = false,
                )
            }
        } catch (e: ApiError) {
            if (mine != generation) return
            // The hits shown stay; the end of the list says the rest could not be read, the cursor stays for Try again.
            _state.update { it.copy(moreFailure = InvitationsStore.reason(e), loadingMore = false) }
        } finally {
            if (mine != generation) _state.update { it.copy(loadingMore = false) }
        }
    }

    companion object {
        const val PAGE_SIZE = 30
        const val RECENT_COUNT = 5

        /**
         * Upcoming nearest first, then past in the server's order (newest first); one hit per event, so a list
         * never holds two rows of one key. The server's upcoming hits are nearest first already; the sort places
         * the phone's own Birthdays among them.
         */
        fun ordered(hits: List<EventSearchHitOut>): List<EventSearchHitOut> {
            val one = hits.distinctBy { it.objectId.lowercase() }
            return one.filter { it.upcoming }.sortedBy { MailFormat.parseInstant(it.dtstart) } +
                one.filterNot { it.upcoming }
        }

        /**
         * One hit per event holding [text] in an offered calendar: a series by its next occurrence not over, else its
         * last; upcoming nearest first, then past newest first, as the server orders them.
         */
        fun search(
            text: String,
            events: List<EventInstanceOut>,
            calendars: List<CalendarResponse>,
            now: Instant,
        ): List<EventSearchHitOut> {
            val byId = calendars.associateBy { it.id }
            val hits =
                events
                    .filter { byId[it.calendarId]?.isEnabled == true }
                    .groupBy { it.objectId.lowercase() }
                    .values
                    .mapNotNull { instances ->
                        val match = match(text, instances.first()) ?: return@mapNotNull null
                        val sorted = instances.distinctBy { EventKey.of(it) }.sortedBy { start(it) }
                        val event = sorted.firstOrNull { end(it) > now } ?: sorted.last()
                        EventSearchHitOut(
                            objectId = event.objectId,
                            recurrenceId = event.recurrenceId,
                            calendarId = event.calendarId,
                            uid = event.uid,
                            summary = event.summary,
                            dtstart = event.dtstart,
                            dtend = event.dtend,
                            tz = event.tz,
                            allDay = event.allDay,
                            location = event.location,
                            status = event.status,
                            rrule = event.rrule,
                            isRecurring = event.isRecurring,
                            organizer = event.organizer,
                            partstat = event.partstat,
                            upcoming = end(event) > now,
                            calendarHidden = byId[event.calendarId]?.isVisible == false,
                            match = match,
                        )
                    }
            val (upcoming, past) = hits.partition { it.upcoming }
            return upcoming.sortedBy { MailFormat.parseInstant(it.dtstart) } +
                past.sortedByDescending { MailFormat.parseInstant(it.dtstart) }
        }

        private fun start(event: EventInstanceOut) = MailFormat.parseInstant(event.dtstart) ?: Instant.EPOCH

        private fun end(event: EventInstanceOut) = MailFormat.parseInstant(event.dtend) ?: start(event)

        /** Where [text] is found in the event, in the server's order of fields: title, place, notes, a guest, the organizer. */
        fun match(
            text: String,
            event: EventInstanceOut,
        ): EventSearchMatchOut? {
            fun holds(value: String?) = value != null && fold(value).contains(fold(text))
            if (holds(event.summary)) return EventSearchMatchOut("title", event.summary)
            if (holds(event.location)) return EventSearchMatchOut("place", event.location.orEmpty())
            event.description?.takeIf(::holds)?.let { return EventSearchMatchOut("notes", snippet(it, text)) }
            event.attendees.firstOrNull { holds(it.cn) || holds(it.email) }?.let {
                return EventSearchMatchOut("guest", person(it.cn, it.email))
            }
            event.organizer?.takeIf { holds(it.cn) || holds(it.email) }?.let {
                return EventSearchMatchOut("organizer", person(it.cn, it.email))
            }
            return null
        }

        private fun person(
            name: String?,
            email: String,
        ) = if (name.isNullOrEmpty()) email else "$name <$email>"

        /** Lower case without accents, each character where it was: positions found in it are positions in the text. */
        internal fun fold(text: String): String =
            text
                .map { char ->
                    Normalizer
                        .normalize(char.toString(), Normalizer.Form.NFD)
                        .first()
                        .lowercaseChar()
                }.joinToString("")

        /** About thirty characters either side of the first match, on one line. */
        fun snippet(
            text: String,
            query: String,
        ): String {
            val flat = text.lines().joinToString(" ")
            val at = fold(flat).indexOf(fold(query.trim()))
            if (at < 0) return flat.take(60)
            val start = (at - 30).coerceAtLeast(0)
            val end = (at + query.trim().length + 30).coerceAtMost(flat.length)
            return (if (start > 0) "…" else "") + flat.substring(start, end) + (if (end < flat.length) "…" else "")
        }
    }
}

/**
 * A fixture run's event search: the phone's own rule over every event the fixture run holds, as a server searches
 * all of its events: the months a year either side of today as [backend] answers them (with the run's writes), the
 * events only an attendee search finds ([others]), and what the calendar holds besides. It reads them itself, so a
 * search brought back after the process ended finds what it found before.
 */
class FixtureEventSearch(
    private val calendar: CalendarStore,
    private val backend: CalendarBackend,
    private val now: () -> Instant,
    private val others: List<EventKey> = emptyList(),
) : EventSearchBackend {
    override suspend fun search(
        text: String,
        cursor: String?,
        limit: Int,
        zone: ZoneId,
    ): EventSearchResponse {
        val month = YearMonth.from(now().atZone(zone))
        val months = (-12L..12L).map { month.plusMonths(it) }
        val read = backend.months(months, zone).values.flatMap { it.events } + others.map { backend.event(it, zone) }
        calendar.knowCalendars()
        val state = calendar.state.value
        val events = (state.events.values.flatten() + read).distinctBy { EventKey.of(it) }
        return EventSearchResponse(EventSearchStore.search(text, events, state.calendars.orEmpty(), now()))
    }
}
