package com.frederikberg.mailverdict.kit.calendar

import com.frederikberg.mailverdict.contract.ContactResponse
import com.frederikberg.mailverdict.contract.ContractJson
import com.frederikberg.mailverdict.contract.EventSearchHitOut
import com.frederikberg.mailverdict.contract.EventSearchMatchOut
import com.frederikberg.mailverdict.contract.EventSearchResponse
import com.frederikberg.mailverdict.kit.net.ApiError
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId
import java.util.concurrent.CopyOnWriteArrayList

/** A search server that records what it was asked, answers from a script, and can answer late or fail. */
private class ScriptedSearchServer : EventSearchBackend {
    val answers = HashMap<String, EventSearchResponse>()
    val delays = HashMap<String, Long>()
    val pages = HashMap<String, EventSearchResponse>()

    @Volatile var failure: ApiError? = null
    val queries = CopyOnWriteArrayList<String>()

    override suspend fun search(
        text: String,
        cursor: String?,
        limit: Int,
        zone: ZoneId,
    ): EventSearchResponse {
        queries += text
        delays[text]?.let { delay(it) }
        failure?.let { throw it }
        if (cursor != null) return pages[cursor] ?: EventSearchResponse(emptyList())
        return answers[text] ?: EventSearchResponse(emptyList())
    }
}

/**
 * Event search against a scripted server: what is asked while typing, the order and the words of its rows, the
 * saved months searched offline, when the sections count, the last searches. The cases are the iPhone kit's
 * (`CalendarSearchAndSettingsTests`), on Wednesday 23 December 2026, 14:02 in Berlin.
 */
class EventSearchStoreTest {
    private val now: Instant = LocalDateTime.parse("2026-12-23T14:02").atZone(BERLIN).toInstant()
    private val clock = CalendarClock(BERLIN, clock24 = true)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @After
    fun tearDown() {
        scope.cancel()
    }

    private fun hit(
        n: Int,
        summary: String,
        upcoming: Boolean,
        hidden: Boolean = false,
        field: String = "title",
    ): EventSearchHitOut {
        val start = now.plusSeconds((if (upcoming) n else -n) * 86_400L)
        return EventSearchHitOut(
            objectId = "o$n",
            calendarId = "cal-1",
            uid = "$n",
            summary = summary,
            dtstart = start.toString(),
            dtend = start.plusSeconds(1800).toString(),
            tz = "Europe/Berlin",
            allDay = false,
            location = "Praxis",
            status = "confirmed",
            isRecurring = false,
            upcoming = upcoming,
            calendarHidden = hidden,
            match = EventSearchMatchOut(field, if (field == "notes") "…from the dentist…" else summary),
        )
    }

    private fun calendarStore(backend: FakeCalendarBackend = FakeCalendarBackend()) =
        CalendarStore(backend, MemoryCalendarCopy(), scope, {
            BERLIN
        }, { now.atZone(BERLIN).toLocalDate() }, { now.toEpochMilli() })

    private fun made(
        server: EventSearchBackend,
        calendar: CalendarStore = calendarStore(),
        recents: EventSearchRecents = MemoryEventSearchRecents(),
        debounceMs: Long = 300,
    ) = EventSearchStore(server, calendar, recents, scope, { now }, { BERLIN }, debounceMs)

    private suspend fun until(condition: suspend () -> Boolean) {
        withTimeout(5_000) { while (!condition()) delay(5) }
    }

    /** Typing quickly asks once for the last text; an answer for an earlier text that arrives late never replaces it. */
    @Test
    fun typingAsksOnceAndALateAnswerForOlderTextIsDropped() =
        runBlocking {
            val server = ScriptedSearchServer()
            server.answers["dent"] = EventSearchResponse(listOf(hit(1, "Dentist old", upcoming = true)))
            server.delays["dent"] = 300
            server.answers["dentist"] = EventSearchResponse(listOf(hit(2, "Dentist", upcoming = true)))
            val store = made(server, debounceMs = 40)
            for (text in listOf("d", "de", "den", "dent")) store.queryChanged(text)
            delay(80)
            store.queryChanged("dentist")
            until { store.state.value.searchedQuery == "dentist" }
            delay(400)
            assertEquals(
                listOf("Dentist"),
                store.state.value.hits
                    .map { it.summary },
            )
            assertEquals(listOf("dent", "dentist"), server.queries.toList())
        }

