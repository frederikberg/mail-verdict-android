package com.frederikberg.mailverdict.kit.fixtures

import com.frederikberg.mailverdict.contract.AddressbookCreateRequest
import com.frederikberg.mailverdict.contract.CalendarCreateRequest
import com.frederikberg.mailverdict.contract.CalendarLinksUpdateRequest
import com.frederikberg.mailverdict.contract.CalendarUpdateRequest
import com.frederikberg.mailverdict.contract.ContactCreateRequest
import com.frederikberg.mailverdict.contract.ContactEmailIO
import com.frederikberg.mailverdict.contract.ContactUpdateRequest
import com.frederikberg.mailverdict.contract.DavAccountCreateRequest
import com.frederikberg.mailverdict.contract.DavAccountUpdateRequest
import com.frederikberg.mailverdict.contract.EventCreateRequest
import com.frederikberg.mailverdict.contract.EventUpdateRequest
import com.frederikberg.mailverdict.kit.api.createAddressbook
import com.frederikberg.mailverdict.kit.api.createCalendar
import com.frederikberg.mailverdict.kit.api.createContact
import com.frederikberg.mailverdict.kit.api.createDavAccount
import com.frederikberg.mailverdict.kit.api.createEvent
import com.frederikberg.mailverdict.kit.api.deleteCalendar
import com.frederikberg.mailverdict.kit.api.deleteContact
import com.frederikberg.mailverdict.kit.api.deleteDavAccount
import com.frederikberg.mailverdict.kit.api.deleteEvent
import com.frederikberg.mailverdict.kit.api.getCalendarLinks
import com.frederikberg.mailverdict.kit.api.getContact
import com.frederikberg.mailverdict.kit.api.getDavAccount
import com.frederikberg.mailverdict.kit.api.getEvent
import com.frederikberg.mailverdict.kit.api.listAddressbooks
import com.frederikberg.mailverdict.kit.api.listCalendars
import com.frederikberg.mailverdict.kit.api.listContactGroups
import com.frederikberg.mailverdict.kit.api.listContacts
import com.frederikberg.mailverdict.kit.api.listDavAccounts
import com.frederikberg.mailverdict.kit.api.listEvents
import com.frederikberg.mailverdict.kit.api.putCalendarLinks
import com.frederikberg.mailverdict.kit.api.resolveContact
import com.frederikberg.mailverdict.kit.api.syncDavAccount
import com.frederikberg.mailverdict.kit.api.updateCalendar
import com.frederikberg.mailverdict.kit.api.updateContact
import com.frederikberg.mailverdict.kit.api.updateDavAccount
import com.frederikberg.mailverdict.kit.api.updateEvent
import com.frederikberg.mailverdict.kit.auth.AuthMode
import com.frederikberg.mailverdict.kit.net.ApiClient
import com.frederikberg.mailverdict.kit.net.RequestFactory
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZonedDateTime

/** Fixture mode is what the screens of both areas are drawn and driven from: every call must be answered, in the shape the real client decodes. */
class CalendarContactFixturesTest {
    private val today = LocalDate.of(2026, 12, 21)
    private val berlin = ZoneId.of("Europe/Berlin")

    private fun api(routes: Map<String, String>) =
        ApiClient(
            RequestFactory("http://fixture.invalid", "Test phone") { AuthMode.None },
            OkHttpClient.Builder().addInterceptor(FixtureInterceptor(routes)).build(),
        )

    /** The launch-day fixtures that every run of the app uses. */
    @Test
    fun everyCallOfBothAreasIsAnsweredInFixtureMode() =
        runBlocking {
            val api = api(Fixtures.routes)
            val event = EventFixtures.LUNCH
            val contact = ContactFixtures.LENA
            val calendar = EventFixtures.PERSONAL

            val calendars = api.listCalendars()
            assertTrue(calendars.any { it.readOnly } && calendars.any { !it.isVisible })
            api.createCalendar(CalendarCreateRequest(EventFixtures.SERVER, "Climbing"))
            api.updateCalendar(calendar, CalendarUpdateRequest(isVisible = false))
            api.deleteCalendar(calendar, 42)
            api.listEvents(YearMonth.now(), ZoneId.systemDefault())
            api.getEvent(event)
            api.createEvent(EventCreateRequest(calendar, "Lunch", "2026-12-21T12:30:00", "2026-12-21T13:30:00"))
            api.updateEvent(event, EventUpdateRequest(summary = "Lunch"))
            api.deleteEvent(event)
            api.getCalendarLinks().let {
                api.putCalendarLinks(
                    CalendarLinksUpdateRequest(it.baseRevision, emptyList()),
                )
            }
            val servers = api.listDavAccounts()
            assertEquals(listOf(EventFixtures.SERVER), servers.map { it.id })
            api.getDavAccount(EventFixtures.SERVER)
            api.createDavAccount(DavAccountCreateRequest("Nextcloud", "https://cloud.example.com", "alex", "x"))
            api.updateDavAccount(EventFixtures.SERVER, DavAccountUpdateRequest(isActive = true))
            api.syncDavAccount(EventFixtures.SERVER)
            api.deleteDavAccount(EventFixtures.SERVER)

            assertEquals(2, api.listAddressbooks().size)
            api.createAddressbook(AddressbookCreateRequest(EventFixtures.SERVER, "Friends"))
            assertEquals(13, api.listContacts().contacts.size)
            assertEquals(12, api.listContacts(addressbookId = ContactFixtures.BOOK).contacts.size)
            api.listContactGroups().groups.forEach { group ->
                val members = api.listContacts(group = group.id).contacts
                assertEquals("${group.name} counts its members", group.count, members.size)
            }
            api.getContact(contact)
            assertEquals(contact, api.resolveContact("lena@example.com")?.id)
            assertNull(api.resolveContact(ContactFixtures.STRANGER))
            api.createContact(
                ContactCreateRequest(ContactFixtures.BOOK, "Ada", emails = listOf(ContactEmailIO("a@example.com"))),
            )
            api.updateContact(contact, ContactUpdateRequest(notes = "x"))
            api.deleteContact(contact)
        }

