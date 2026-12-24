package com.frederikberg.mailverdict.kit.calendar

import com.frederikberg.mailverdict.contract.ContactCreateRequest
import com.frederikberg.mailverdict.contract.ContactEmailIO
import com.frederikberg.mailverdict.contract.ContactNameIO
import com.frederikberg.mailverdict.contract.ContactResponse
import com.frederikberg.mailverdict.contract.ContactUpdateRequest
import com.frederikberg.mailverdict.contract.EventUpdateRequest
import com.frederikberg.mailverdict.contract.Partstat
import com.frederikberg.mailverdict.contract.RespondRequest
import com.frederikberg.mailverdict.kit.auth.AuthMode
import com.frederikberg.mailverdict.kit.contacts.ApiContactBookSource
import com.frederikberg.mailverdict.kit.contacts.ContactBookSource
import com.frederikberg.mailverdict.kit.contacts.FixtureContactWrites
import com.frederikberg.mailverdict.kit.fixtures.ContactFixtures
import com.frederikberg.mailverdict.kit.fixtures.EventFixtures
import com.frederikberg.mailverdict.kit.fixtures.FixtureInterceptor
import com.frederikberg.mailverdict.kit.fixtures.Fixtures
import com.frederikberg.mailverdict.kit.format.MailFormat
import com.frederikberg.mailverdict.kit.net.ApiClient
import com.frederikberg.mailverdict.kit.net.RequestFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * A fixture run answers what was sent, so a person walking the app on a device can judge the screen after a write:
 * a hidden calendar stays hidden when the List reads the calendars again, an answer is dated and on the guest row,
 * an overlap follows a moved event, a new contact is the one saved, and search finds every event by its words.
 */
class FixtureRunTest {
    private val zone = ZoneId.of("Europe/Berlin")
    private val now = Instant.parse("2026-12-23T13:02:00Z")
    private val today = LocalDate.of(2026, 12, 23)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @After
    fun tearDown() {
        scope.cancel()
    }

    private val api =
        ApiClient(
            RequestFactory("http://fixture.invalid", "Test phone") { AuthMode.None },
            OkHttpClient
                .Builder()
                .addInterceptor(FixtureInterceptor(Fixtures.routes + Fixtures.calendarAndContactRoutes(now, zone)))
                .build(),
        )

    private lateinit var store: CalendarStore

    private val backend =
        FixtureCalendarWrites(
            ApiCalendarBackend(api),
            now = { now },
            answerAddress = { store.state.value.answerAddress(it) },
        )

    private suspend fun opened(): CalendarStore {
        store = CalendarStore(backend, NoCalendarCopy, scope, { zone }, { today }, { now.toEpochMilli() })
        store.open()
        return store
    }

    private fun climbingDrawn(state: CalendarState): Boolean {
        val model = CalendarListModel.of(state, now, zone, today)
        val climbing = state.calendar(EventFixtures.CLIMBING)?.let(CalendarColor::resolve)
        return model.rows.any { it is CalendarRow.Event && it.event.calendarId == EventFixtures.CLIMBING } ||
            model.dayColors.values.any { climbing in it }
    }

    /** Hidden in Calendars: gone from the List and the strip's dots at once, and still gone when the List opens. */
    @Test
    fun aHiddenCalendarStaysHiddenWhenTheCalendarsAreReadAgain() =
        runBlocking {
            val store = opened()
            assertTrue("Bouldering is in the List before", climbingDrawn(store.state.value))
            val manage =
                CalendarManageStore(
                    store,
                    FixtureCalendarManage(ApiCalendarManageBackend(api), backend::keepCalendar) {
                        store.state.value.calendar(it)
                    },
                )
            assertEquals(null, manage.toggleShown(EventFixtures.CLIMBING))
            assertFalse("gone at once", climbingDrawn(store.state.value))
            // Back on the List, which opens the store again and so reads the calendars from the server.
            store.open()
            assertEquals(
                false,
                store.state.value
                    .calendar(EventFixtures.CLIMBING)
                    ?.isVisible,
            )
            assertFalse("still gone after the calendars were read again", climbingDrawn(store.state.value))
        }

    /** An answer sent is dated now, and the person's own guest row says it. */
    @Test
    fun anAnswerIsDatedAndOnThePersonsGuestRow() =
        runBlocking {
            val store = opened()
            val invitation =
                store.state.value.events.values
                    .flatten()
                    .first { it.partstat == Partstat.NeedsAction && it.attendees.isNotEmpty() }
            val own = store.state.value.answerAddress(invitation.calendarId)
            assertNotNull("the invitation's calendar answers as one of the person's addresses", own)
            assertTrue(invitation.attendees.any { it.email.equals(own, ignoreCase = true) })
            val answered =
                backend.respond(
                    invitation.objectId,
                    RespondRequest("identity", Partstat.Accepted, recurrenceId = invitation.recurrenceId),
                )
            assertEquals(now.toString(), answered.ownReply?.updatedAt)
            assertEquals(
                Partstat.Accepted,
                answered.attendees.first { it.email.equals(own, ignoreCase = true) }.partstat,
            )
        }