    /** Upcoming before past whatever order the hits come in; where a hit matched and a hidden calendar reach its row. */
    @Test
    fun upcomingBeforePastWithWhereItMatchedAndHiddenCalendars() =
        runBlocking {
            val server = ScriptedSearchServer()
            server.answers["dentist"] =
                EventSearchResponse(
                    listOf(
                        hit(5, "Call insurance", upcoming = false, hidden = true, field = "notes"),
                        hit(1, "Dentist", upcoming = true),
                        hit(3, "Dentist", upcoming = false),
                        hit(9, "Dentist: check-up", upcoming = true),
                    ),
                    truncated = true,
                )
            val store = made(server)
            store.submit("dentist")
            assertEquals(
                listOf(true, true, false, false),
                store.state.value.hits
                    .map { it.upcoming },
            )
            assertTrue(store.state.value.truncated)
            val drawn =
                EventSearchList.sections(
                    store.state.value.hits,
                    "dentist",
                    listOf(calendar("cal-1")),
                    now,
                    clock,
                )
            assertEquals(listOf("Dentist", "Dentist: check-up"), drawn.upcoming.map { it.title.plain })
            assertTrue(
                drawn.upcoming[1]
                    .title.pieces
                    .first()
                    .marked,
            )
            val insurance = drawn.past.single { it.title.plain == "Call insurance" }
            assertTrue(insurance.inHiddenCalendar)
            assertEquals(EventSearchRow.Symbol.Notes, insurance.details.first().symbol)
            assertTrue(
                insurance.details
                    .first()
                    .text.pieces
                    .any { it.marked && it.text == "dentist" },
            )
            assertTrue(drawn.past.all { it.isPast })
        }

    /** Without a connection the phone searches its own copy and says so; a series is one hit, at its next occurrence. */
    @Test
    fun offlineTheCopyIsSearchedAndSaidToBe() =
        runBlocking {
            val month = YearMonth.of(2026, 12)
            val backend = FakeCalendarBackend()
            val series =
                (0..2).map { week ->
                    val start = now.plusSeconds((week * 7 - 7) * 86_400L)
                    event("o20", start.toString(), start.plusSeconds(1800).toString(), "Dentist round").copy(
                        recurrenceId = "r$week",
                        rrule = "FREQ=WEEKLY",
                        isRecurring = true,
                    )
                }
            val lunch =
                event("o21", now.plusSeconds(3600).toString(), now.plusSeconds(7200).toString(), "Lunch").copy(
                    location = "Dentist bar",
                )
            backend.events[month] = series + lunch
            val calendar = calendarStore(backend)
            calendar.open()
            until { calendar.state.value.status(month) is MonthStatus.Loaded }
            val server = ScriptedSearchServer().apply { failure = ApiError.Transport("offline") }
            val store = made(server, calendar)
            store.submit("dentist")
            assertTrue(store.state.value.source is EventSearchStore.Source.Phone)
            val hits = store.state.value.hits
            assertEquals(1, hits.count { it.summary == "Dentist round" })
            assertEquals("r1", hits.single { it.summary == "Dentist round" }.recurrenceId)
            assertEquals("place", hits.single { it.summary == "Lunch" }.match.field)
            assertFalse("the saved months only", store.state.value.isComplete)
        }

    /** The sections count only a list holding every hit; a page that failed is asked for again from where the list ended. */
    @Test
    fun onlyAWholeListIsCountedAndAFailedPageIsAskedForAgain() =
        runBlocking {
            val server = ScriptedSearchServer()
            server.answers["dentist"] =
                EventSearchResponse(listOf(hit(1, "Dentist", upcoming = true)), truncated = true)
            val store = made(server)
            store.submit("dentist")
            assertFalse("cut short by the server", store.state.value.isComplete)

            server.answers["dentist"] =
                EventSearchResponse(listOf(hit(1, "Dentist", upcoming = true)), nextCursor = "page-2")
            server.pages["page-2"] = EventSearchResponse(listOf(hit(2, "Dentist again", upcoming = true)))
            store.submit("dentist")
            server.failure = ApiError.Detail("Search failed", 500)
            store.loadMore()
            assertNotNull(store.state.value.moreFailure)
            assertNull("the top of the list stays as it was", store.state.value.failure)
            assertFalse(store.state.value.isComplete)
            assertEquals(1, store.state.value.hits.size)
            server.failure = null
            store.loadMore()
            assertEquals(
                listOf("Dentist", "Dentist again"),
                store.state.value.hits
                    .map { it.summary },
            )
            assertTrue(store.state.value.isComplete)
        }

    /** An older server without event search says so; another failure is said with its reason. */
    @Test
    fun aServerWithoutSearchAndAFailureAreToldApart() =
        runBlocking {
            val server = ScriptedSearchServer().apply { failure = ApiError.Detail("Not Found", 404) }
            val store = made(server)
            store.submit("dentist")
            assertTrue(store.state.value.unsupported)
            assertNull(store.state.value.failure)
            server.failure = ApiError.Detail("Search failed", 500)
            store.submit("dentist")
            assertFalse(store.state.value.unsupported)
            assertNotNull(store.state.value.failure)
        }

