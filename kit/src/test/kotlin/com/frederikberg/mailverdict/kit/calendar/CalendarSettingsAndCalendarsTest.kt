package com.frederikberg.mailverdict.kit.calendar

import com.frederikberg.mailverdict.contract.CalendarCreateRequest
import com.frederikberg.mailverdict.contract.CalendarLinkRowOut
import com.frederikberg.mailverdict.contract.CalendarResponse
import com.frederikberg.mailverdict.contract.CalendarUpdateRequest
import com.frederikberg.mailverdict.contract.ContactResponse
import com.frederikberg.mailverdict.contract.ContractJson
import com.frederikberg.mailverdict.contract.DavAccountResponse
import com.frederikberg.mailverdict.contract.DavAccountState
import com.frederikberg.mailverdict.kit.net.ApiError
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * The calendar's settings, the calendars list and a calendar's page, and the phone's Birthdays: what each write
 * sends, what reaches new events, what each row says. The cases are the iPhone kit's
 * (`CalendarSearchAndSettingsTests`, `CalendarAnsweringTests`' calendars list, `CalendarBirthdaysTests`).
 */
class CalendarSettingsAndCalendarsTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @After
    fun tearDown() {
        scope.cancel()
    }

    /** One server behind both doors: what a settings write keeps is what the calendar directory reads back. */
    private class SettingsServer(
        private val directory: FakeCalendarBackend? = null,
    ) : CalendarSettingsBackend {
        var settings =
            JsonObject(
                mapOf(
                    CalendarDefaults.LENGTH to JsonPrimitive(60),
                    CalendarDefaults.CALENDAR to JsonPrimitive("personal"),
                    CalendarDefaults.REMINDER to JsonPrimitive(15),
                ),
            )
        var refusal: ApiError? = null
        val writes = mutableListOf<JsonObject>()

        override suspend fun read() = settings

        override suspend fun write(values: JsonObject): JsonObject {
            writes += values
            refusal?.let { throw it }
            settings = JsonObject(settings + values)
            directory?.settings = NewEventSettings.of(settings)
            return settings
        }
    }

    private fun calendarStore(backend: FakeCalendarBackend = FakeCalendarBackend()): CalendarStore {
        backend.calendars = listOf(calendar("personal"), calendar("work"), calendar("hidden", visible = false))
        backend.settings = NewEventSettings(60, "personal")
        return CalendarStore(backend, MemoryCalendarCopy(), scope)
    }

    /** Each row writes only its own setting; what the server keeps is what new events start with. */
    @Test
    fun eachDefaultIsWrittenAloneAndReachesNewEvents() =
        runBlocking {
            val directory = FakeCalendarBackend()
            val server = SettingsServer(directory)
            val calendar = calendarStore(directory).also { it.open() }
            val store = CalendarSettingsStore(calendar, server)
            store.load()
            store.setLength(30)
            store.setCalendar("work")
            store.setReminder(null)
            assertEquals(
                listOf(
                    setOf(CalendarDefaults.LENGTH),
                    setOf(CalendarDefaults.CALENDAR),
                    setOf(CalendarDefaults.REMINDER),
                ),
                server.writes.map {
                    it.keys
                },
            )
            assertEquals(JsonPrimitive("work"), server.writes[1][CalendarDefaults.CALENDAR])
            assertEquals(
                "no reminder is sent as null, not left out",
                JsonNull,
                server.writes[2][CalendarDefaults.REMINDER],
            )
            assertEquals(
                "30 minutes",
                CalendarSettingsStore.lengthText(
                    store.state.value.defaults!!
                        .lengthMinutes,
                ),
            )
            assertEquals(
                "None",
                CalendarSettingsStore.reminderText(
                    store.state.value.defaults!!
                        .reminderMinutes,
                ),
            )
            assertEquals(
                "work",
                calendar.state.value.settings
                    ?.defaultCalendarId,
            )
            assertEquals(30, calendar.state.value.newEventDefaults.lengthMinutes)
        }

    /** The default calendar the person sets is where the next new event on this phone goes, also after another was used here. */
    @Test
    fun theDefaultCalendarSetIsWhereTheNextNewEventGoesOnAPhoneThatUsedAnother() =
        runBlocking {
            val calendar = calendarStore().also { it.open() }
            val store = CalendarSettingsStore(calendar, SettingsServer())
            store.load()
            calendar.calendarPicked("personal")
            assertEquals(
                "personal",
                calendar.state.value.newEventDefaults.calendar
                    ?.id,
            )
            store.setCalendar("work")
            assertEquals(
                "the setting just changed wins",
                "work",
                calendar.state.value.newEventDefaults.calendar
                    ?.id,
            )
            calendar.calendarPicked("personal")
            assertEquals(
                "a later pick is kept",
                "personal",
                calendar.state.value.newEventDefaults.calendar
                    ?.id,
            )
        }

    /** A refused change puts the value back and says which value stays. */
    @Test
    fun aRefusedChangeKeepsTheOldValueAndSaysWhich() =
        runBlocking {
            val server = SettingsServer()
            val calendar = calendarStore().also { it.open() }
            val store = CalendarSettingsStore(calendar, server)
            store.load()
            server.refusal = ApiError.Detail("Settings are read-only", 403)
            store.setLength(90)
            assertEquals(
                60,
                store.state.value.defaults
                    ?.lengthMinutes,
            )
            val failure =
                store.state.value.failure
                    .orEmpty()
            assertTrue(failure, failure.contains("Settings are read-only"))
            assertTrue(failure, failure.contains("The length stays 1 hour."))
            assertEquals(
                60,
                calendar.state.value.settings
                    ?.defaultEventDurationMinutes,
            )
        }

    // The calendars list

    private val links =
        listOf(
            CalendarLinkRowOut(
                "id-1",
                "sam@example.com",
                "a1",
                listOf("personal", "work"),
                receivesInvitationsCalendarId = "personal",
            ),
        )

    private fun calendars() =
        listOf(
            calendar("personal").copy(displayName = "Personal", identityId = "id-1"),
            calendar("work").copy(displayName = "Work", identityId = "id-1"),
            calendar("hidden", visible = false).copy(displayName = "Hidden one"),
            calendar("off", enabled = false).copy(displayName = "Old project"),
            calendar("todo").copy(displayName = "Todos", holdsEvents = false),
        )

    /** One address for several calendars is said once under their server; the rows keep only their own facts. */
    @Test
    fun oneAddressForSeveralCalendarsIsSaidOnceUnderTheirServer() {
        val server =
            DavAccountResponse(
                "dav-1",
                "Nextcloud",
                "https://x",
                "sam",
                true,
                DavAccountState.Error,
                "Password rejected",
                createdAt = "",
                updatedAt = "",
            )
        val sheet =
            CalendarsSheet.of(
                calendars(),
                mapOf("personal" to "sam@example.com", "work" to "sam@example.com"),
                "personal",
                listOf(server),
                birthdaysShown = true,
            )
        val group = sheet.groups.single()
        assertEquals("Nextcloud · sam", group.title)
        assertEquals("Personal and Work answer invitations as sam@example.com.", group.answersLine)
        assertEquals("New events go here", group.rows.single { it.id == "personal" }.detail)
        assertNull(group.rows.single { it.id == "work" }.detail)
        assertEquals("Hidden", group.rows.single { it.id == "hidden" }.detail)
        assertEquals("1 calendar not shown in this list", sheet.notShownLine)
        assertEquals(listOf("Old project"), sheet.notShown.map { it.name })
        assertEquals("1 to-do list holds no events", sheet.todoLine)
        assertEquals(listOf("Nextcloud: Password rejected"), sheet.serverErrors)
    }

    /** A calendar's invitation facts read as sentences, the calendar they land in named; the general setting said once. */
    @Test
    fun aCalendarsInvitationFactsReadAsSentencesAndTheGeneralSettingIsSaidOnce() {
        val work = calendars().single { it.id == "work" }
        val page = CalendarPageModel.of(work, "sam@example.com", links, general = 15, calendars = calendars())
        assertEquals(CalendarPageModel.DefaultReminder.General, page.defaultReminder)
        assertNull(page.defaultReminderLine)
        assertEquals("15 min", page.defaultReminderValue)
        assertEquals(
            listOf("Replies go out from sam@example.com.", "New invitations to sam@example.com land in Personal."),
            page.invitationLines,
        )
        val personal = CalendarPageModel.of(calendars().first(), "sam@example.com", links, 15, calendars())
        assertEquals("New invitations land in this calendar.", personal.invitationLines[1])
        val unlinked = CalendarPageModel.of(calendars()[2], null, links, 15, calendars())
        assertTrue(unlinked.invitationLines.isEmpty())
        assertTrue(unlinked.answersLine.startsWith("No address is linked"))
    }

    private class ManageServer : CalendarManageBackend {
        val updates = mutableListOf<Pair<String, CalendarUpdateRequest>>()
        val answer: CalendarResponse = calendar("work")

        override suspend fun update(
            id: String,
            request: CalendarUpdateRequest,
        ): CalendarResponse {
            updates += id to request
            return answer
        }

        override suspend fun create(request: CalendarCreateRequest) = answer
    }

    private fun body(request: CalendarUpdateRequest): Map<String, JsonElement> =
        ContractJson.encodeToJsonElement(CalendarUpdateRequest.serializer(), request) as JsonObject

    /** Each change of a calendar sends its own key; the server's colour back and the general reminder are explicit nulls. */
    @Test
    fun eachCalendarChangeSendsOneKeyAndTheServersColourIsANull() =
        runBlocking {
            val server = ManageServer()
            val store = CalendarManageStore(calendarStore().also { it.open() }, server)
            store.setColor("work", null)
            store.setNotifies("work", false)
            store.setDefaultReminder("work", CalendarPageModel.DefaultReminder.General)
            store.toggleShown("work")
            assertEquals(mapOf("color_override" to JsonNull), body(server.updates[0].second))
            assertEquals(mapOf("notify_reminders" to JsonPrimitive(false)), body(server.updates[1].second))
            assertEquals(
                mapOf("default_reminder_minutes" to JsonNull, "reminders_enabled" to JsonNull),
                body(server.updates[2].second),
            )
            assertEquals(mapOf("is_visible" to JsonPrimitive(false)), body(server.updates[3].second))
        }

    // Birthdays

    private fun contact(
        n: Int,
        given: String,
        birthday: String?,
    ) = ContractJson.decodeFromString(
        ContactResponse.serializer(),
        """{"id":"c$n","addressbook_id":"ab","addressbook_name":"Personal","read_only":false,""" +
            """"summary":"$given Neumann",""" +
            """"birthday":${birthday?.let { "\"$it\"" } ?: "null"}}""",
    )

    private fun entry(
        entries: List<BirthdayEntry>,
        n: Int,
        year: Int,
    ) = entries.firstOrNull { it.contactId == "c$n" && it.day.year == year }

    @Test
    fun theAgeIsSaidOnlyWhenTheYearOfBirthIsKnown() {
        val entries =
            BirthdayCalendar.entries(
                listOf(
                    contact(1, "Clara", "1992-12-21"),
                    contact(2, "Felix", "--12-25"),
                    contact(3, "Jonas", "1604-12-23"),
                ),
                2026..2026,
            )
        assertEquals("turns 34", entry(entries, 1, 2026)?.age)
        assertEquals("Clara Neumann’s birthday", entry(entries, 1, 2026)?.title)
        assertEquals(LocalDate.of(2026, 12, 21), entry(entries, 1, 2026)?.day)
        assertNull(entry(entries, 2, 2026)!!.age)
        assertNull(entry(entries, 3, 2026)!!.age)
    }

    @Test
    fun theTwentyNinthOfFebruaryFallsOnTheTwentyEighthInAYearWithoutIt() {
        val entries = BirthdayCalendar.entries(listOf(contact(1, "Lea", "2000-02-29")), 2027..2028)
        assertEquals(LocalDate.of(2027, 2, 28), entry(entries, 1, 2027)?.day)
        assertEquals(LocalDate.of(2028, 2, 29), entry(entries, 1, 2028)?.day)
        assertEquals("turns 28", entry(entries, 1, 2028)?.age)
    }

    @Test
    fun nothingIsDrawnBeforeTheYearOfBirthAndNoAgeOnTheDayOfBirth() {
        val entries = BirthdayCalendar.entries(listOf(contact(1, "Mia", "2026-03-01")), 2025..2027)
        assertNull(entry(entries, 1, 2025))
        assertNull(entry(entries, 1, 2026)!!.age)
        assertEquals("turns 1", entry(entries, 1, 2027)?.age)
    }

    /** A birthday is a Free all-day row in its own colour that names the age, opens its person, and hides with its circle. */
    @Test
    fun aBirthdayIsAFreeAllDayRowThatHidesWithItsCircle() =
        runBlocking {
            val today = LocalDate.of(2026, 12, 23)
            val calendar = CalendarStore(FakeCalendarBackend(), MemoryCalendarCopy(), scope, { BERLIN }, { today })
            calendar.open()
            calendar.setBirthdays(listOf(contact(1, "Clara", "1992-12-23")))
            val now = today.atTime(14, 2).atZone(BERLIN).toInstant()
            val model = { CalendarListModel.of(calendar.state.value, now, BERLIN, today) }
            val row =
                model().rows.filterIsInstance<CalendarRow.Event>().single {
                    it.event.calendarId ==
                        BirthdayCalendar.ID
                }
            assertEquals("Clara Neumann’s birthday", row.event.summary)
            assertTrue(row.look.free)
            assertTrue(row.event.allDay)
            assertEquals(today, row.day)
            assertEquals(BirthdayCalendar.COLOR, row.color)
            assertEquals(EventDetail.Birthday("turns 34"), row.detail)
            assertEquals("c1", BirthdayCalendar.contactId(EventKey.of(row.event)))
            assertTrue(BirthdayCalendar.COLOR in model().dayColors.getValue(today))
            calendar.showBirthdays(false)
            assertTrue(
                model().rows.filterIsInstance<CalendarRow.Event>().none {
                    it.event.calendarId ==
                        BirthdayCalendar.ID
                },
            )
        }
}
