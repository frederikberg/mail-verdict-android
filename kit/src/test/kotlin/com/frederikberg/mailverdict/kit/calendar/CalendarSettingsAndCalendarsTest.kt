package com.frederikberg.mailverdict.kit.calendar

import com.frederikberg.mailverdict.contract.CalendarCreateRequest
import com.frederikberg.mailverdict.contract.CalendarLinkRowOut
import com.frederikberg.mailverdict.contract.CalendarResponse
import com.frederikberg.mailverdict.contract.CalendarUpdateRequest
import com.frederikberg.mailverdict.contract.ContactResponse
import com.frederikberg.mailverdict.contract.ContractJson
import com.frederikberg.mailverdict.contract.DavAccountResponse
import com.frederikberg.mailverdict.contract.DavAccountState
import com.frederikberg.mailverdict.kit.contacts.ContactStore
import com.frederikberg.mailverdict.kit.contacts.FakeBookSource
import com.frederikberg.mailverdict.kit.contacts.MemoryCopy
import com.frederikberg.mailverdict.kit.net.ApiError
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import com.frederikberg.mailverdict.kit.contacts.contact as bookContact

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

    /**
     * Settings, the calendars list and the quick sheet read one answer to where new events go; picking the calendar
     * the setting already names takes this phone back to it from its own last pick, and writes nothing.
     */
    @Test
    fun pickingTheDefaultAlreadySetTakesThePhoneBackToIt() =
        runBlocking {
            val server = SettingsServer()
            val calendar = calendarStore().also { it.open() }
            val store = CalendarSettingsStore(calendar, server)
            store.load()
            calendar.calendarPicked("work")
            assertEquals(
                "work",
                calendar.state.value.newEventDefaults.calendar
                    ?.id,
            )
            store.setCalendar("personal")
            assertEquals(
                "personal",
                calendar.state.value.newEventDefaults.calendar
                    ?.id,
            )
            assertTrue("the setting held it already", server.writes.isEmpty())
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
            assertTrue(failure, failure.contains("The length stays 1 h."))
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
        assertEquals("1 task list is not shown here: it holds tasks, not events.", sheet.todoLine)
        assertEquals(listOf("Nextcloud: Password rejected"), sheet.serverErrors)

        // One answering calendar is said once too, and a server whose account is its own name is headed by the name.
        val alone =
            CalendarsSheet
                .of(
                    calendars().map { it.copy(davAccountName = "alice") },
                    mapOf("personal" to "alice@test.local"),
                    "personal",
                    listOf(server.copy(name = "alice", username = "Alice")),
                    birthdaysShown = true,
                ).groups
                .single()
        assertEquals("alice", alone.title)
        assertEquals("Personal answers invitations as alice@test.local.", alone.answersLine)
        assertEquals("New events go here", alone.rows.single { it.id == "personal" }.detail)
    }

    /** A calendar's invitation facts read as sentences, the calendar they land in named; the general setting said once. */
    @Test
    fun aCalendarsInvitationFactsReadAsSentencesAndTheGeneralSettingIsSaidOnce() {
        val work = calendars().single { it.id == "work" }
        val page = CalendarPageModel.of(work, "sam@example.com", links, general = 15, calendars = calendars())
        assertEquals(CalendarPageModel.DefaultReminder.General, page.defaultReminder)
        assertNull(page.defaultReminderLine)
        // Following the general setting reads apart from a value of the calendar's own.
        assertEquals("General (15 min)", page.defaultReminderValue)
        assertEquals(
            listOf("Replies go out from sam@example.com.", "New invitations to sam@example.com land in Personal."),
            page.invitationLines,
        )
        val personal = CalendarPageModel.of(calendars().first(), "sam@example.com", links, 15, calendars())
        assertEquals("New invitations land in this calendar.", personal.invitationLines[1])
        val unlinked = CalendarPageModel.of(calendars()[2], null, links, 15, calendars())
        assertTrue(unlinked.invitationLines.isEmpty())
        assertTrue(unlinked.answersLine.startsWith("No address is linked"))
        // Links that could not be read say nothing about where invitations land, rather than something untrue.
        val unread = CalendarPageModel.of(calendars().first(), "sam@example.com", null, 15, calendars())
        assertEquals(listOf("Replies go out from sam@example.com."), unread.invitationLines)
    }

    private class ManageServer : CalendarManageBackend {
        val updates = mutableListOf<Pair<String, CalendarUpdateRequest>>()
        val answer: CalendarResponse = calendar("work")

        /** Holds each answer until completed: what the screen shows while a change is on its way. */
        var gate: CompletableDeferred<Unit>? = null
        var refusal: ApiError? = null

        override suspend fun update(
            id: String,
            request: CalendarUpdateRequest,
        ): CalendarResponse {
            updates += id to request
            gate?.await()
            refusal?.let { throw it }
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

    /** A tap on a circle shows at once; refused, the circle goes back and the sentence says what stays and why. */
    @Test
    fun aCircleFlipsAtOnceAndGoesBackWithASentenceWhenRefused() =
        runBlocking {
            val server = ManageServer()
            val calendar = calendarStore().also { it.open() }
            val store = CalendarManageStore(calendar, server)
            val gate = CompletableDeferred<Unit>()
            server.gate = gate
            server.refusal = ApiError.Transport("no route to host")
            val answer = async { store.toggleShown("work") }
            withTimeout(5_000) { while (server.updates.isEmpty()) delay(5) }
            assertEquals(
                false,
                calendar.state.value
                    .calendar("work")
                    ?.isVisible,
            )
            gate.complete(Unit)
            assertEquals("Not changed. The server cannot be reached. work is still shown.", answer.await())
            assertEquals(
                true,
                calendar.state.value
                    .calendar("work")
                    ?.isVisible,
            )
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

    /**
     * An address book larger than one page: the contacts on the phone are the whole book once its read has gone
     * through every page, and the Birthdays drawn from them hold every person's birthday in the loaded years.
     */
    @Test
    fun aBookOfSeveralPagesGivesEveryBirthday() =
        runBlocking {
            val book =
                (1..7).map { n ->
                    bookContact("p$n", "Person $n", birthday = "1990-0$n-1$n")
                }
            val source = FakeBookSource(book, pageSize = 3)
            val contacts = ContactStore(source, MemoryCopy(), scope)
            contacts.start()
            withTimeout(5_000) { while (contacts.state.value.completeAtMs == null) delay(5) }
            assertTrue("the read went page by page", source.cursorsAsked.size >= 3)
            val calendar = calendarStore().also { it.open() }
            calendar.setBirthdays(contacts.state.value.book.contacts)
            assertEquals(
                (1..7).map { "p$it" }.toSet(),
                calendar.state.value.birthdays
                    .filter { it.day.year == 2027 }
                    .map { it.contactId }
                    .toSet(),
            )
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
            // In the strips the birthday is the cake beside the day's number, not a dot.
            assertFalse(BirthdayCalendar.COLOR in model().dayColors[today].orEmpty())
            assertEquals(listOf("Clara Neumann’s birthday"), model().dayBirthdays[today]?.map { it.title })
            calendar.showBirthdays(false)
            assertNull(model().dayBirthdays[today])
            assertTrue(
                model().rows.filterIsInstance<CalendarRow.Event>().none {
                    it.event.calendarId ==
                        BirthdayCalendar.ID
                },
            )
        }

    /** Week numbers are a choice this phone keeps, beside its other choices; a file written before it shows them. */
    @Test
    fun weekNumbersAreAChoiceThisPhoneKeeps() =
        runBlocking {
            val root =
                java.nio.file.Files
                    .createTempDirectory("phone-choices")
                    .toFile()
            try {
                CalendarPhoneChoices.write(root, CalendarPhoneChoices(showsDeclined = true, showsWeekNumbers = false))
                assertEquals(
                    CalendarPhoneChoices(showsDeclined = true, showsWeekNumbers = false),
                    CalendarPhoneChoices.read(root),
                )
                java.io.File(root, "phone.json").writeText("""{"shows_declined":true,"shows_birthdays":false}""")
                assertTrue(CalendarPhoneChoices.read(root).showsWeekNumbers)
            } finally {
                root.deleteRecursively()
            }
        }
}
