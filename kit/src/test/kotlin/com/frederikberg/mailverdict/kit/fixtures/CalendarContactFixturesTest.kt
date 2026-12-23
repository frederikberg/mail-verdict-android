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
import com.frederikberg.mailverdict.kit.api.getContactPhoto
import com.frederikberg.mailverdict.kit.api.getDavAccount
import com.frederikberg.mailverdict.kit.api.getEvent
import com.frederikberg.mailverdict.kit.api.getInvitationCount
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.YearMonth
import java.time.ZoneId
import javax.imageio.ImageIO

/** Fixture mode is what the screens of both areas are drawn and driven from: every call must be answered, in the shape the real client decodes. */
class CalendarContactFixturesTest {
    private val now = Instant.parse("2026-12-22T07:02:00Z")
    private val today = LocalDate.of(2026, 12, 22)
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
            val event = EventFixtures.DENTIST
            val contact = ContactFixtures.LENA
            val calendar = EventFixtures.PERSONAL

            val calendars = api.listCalendars()
            assertTrue(calendars.any { it.readOnly } && calendars.any { !it.isEnabled })
            api.createCalendar(CalendarCreateRequest(EventFixtures.SERVER, "Climbing"))
            api.updateCalendar(calendar, CalendarUpdateRequest(isVisible = false))
            api.deleteCalendar(calendar, 42)
            val month = YearMonth.now()
            api.listEvents(month.atDay(1), month.plusMonths(3).atDay(1), ZoneId.systemDefault())
            api.getEvent(event)
            assertEquals(EventFixtures.OPEN_INVITATIONS, api.getInvitationCount())
            api.createEvent(EventCreateRequest(calendar, "Lunch", "2026-12-21T12:30:00", "2026-12-21T13:30:00"))
            api.updateEvent(event, EventUpdateRequest(summary = "Lunch"))
            api.deleteEvent(event)
            api.getCalendarLinks().let {
                api.putCalendarLinks(
                    CalendarLinksUpdateRequest(it.baseRevision, emptyList()),
                )
            }
            val servers = api.listDavAccounts()
            assertEquals(listOf(EventFixtures.SERVER, EventFixtures.STUDIO_SERVER), servers.map { it.id })
            api.getDavAccount(EventFixtures.SERVER)
            api.createDavAccount(DavAccountCreateRequest("Nextcloud", "https://cloud.example.com", "alex", "x"))
            api.updateDavAccount(EventFixtures.SERVER, DavAccountUpdateRequest(isActive = true))
            api.syncDavAccount(EventFixtures.SERVER)
            api.deleteDavAccount(EventFixtures.SERVER)