    /** The last five searches, newest first, once each. */
    @Test
    fun theLastFiveSearchesAreKept() =
        runBlocking {
            val recents = MemoryEventSearchRecents()
            val store = made(ScriptedSearchServer(), recents = recents)
            for (query in listOf("one", "two", "three", "Two", "four", "five", "six")) store.submit(query)
            assertEquals(listOf("six", "five", "four", "Two", "three"), store.state.value.recent)
            assertEquals(store.state.value.recent, recents.load())
        }

    /**
     * The phone's own Birthdays are found as the calendar draws them, from the server's search and offline alike:
     * once per person, their next birthday, among the upcoming hits by its day.
     */
    @Test
    fun aPersonsNextBirthdayIsFoundAmongTheUpcomingHits() =
        runBlocking {
            val calendar = calendarStore()
            calendar.open()
            calendar.setBirthdays(
                listOf(
                    ContractJson.decodeFromString(
                        ContactResponse.serializer(),
                        """{"id":"c1","addressbook_id":"ab","addressbook_name":"Personal","read_only":false,""" +
                            """"summary":"Clara Neumann","birthday":"1992-12-21"}""",
                    ),
                ),
            )
            val server = ScriptedSearchServer()
            server.answers["clara"] =
                EventSearchResponse(
                    listOf(
                        hit(1, "Lunch with Clara", upcoming = true),
                        hit(400, "Clara's farewell", upcoming = true),
                        hit(3, "Clara visits", upcoming = false),
                    ),
                )
            val store = made(server, calendar)
            store.submit("clara")
            val hits = store.state.value.hits
            assertEquals(
                listOf("Lunch with Clara", "Clara Neumann’s birthday", "Clara's farewell", "Clara visits"),
                hits.map { it.summary },
            )
            val birthday = hits[1]
            assertEquals("the next one, past this year's", "2027-12-21", birthday.dtstart.take(10))
            assertEquals("c1", BirthdayCalendar.contactId(EventKey(birthday.objectId, birthday.recurrenceId)))
            server.failure = ApiError.Transport("offline")
            store.submit("clara")
            assertTrue(store.state.value.source is EventSearchStore.Source.Phone)
            assertEquals(
                listOf("Clara Neumann’s birthday"),
                store.state.value.hits
                    .map { it.summary },
            )
        }

    /** A hit in another year carries its year in the date column and its time at the end of the place line. */
    @Test
    fun aHitInAnotherYearSaysItsYearAndKeepsItsTimeOnThePlaceLine() {
        val later = hit(176, "Dentist: check-up", upcoming = true).copy(location = "Praxis Dr. Weber")
        val row = EventSearchList.row(later, "dentist", null, now, clock)
        assertEquals("2027", row.secondText)
        assertTrue(
            row.details
                .single()
                .text.plain,
            row.details
                .single()
                .text.plain
                .startsWith("Praxis Dr. Weber · "),
        )
    }

    /** A series says how often in a few words on a line of its own, above the detail that matched. */
    @Test
    fun aSeriesSaysHowOftenInAFewWords() {
        val breakfast =
            hit(50, "Team breakfast", upcoming = false, field = "guest").copy(
                rrule = "FREQ=MONTHLY;BYMONTHDAY=3;COUNT=6",
                isRecurring = true,
                match = EventSearchMatchOut("guest", "A. Dentist"),
            )
        val row = EventSearchList.row(breakfast, "dentist", null, now, clock)
        assertEquals(listOf("repeats monthly", "guest: A. Dentist"), row.details.map { it.text.plain })
        val cases =
            mapOf(
                "FREQ=DAILY" to "repeats daily",
                "FREQ=WEEKLY;BYDAY=MO,WE" to "repeats weekly",
                "FREQ=WEEKLY;INTERVAL=2" to "repeats every 2 weeks",
                "FREQ=YEARLY;UNTIL=20300101T000000Z" to "repeats yearly",
                "RRULE:FREQ=MONTHLY;INTERVAL=3" to "repeats every 3 months",
                "X-NOTHING=1" to "repeats",
            )
        for ((rule, words) in cases) assertEquals(rule, words, RecurrenceSentence.short(rule))
        assertEquals(null, RecurrenceSentence.short(null))
        // Alone, it is the line, and a hit of another year ends it with its time.
        val alone =
            hit(400, "Team breakfast", upcoming = false).copy(
                rrule = "FREQ=MONTHLY;BYMONTHDAY=3;COUNT=6",
                isRecurring = true,
                location = null,
            )
        val line =
            EventSearchList
                .row(alone, "team", null, now, clock)
                .details
                .single()
                .text.plain
        assertTrue(line, line.startsWith("repeats monthly · "))
    }
}