    /** The undecided invitation names the event it overlaps at its time, and not at all once that one moved away. */
    @Test
    fun anOverlapFollowsTheMovedEvent() =
        runBlocking {
            val store = opened()
            val all =
                store.state.value.events.values
                    .flatten()
            val invitation = all.first { !it.overlaps.isNullOrEmpty() }
            val overlap = invitation.overlaps!!.first()
            val other = all.first { EventKey.of(it) == EventKey(overlap.objectId.lowercase(), overlap.recurrenceId) }
            val twoDays = { at: String -> MailFormat.parseInstant(at)!!.plusSeconds(2 * 86_400).toString() }
            backend.update(
                other.objectId,
                EventUpdateRequest(dtstart = twoDays(other.dtstart), dtend = twoDays(other.dtend)),
            )
            val reread = backend.event(EventKey.of(invitation), zone)
            assertTrue(
                "moved off the invitation's time",
                reread.overlaps.orEmpty().none { it.objectId.equals(overlap.objectId, ignoreCase = true) },
            )
        }

    /** A new contact is answered as the one that was sent, and read back by its id. */
    @Test
    fun aNewContactIsTheOneSent() =
        runBlocking {
            val source = FixtureContactWrites(ApiContactBookSource(api)) { "new-1" }
            val book = source.addressbooks().first()
            val made =
                source.create(
                    ContactCreateRequest(
                        book.id,
                        name = ContactNameIO(given = "Noor", family = "Haddad"),
                        emails = listOf(ContactEmailIO("noor@example.com")),
                    ),
                )
            assertEquals("Noor Haddad", made.summary)
            assertEquals(listOf("noor@example.com"), made.emails.map { it.email })
            assertEquals(made, source.contact("new-1"))
            assertFalse(made.summary.contains("Lena"))
        }

    /** A contact made in the run can be changed and deleted: the canned routes never hear of its id. */
    @Test
    fun aContactMadeInTheRunCanBeEditedAndDeleted() =
        runBlocking {
            val source = FixtureContactWrites(ApiContactBookSource(api)) { "new-1" }
            val book = source.addressbooks().first()
            source.create(ContactCreateRequest(book.id, name = ContactNameIO(given = "Noor", family = "Haddad")))
            val edited = source.update("new-1", ContactUpdateRequest(title = "Designer"))
            assertEquals("Designer", edited.title)
            assertEquals("Designer", source.contact("new-1")?.title)
            source.delete("new-1")
            assertEquals(null, source.contact("new-1"))
        }

    /** Every edit of a canned contact goes to the canned routes, the second as the first; the page reads the last. */
    @Test
    fun aCannedContactsSecondEditStillGoesToTheCannedRoutes() =
        runBlocking {
            val sent = mutableListOf<ContactUpdateRequest>()
            val canned =
                object : ContactBookSource by ApiContactBookSource(api) {
                    override suspend fun update(
                        id: String,
                        request: ContactUpdateRequest,
                    ): ContactResponse {
                        sent += request
                        return ApiContactBookSource(api).update(id, request)
                    }
                }
            val source = FixtureContactWrites(canned)
            source.update(ContactFixtures.LENA, ContactUpdateRequest(title = "Designer"))
            source.update(ContactFixtures.LENA, ContactUpdateRequest(title = "Architect"))
            assertEquals(listOf("Designer", "Architect"), sent.map { it.title })
            assertEquals("Architect", source.contact(ContactFixtures.LENA)?.title)
        }

    /** The lunch only Lena's page lists is in its month too, so Show in calendar lands on a row a re-read keeps. */
    @Test
    fun lenasLunchIsInItsMonthRead() =
        runBlocking {
            val listing =
                FixtureCalendarWrites(
                    ApiCalendarBackend(api),
                    alsoListed = ContactFixtures.eventsOnlyWithLena.map { EventKey(it, null) },
                )
            val tomorrow = today.plusDays(1)
            val events =
                listing
                    .months(listOf(java.time.YearMonth.from(tomorrow)), zone)
                    .values
                    .single()
                    .events
            assertTrue(events.map { it.summary }.toString(), events.any { it.summary == "Lunch with Lena" })
        }

    /** Search finds an event by its words wherever it is, the lunch only Lena's search lists too, with nothing held. */
    @Test
    fun searchFindsEveryFixtureEventByItsWordsWithNothingHeld() =
        runBlocking {
            store = CalendarStore(backend, NoCalendarCopy, scope, { zone }, { today }, { now.toEpochMilli() })
            val search =
                FixtureEventSearch(
                    store,
                    backend,
                    { now },
                    ContactFixtures.eventsOnlyWithLena.map { EventKey(it, null) },
                )
            val titles =
                search
                    .search("lunch", null, 50, zone)
                    .hits
                    .map { it.summary }
                    .toSet()
            assertTrue("$titles", "Lunch with Lena" in titles)
            assertTrue("$titles", titles.any { it == "Team lunch" })
        }
}