            assertEquals(2, api.listAddressbooks().size)
            api.createAddressbook(AddressbookCreateRequest(EventFixtures.SERVER, "Friends"))
            assertEquals(16, api.listContacts().contacts.size)
            assertEquals(15, api.listContacts(addressbookId = ContactFixtures.BOOK).contacts.size)
            api.listContactGroups().groups.forEach { group ->
                val members = api.listContacts(group = group.id).contacts
                assertEquals("${group.name} counts its members", group.count, members.size)
            }
            api.getContact(contact)
            val photo = api.getContactPhoto(ContactFixtures.WITH_PHOTO).data
            assertNotNull("the photo is served as a picture", ImageIO.read(ByteArrayInputStream(photo)))
            assertEquals(contact, api.resolveContact("lena@example.com")?.id)
            assertNull(api.resolveContact(ContactFixtures.STRANGER))
            api.createContact(
                ContactCreateRequest(ContactFixtures.BOOK, "Ada", emails = listOf(ContactEmailIO("a@example.com"))),
            )
            api.updateContact(contact, ContactUpdateRequest(notes = "x"))
            api.deleteContact(contact)
        }

    /** The screens of the list and the detail page have every state to draw, placed around the launch moment. */
    @Test
    fun theMonthHoldsEveryKindOfEventPlacedAroundNow() =
        runBlocking {
            val events =
                api(
                    EventFixtures.routes(now, berlin) + ContactFixtures.routes(today),
                ).listEvents(LocalDate.of(2026, 12, 1), LocalDate.of(2027, 1, 1), berlin).events
            val byId = events.groupBy { it.objectId }

            fun start(id: String) = OffsetDateTime.parse(byId.getValue(id).first().dtstart).toInstant()

            assertEquals(now.minusSeconds(32 * 60), start(EventFixtures.ONE_ON_ONE))
            assertEquals(now.plusSeconds(58 * 60), start(EventFixtures.DENTIST))
            assertEquals("Europe/Berlin", byId.getValue(EventFixtures.DENTIST).single().tz)

            val standups = byId.getValue(EventFixtures.STANDUP)
            assertTrue("a weekly series is expanded to its occurrences", standups.size >= 4)
            assertTrue(standups.all { it.isRecurring && it.recurrenceId != null })
            assertEquals(standups.size, standups.map { it.recurrenceId }.toSet().size)

            assertEquals(
                "needs-action",
                byId
                    .getValue(EventFixtures.PLANNING)
                    .single()
                    .partstat
                    ?.raw,
            )
            assertEquals(
                "declined",
                byId
                    .getValue(EventFixtures.SPRINT_REVIEW)
                    .single()
                    .partstat
                    ?.raw,
            )
            byId.getValue(EventFixtures.WRAP_UP).single().let {
                assertEquals("cancelled", it.status)
                assertTrue(it.readOnly)
                assertEquals("Europe/Lisbon", it.tz)
            }
            assertEquals("transparent", byId.getValue(EventFixtures.RENEW_PASSPORT).single().transparency)
            assertTrue(byId.getValue(EventFixtures.PLUMBER).single().pending)
            assertTrue(byId.getValue(EventFixtures.PARENTS_VISIT).single().syncError != null)
            val night = byId.getValue(EventFixtures.NIGHT_TRAIN).single()
            assertTrue("crosses midnight", night.dtstart.take(10) != night.dtend.take(10))
            byId.getValue(EventFixtures.CONFERENCE).single().let { assertTrue(it.allDay && it.tz == null) }
        }

    /** Moving the launch moment moves everything with it: the same screen on another day shows the same week. */
    @Test
    fun anotherLaunchDayMovesTheEventsWithIt() =
        runBlocking {
            fun haircutDay(at: Instant) =
                runBlocking {
                    api(EventFixtures.routes(at, berlin))
                        .listEvents(
                            YearMonth.from(at.atZone(berlin)).atDay(1),
                            YearMonth.from(at.atZone(berlin)).plusMonths(1).atDay(1),
                            berlin,
                        ).events
                        .first { it.objectId == EventFixtures.HAIRCUT }
                        .dtstart
                        .take(10)
                }

            assertEquals("2026-12-24", haircutDay(now))
            assertEquals("2027-03-03", haircutDay(Instant.parse("2027-03-01T10:00:00Z")))
        }

    /** The List runs 24 months each way, so a span from each of those months has an answer; one after has none. */
    @Test
    fun everyMonthOfTheListsRangeIsAnswered() {
        val routes = EventFixtures.routes(now, berlin)
        for (offset in -24L..24L) {
            val month = YearMonth.from(today).plusMonths(offset)
            assertTrue("$month", "GET /api/calendar/events?start=${month.atDay(1)}" in routes)
        }
        assertTrue("GET /api/calendar/events?start=${YearMonth.from(today).plusMonths(25).atDay(1)}" !in routes)
    }

    /** The event page's pictures need what only the page shows: a link, the mail it came from, reminder names, overlaps. */
    @Test
    fun thePageEventsCarryWhatThePageShows() =
        runBlocking {
            val api = api(EventFixtures.routes(now, berlin, pageEvents = true))
            val train = api.getEvent(EventFixtures.TRAIN)
            assertEquals("https://www.ns.nl/en/journeyplanner", train.url)
            assertEquals(EventFixtures.TRAIN_MAIL, train.sourceMessageId)
            assertTrue(train.reminds && train.reminders.all { it.id != null && it.firesAt != null })
            val planning = api.getEvent(EventFixtures.PLANNING)
            assertEquals(listOf(EventFixtures.DENTIST), planning.overlaps?.map { it.objectId })
            assertNull("only an undecided answer has overlaps", api.getEvent(EventFixtures.DESIGN_REVIEW).overlaps)
            assertTrue(api.getEvent(EventFixtures.FAMILY_DINNER).let { it.isException && it.ownReply != null })
        }

    /**
     * The grids' all-day pictures need three days of one week holding two, four and six all-day events (one of the
     * iPhone's six is a birthday, which this phone does not draw yet), and only where they are asked for.
     */
    @Test
    fun theAllDayStackHoldsTwoFourAndFiveInOneWeekAndOnlyWhereAsked() =
        runBlocking {
            for (weekStart in listOf(java.time.DayOfWeek.MONDAY, java.time.DayOfWeek.SUNDAY)) {
                val first = today.plusDays(EventFixtures.allDayStackDay(today, weekStart))
                assertEquals(
                    "$weekStart: the three days share a week",
                    first.plusDays(2).with(
                        java.time.temporal.WeekFields
                            .of(weekStart, 1)
                            .dayOfWeek(),
                        1,
                    ),
                    first.with(
                        java.time.temporal.WeekFields
                            .of(weekStart, 1)
                            .dayOfWeek(),
                        1,
                    ),
                )
                val api = api(EventFixtures.routes(now, berlin, allDayStack = weekStart))
                val events = api.listEvents(first.withDayOfMonth(1), first.plusMonths(1), berlin).events
                val counts =
                    (0L..2L).map { offset ->
                        val day = first.plusDays(offset)
                        events.count { event ->
                            val (from, through) =
                                com.frederikberg.mailverdict.kit.calendar.CalendarTimeRules.allDayDays(
                                    com.frederikberg.mailverdict.kit.format.MailFormat
                                        .parseInstant(event.dtstart)!!,
                                    com.frederikberg.mailverdict.kit.format.MailFormat
                                        .parseInstant(event.dtend)!!,
                                )
                            event.allDay && day in from..through
                        }
                    }
                assertEquals("$weekStart", listOf(2, 4, 5), counts)
                val plain =
                    api(
                        EventFixtures.routes(now, berlin),
                    ).listEvents(first.withDayOfMonth(1), first.plusMonths(1), berlin)
                assertTrue(plain.events.none { it.objectId == EventFixtures.VACATION })
            }
        }
}