    /** The screens of the list and the detail page have every state to draw, on the days around the launch day. */
    @Test
    fun theMonthHoldsEveryKindOfEventOnDaysCountedFromToday() =
        runBlocking {
            val events =
                api(
                    EventFixtures.routes(today, berlin) + ContactFixtures.routes(today),
                ).listEvents(YearMonth.of(2026, 12), berlin).events
            val byId = events.groupBy { it.objectId }

            val dentist = byId.getValue(EventFixtures.DENTIST).single()
            assertEquals(
                ZonedDateTime.of(2026, 12, 21, 15, 30, 0, 0, berlin).toInstant(),
                java.time.OffsetDateTime
                    .parse(dentist.dtstart)
                    .toInstant(),
            )
            assertEquals("Europe/Berlin", dentist.tz)

            val standups = byId.getValue(EventFixtures.STANDUP)
            assertTrue("a weekly series is expanded to its occurrences", standups.size >= 4)
            assertTrue(standups.all { it.isRecurring && it.recurrenceId != null })
            assertEquals(standups.size, standups.map { it.recurrenceId }.toSet().size)

            val review = byId.getValue(EventFixtures.DESIGN_REVIEW).single()
            assertEquals("needs-action", review.partstat?.raw)
            assertEquals("cancelled", byId.getValue(EventFixtures.CANCELLED_WORKSHOP).single().status)
            assertEquals("transparent", byId.getValue(EventFixtures.FOCUS).single().transparency)
            assertTrue(
                byId.getValue(EventFixtures.WINTER_BREAK).single().let {
                    it.readOnly &&
                        it.allDay &&
                        it.tz == null
                },
            )
            assertTrue(byId.getValue(EventFixtures.UNSAVED).single().pending)
            assertTrue(byId.getValue(EventFixtures.CLIMBING).single().syncError != null)
            assertEquals("Europe/Lisbon", byId.getValue(EventFixtures.LISBON_CALL).single().tz)
            val night = byId.getValue(EventFixtures.NIGHT_TRAIN).single()
            assertTrue("crosses midnight", night.dtstart.take(10) != night.dtend.take(10))
            assertTrue(byId.getValue(EventFixtures.CONFERENCE).single().allDay)
        }

    /** Moving the launch day moves everything with it: the same screen on another day shows the same week. */
    @Test
    fun anotherLaunchDayMovesTheEventsWithIt() =
        runBlocking {
            fun lunchDay(day: LocalDate) =
                runBlocking {
                    api(EventFixtures.routes(day, berlin))
                        .listEvents(YearMonth.from(day), berlin)
                        .events
                        .first { it.objectId == EventFixtures.LUNCH }
                        .dtstart
                        .take(10)
                }

            assertEquals("2026-12-21", lunchDay(LocalDate.of(2026, 12, 21)))
            assertEquals("2027-03-05", lunchDay(LocalDate.of(2027, 3, 5)))
        }

    /** The List runs 24 months each way, so each of those months has an answer; the one after has none. */
    @Test
    fun everyMonthOfTheListsRangeIsAnswered() {
        val routes = EventFixtures.routes(today, berlin)
        for (offset in -24L..24L) {
            val month = YearMonth.from(today).plusMonths(offset)
            assertTrue("$month", "GET /api/calendar/events?month=$month" in routes)
        }
        assertTrue("GET /api/calendar/events?month=${YearMonth.from(today).plusMonths(25)}" !in routes)
    }
}
