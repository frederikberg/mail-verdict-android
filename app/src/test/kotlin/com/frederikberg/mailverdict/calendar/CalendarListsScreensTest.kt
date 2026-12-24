package com.frederikberg.mailverdict.calendar

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import com.frederikberg.mailverdict.contacts.ContactsLook
import com.frederikberg.mailverdict.contract.CalendarLinkRowOut
import com.frederikberg.mailverdict.contract.CalendarResponse
import com.frederikberg.mailverdict.contract.ContractJson
import com.frederikberg.mailverdict.contract.EventSearchHitOut
import com.frederikberg.mailverdict.contract.EventSearchMatchOut
import com.frederikberg.mailverdict.kit.calendar.CalendarClock
import com.frederikberg.mailverdict.kit.calendar.CalendarDefaults
import com.frederikberg.mailverdict.kit.calendar.CalendarPageModel
import com.frederikberg.mailverdict.kit.calendar.CalendarSettingsStore
import com.frederikberg.mailverdict.kit.calendar.CalendarsSheet
import com.frederikberg.mailverdict.kit.calendar.EventSearchList
import com.frederikberg.mailverdict.kit.fixtures.EventFixtures
import com.frederikberg.mailverdict.kit.push.CalendarNotificationChoice
import com.frederikberg.mailverdict.kit.push.CalendarNotificationSection
import com.frederikberg.mailverdict.kit.push.CalendarNotificationSettings
import com.frederikberg.mailverdict.kit.push.NotificationPermission
import com.frederikberg.mailverdict.push.CalendarNotificationCallbacks
import com.frederikberg.mailverdict.push.CalendarNotificationTags
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.serialization.builtins.ListSerializer
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Calendar settings, search and the calendars with a calendar's page, drawn from the fixture run's calendars at the
 * pictures' moment, in light, dark and the larger text sizes, on a narrow and a short phone. Each is handed exactly
 * the callbacks its route wires.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
class CalendarListsScreensTest {
    @get:Rule
    val compose = createComposeRule()

    private val done = mutableListOf<String>()
    private val now = CalendarTestData.now
    private val clock = CalendarClock(CalendarTestData.zone, clock24 = true)
    private val routes = CalendarTestData.routes()
    private val calendars =
        ContractJson.decodeFromString(
            ListSerializer(CalendarResponse.serializer()),
            routes.getValue("GET /api/calendars"),
        )
    private val writable = calendars.filter { !it.readOnly && it.isEnabled && it.holdsEvents }

    private data class Look(
        val dark: Boolean = false,
        val scale: Float? = null,
    )

    private var look by mutableStateOf(Look())

    private fun show(content: @Composable () -> Unit) =
        compose.setContent { ContactsLook(dark = look.dark, scale = look.scale, content = content) }

    private fun picture(name: String) = compose.onRoot().captureRoboImage("build/outputs/roborazzi/calendar-$name.png")

    private fun everyLook(name: String) {
        for ((suffix, next) in listOf(
            "" to Look(),
            "-dark" to Look(dark = true),
            "-larger" to Look(scale = 1.5f),
            "-large" to Look(scale = 2f),
        )) {
            look = next
            compose.waitForIdle()
            picture("$name$suffix")
        }
        look = Look()
        compose.waitForIdle()
    }

    // Settings

    private fun notifications(
        permission: NotificationPermission = NotificationPermission.Allowed,
        pushWorks: Boolean = true,
        exactAlarms: Boolean = true,
        invitations: Boolean = true,
        notice: String? = null,
    ) = CalendarNotificationSettings.State(
        CalendarNotificationChoice(answered = true, reminders = true, invitations = invitations),
        permission,
        pushWorks,
        exactAlarms,
        notice,
    )

    private fun settingsState(
        permission: NotificationPermission = NotificationPermission.Allowed,
        failure: String? = null,
        notifications: CalendarNotificationSettings.State = notifications(permission),
    ) = CalendarSettingsScreenState(
        defaults =
            CalendarSettingsStore.State(
                defaults = CalendarDefaults(30, EventFixtures.PERSONAL, 15),
                failure = failure,
            ),
        calendar = writable.first { it.id == EventFixtures.PERSONAL },
        settingCalendar = null,
        calendars = writable,
        notifications = notifications,
        showsDeclined = false,
    )

    private val settingsCallbacks =
        CalendarSettingsCallbacks(
            onBack = { done += "back" },
            onCalendar = { done += "calendar:$it" },
            onLength = { done += "length:$it" },
            onReminder = { done += "reminder:$it" },
            onShowDeclined = { done += "declined:$it" },
            onShowWeekNumbers = { done += "week-numbers:$it" },
            onConnectServer = { done += "connect" },
            onOpenCalendars = { done += "calendars" },
            notifications =
                CalendarNotificationCallbacks(
                    onReminders = { done += "reminders:$it" },
                    onInvitations = { done += "invitations:$it" },
                    onWarningAction = { done += "warning:$it" },
                ),
        )

    @Test
    fun settingsSayWhatNewEventsStartWithAndHoldThisPhonesSwitches() {
        show { CalendarSettingsScreen(settingsState(), settingsCallbacks) }
        everyLook("c8-4")
        compose.onNodeWithTag(CalendarSettingsTags.LENGTH).performClick()
        compose.onNodeWithTag(CalendarSettingsTags.choice(CalendarSettingsTags.LENGTH, "60")).performClick()
        // Each switch row toggles from its words as from its switch.
        compose.onNodeWithText("Event reminders").performClick()
        compose.onNodeWithText("Invitations").performClick()
        compose
            .onNodeWithTag(CalendarSettingsTags.WEEK_NUMBERS)
            .performScrollTo()
            .assertIsOn()
        // The row's words toggle it, not only the switch beside them.
        compose.onNodeWithText("Week numbers").performClick()
        compose
            .onNodeWithTag(CalendarSettingsTags.DECLINED)
            .performScrollTo()
            .assertIsOff()
            .performClick()
        compose.onNodeWithTag(CalendarSettingsTags.CALENDARS).performScrollTo().performClick()
        assertEquals(
            listOf(
                "length:60",
                "reminders:false",
                "invitations:false",
                "week-numbers:false",
                "declined:true",
                "calendars",
            ),
            done,
        )
    }

    /** With the system's notifications off, the card says so and both switches say nothing can show. */
    @Test
    fun withNotificationsDeniedTheSettingsSayNothingCanShow() {
        show { CalendarSettingsScreen(settingsState(NotificationPermission.Denied), settingsCallbacks) }
        everyLook("c8-6")
        compose.onNodeWithTag(CalendarNotificationTags.WARNING).assertIsDisplayed()
    }

    /** The card that comes with a switch's change stands under the switches: the row just turned does not move. */
    @Test
    fun aWarningThatComesWithASwitchMovesNoRow() {
        var state by mutableStateOf(settingsState())
        show { CalendarSettingsScreen(state, settingsCallbacks) }
        val before = compose.onNodeWithText("Event reminders").getBoundsInRoot().top
        state = settingsState(NotificationPermission.Denied)
        compose.waitForIdle()
        compose.onNodeWithTag(CalendarNotificationTags.WARNING).assertExists()
        assertEquals(before, compose.onNodeWithText("Event reminders").getBoundsInRoot().top)
    }

    /** Without push the card says only what this phone knows will show, and its action leads to the push settings. */
    @Test
    fun withoutPushOnlyTheRemindersThisPhoneKnowsShow() {
        show {
            CalendarSettingsScreen(
                settingsState(notifications = notifications(pushWorks = false)),
                settingsCallbacks,
            )
        }
        compose.waitForIdle()
        picture("c8-6-no-push")
        compose.onNodeWithTag(CalendarNotificationTags.WARNING_ACTION).performClick()
        assertEquals(listOf("warning:${CalendarNotificationSection.Warning.Action.PushSettings}"), done)
    }

    /** Without exact alarms the reminders' line says they may be late; a switch the server was not told says so. */
    @Test
    fun withoutExactAlarmsTheRemindersLineSaysTheyMayBeLate() {
        val state =
            notifications(exactAlarms = false, invitations = false, notice = CalendarNotificationSettings.NOT_TOLD)
        show { CalendarSettingsScreen(settingsState(notifications = state), settingsCallbacks) }
        compose.waitForIdle()
        picture("c8-4-inexact")
        compose.onNodeWithText(CalendarNotificationSection.INEXACT_LINE).assertIsDisplayed()
        compose.onNodeWithTag(CalendarNotificationTags.INVITATIONS).assertIsOff()
        compose.onNodeWithTag(CalendarNotificationTags.NOTICE).assertIsDisplayed()
    }

    @Test
    fun aRefusedSettingSaysWhichValueStays() {
        show {
            CalendarSettingsScreen(
                settingsState(failure = "Not saved. Settings are read-only. The length stays 30 min."),
                settingsCallbacks,
            )
        }
        compose.waitForIdle()
        picture("c8-4-refused")
        compose.onNodeWithTag(CalendarSettingsTags.FAILURE).assertIsDisplayed()
        // The section's own explanation stays beside the refusal.
        compose.onNodeWithText("What a new event starts with", substring = true).assertIsDisplayed()
    }

    /**
     * The phone's last pick outranks the setting: the row names where new events go, says the setting under it, and
     * the setting's calendar picked again is the way back.
     */
    @Test
    fun theCalendarRowNamesWhereNewEventsGoAndTheWayBackToTheSetting() {
        val work = writable.first { it.id == EventFixtures.WORK }
        val personal = writable.first { it.id == EventFixtures.PERSONAL }
        show {
            CalendarSettingsScreen(settingsState().copy(calendar = work, settingCalendar = personal), settingsCallbacks)
        }
        compose.waitForIdle()
        picture("c8-4-last-pick")
        compose.onNodeWithText("Your default is ${personal.displayName}", substring = true).assertIsDisplayed()
        compose.onNodeWithTag(CalendarSettingsTags.CALENDAR).performClick()
        compose
            .onNodeWithTag(CalendarSettingsTags.choice(CalendarSettingsTags.CALENDAR, EventFixtures.PERSONAL))
            .performClick()
        assertEquals(listOf("calendar:${EventFixtures.PERSONAL}"), done)
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp-xxhdpi")
    fun settingsOnANarrowPhone() {
        show { CalendarSettingsScreen(settingsState(), settingsCallbacks) }
        compose.waitForIdle()
        picture("c8-4-360")
        look = Look(scale = 1.3f)
        compose.waitForIdle()
        picture("c8-4-360-1.3")
    }

    // Search

    private fun hit(
        id: String,
        summary: String,
        days: Long,
        hour: Int,
        minutes: Int = 0,
        upcoming: Boolean = days >= 0,
        location: String? = null,
        field: String = "title",
        match: String = summary,
        rrule: String? = null,
        hidden: Boolean = false,
    ): EventSearchHitOut {
        val start =
            CalendarTestData.today
                .plusDays(days)
                .atTime(hour, minutes)
                .atZone(CalendarTestData.zone)
                .toInstant()
        return EventSearchHitOut(
            objectId = id,
            calendarId = if (hidden) EventFixtures.WORK else EventFixtures.PERSONAL,
            uid = id,
            summary = summary,
            dtstart = start.toString(),
            dtend = start.plusSeconds(2700).toString(),
            allDay = false,
            location = location,
            status = "confirmed",
            rrule = rrule,
            isRecurring = rrule != null,
            upcoming = upcoming,
            calendarHidden = hidden,
            match = EventSearchMatchOut(field, match),
        )
    }

    private val hits =
        listOf(
            hit(EventFixtures.DENTIST, "Dentist", 0, 15, location = "Praxis Dr. Weber, Theaterstr. 12"),
            hit("s1", "Dentist: check-up", 176, 9, 30, location = "Praxis Dr. Weber"),
            hit("s2", "Dentist", -14, 10, location = "Praxis Dr. Weber"),
            hit(
                "s3",
                "Call insurance",
                -330,
                16,
                field = "notes",
                match = "…the invoice from the dentist from November…",
            ),
            hit(
                "s4",
                "Team breakfast",
                -415,
                8,
                30,
                field = "guest",
                match = "A. Dentist <a.dentist@example.org>",
                rrule = "FREQ=MONTHLY;COUNT=6",
                hidden = true,
            ),
        )

    private fun searchState(
        complete: Boolean = true,
        notice: EventSearchScreenState.Notice? = null,
    ) = EventSearchScreenState(
        showsRecent = false,
        recent = emptyList(),
        sections = EventSearchList.sections(hits, "dentist", calendars, now, clock),
        complete = complete,
        searching = false,
        searchedQuery = "dentist",
        notice = notice,
    )

    private val searchCallbacks =
        EventSearchCallbacks(
            onBack = { done += "back" },
            onQuery = { done += "query:$it" },
            onSubmit = { done += "submit:$it" },
            onOpen = { done += "open:${it.key.objectId}" },
            onNoticeAction = { done += "again" },
            onLoadMore = { done += "more" },
            onClearRecent = { done += "clear recent" },
        )

    /** Opened again on the last words, search takes new typing in their place ("lunch", never "dentistlunch"). */
    @Test
    fun searchOpenedAgainReplacesItsOldWordsWithWhatIsTyped() {
        show { EventSearchScreen(searchState(), searchCallbacks, initialQuery = "dentist") }
        compose.onNodeWithTag(EventSearchTags.FIELD).performTextInput("lunch")
        compose.onNodeWithTag(EventSearchTags.FIELD).assertTextContains("lunch")
        assertEquals("query:lunch", done.last())
    }

    @Test
    fun searchShowsUpcomingBeforePastWithWhereEachMatched() {
        show { EventSearchScreen(searchState(), searchCallbacks, initialQuery = "dentist", focusOnOpen = false) }
        everyLook("c9-6")
        compose.onNodeWithText("Upcoming · 2").assertIsDisplayed()
        compose.onNodeWithTag(EventSearchTags.row(EventFixtures.DENTIST)).performClick()
        assertEquals(listOf("open:${EventFixtures.DENTIST}"), done)
    }

    /** New words searched over the last hits: those fade under a bar over the list's top, and nothing moves. */
    @Test
    fun theLastHitsFadeUnderASignWhileTheNewWordsAreSearched() {
        show {
            EventSearchScreen(
                searchState().copy(searching = true),
                searchCallbacks,
                initialQuery = "dentis",
                focusOnOpen = false,
            )
        }
        compose.waitForIdle()
        picture("c9-6-searching")
        compose.onNodeWithTag(EventSearchTags.SEARCHING).assertIsDisplayed()
        compose.onNodeWithText("Upcoming · 2").assertIsDisplayed()
    }

    /** The phone's own Birthdays are found too, in their colour, opening the person; a hidden calendar is named. */
    @Test
    fun aBirthdayIsAHitAndAHiddenCalendarIsNamed() {
        val clara =
            com.frederikberg.mailverdict.kit.calendar.BirthdayCalendar.searchHits(
                com.frederikberg.mailverdict.kit.calendar.BirthdayCalendar.entries(
                    listOf(
                        ContractJson.decodeFromString(
                            com.frederikberg.mailverdict.contract.ContactResponse
                                .serializer(),
                            """{"id":"c1","addressbook_id":"ab","addressbook_name":"Personal","read_only":false,""" +
                                """"summary":"Clara Dentist","birthday":"1992-12-28"}""",
                        ),
                    ),
                    2026..2027,
                ),
                "dentist",
                CalendarTestData.today,
                shown = true,
            )
        val state =
            searchState().copy(
                sections =
                    EventSearchList.sections(
                        com.frederikberg.mailverdict.kit.calendar.EventSearchStore
                            .ordered(hits + clara),
                        "dentist",
                        calendars,
                        now,
                        clock,
                    ),
            )
        show { EventSearchScreen(state, searchCallbacks, initialQuery = "dentist", focusOnOpen = false) }
        compose.waitForIdle()
        picture("c9-6-birthday")
        compose.onNodeWithText("Clara Dentist’s birthday").assertIsDisplayed()
        compose.onNodeWithText("In Work, a hidden calendar", substring = true).performScrollTo().assertIsDisplayed()
    }

    /** Brought back after the process was gone, the field's words are searched again, not left over the last searches. */
    @Test
    fun theFieldsWordsAreSearchedAgainWhenTheScreenIsBroughtBack() {
        val restoration = StateRestorationTester(compose)
        restoration.setContent {
            ContactsLook(dark = false, scale = null) {
                EventSearchScreen(
                    searchState().copy(showsRecent = true, recent = listOf("Lena")),
                    searchCallbacks,
                    initialQuery = "",
                    focusOnOpen = false,
                )
            }
        }
        compose.onNodeWithTag(EventSearchTags.FIELD).performTextInput("dentist")
        done.clear()
        restoration.emulateSavedInstanceStateRestore()
        compose.waitForIdle()
        assertEquals(listOf("query:dentist"), done)
    }

    @Test
    fun aSearchCutShortSaysSoAndCountsNothing() {
        show {
            EventSearchScreen(
                searchState(
                    complete = false,
                    notice =
                        EventSearchScreenState.Notice(
                            "The search ran out of time: some events may be missing. A longer word searches faster.",
                            "Search again",
                        ),
                ),
                searchCallbacks,
                initialQuery = "dentist",
                focusOnOpen = false,
            )
        }
        compose.waitForIdle()
        picture("c9-6-truncated")
        compose.onNodeWithText("Upcoming").assertIsDisplayed()
        compose.onNodeWithTag(EventSearchTags.NOTICE_ACTION).performClick()
        assertEquals(listOf("again"), done)
    }

    @Test
    fun anEmptyQueryShowsTheLastSearches() {
        show {
            EventSearchScreen(
                searchState().copy(showsRecent = true, recent = listOf("dentist", "Lena", "offsite")),
                searchCallbacks,
                initialQuery = "",
                focusOnOpen = false,
            )
        }
        compose.waitForIdle()
        picture("c9-6-recent")
        compose.onNodeWithTag(EventSearchTags.recent("Lena")).performClick()
        compose.onNodeWithTag(EventSearchTags.CLEAR_RECENT).performClick()
        assertEquals(listOf("submit:Lena", "clear recent"), done)
    }

    @Test
    @Config(qualifiers = "w740dp-h360dp-xxhdpi")
    fun searchOnAShortWindow() {
        show { EventSearchScreen(searchState(), searchCallbacks, initialQuery = "dentist", focusOnOpen = false) }
        compose.waitForIdle()
        picture("c9-6-short")
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp-xxhdpi")
    fun searchOnANarrowPhone() {
        show { EventSearchScreen(searchState(), searchCallbacks, initialQuery = "dentist", focusOnOpen = false) }
        compose.waitForIdle()
        picture("c9-6-360")
        look = Look(scale = 1.3f)
        compose.waitForIdle()
        picture("c9-6-360-1.3")
    }

    // The calendars and a calendar's page

    private val links =
        listOf(
            CalendarLinkRowOut(
                "id-1",
                "alex@example.com",
                "a1",
                listOf(EventFixtures.PERSONAL, EventFixtures.WORK),
                receivesInvitationsCalendarId = EventFixtures.PERSONAL,
            ),
        )

    private val sheet =
        CalendarsSheet.of(
            calendars,
            mapOf(EventFixtures.PERSONAL to "alex@example.com", EventFixtures.WORK to "alex@example.com"),
            EventFixtures.PERSONAL,
            emptyList(),
            birthdaysShown = true,
        )

    private val calendarsCallbacks =
        CalendarsCallbacks(
            onBack = { done += "back" },
            onToggle = { done += "toggle:$it" },
            onOpenPage = { done += "page:$it" },
            onNew = { done += "new" },
            onNotShown = { done += "not shown" },
            onBirthdays = { done += "birthdays" },
        )

    @Test
    fun theCalendarsSayWhatATapDoesAndOpenAPageFromItsInfo() {
        show { CalendarsScreen(sheet, emptySet(), calendarsCallbacks) }
        everyLook("c8-1")
        compose.onNodeWithText(CalendarsSheet.VISIBILITY_LINE).performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag(CalendarsTags.row(EventFixtures.WORK)).performScrollTo().performClick()
        compose.onNodeWithTag(CalendarsTags.info(EventFixtures.WORK)).performClick()
        assertEquals(listOf("toggle:${EventFixtures.WORK}", "page:${EventFixtures.WORK}"), done)
    }

    /** A hidden calendar is a ring and says so; the list ends with how events are drawn. */
    @Test
    fun aHiddenCalendarIsARingAndTheListEndsWithHowEventsAreDrawn() {
        val hidden =
            CalendarsSheet.of(
                calendars.map { if (it.id == EventFixtures.CLIMBING) it.copy(isVisible = false) else it },
                mapOf(EventFixtures.PERSONAL to "alex@example.com", EventFixtures.WORK to "alex@example.com"),
                EventFixtures.PERSONAL,
                emptyList(),
                birthdaysShown = false,
            )
        show { CalendarsScreen(hidden, emptySet(), calendarsCallbacks) }
        compose.waitForIdle()
        picture("c8-1-hidden")
        compose.onNodeWithText("Hidden").assertIsDisplayed()
        compose.onNodeWithTag(CalendarsTags.LEGEND).performScrollTo()
        picture("c8-1-legend")
        compose.onNodeWithText("You answered Tentative").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp-xxhdpi")
    fun theCalendarsOnANarrowPhone() {
        show { CalendarsScreen(sheet, emptySet(), calendarsCallbacks) }
        compose.waitForIdle()
        picture("c8-1-360")
        look = Look(scale = 1.3f)
        compose.waitForIdle()
        picture("c8-1-360-1.3")
    }

    private val pageCallbacks =
        CalendarPageCallbacks(
            onBack = { done += "back" },
            onRename = { done += "rename:$it" },
            onColor = { done += "color:$it" },
            onDefaultReminder = { done += "reminder:$it" },
            onNotifies = { done += "notifies:$it" },
            onEnabled = { done += "enabled:$it" },
        )

    @Test
    fun aCalendarsPageReadsApartItsTwoReminderRowsAndGivesTheServersColourBack() {
        val work =
            calendars.single { it.id == EventFixtures.WORK }.copy(
                colorOverride = "#22c55e",
                notifyReminders = true,
            )
        val page = CalendarPageModel.of(work, "alex@example.com", links, 15, calendars)
        show { CalendarPageScreen(page, saving = false, pageCallbacks) }
        everyLook("c8-2")
        compose.onNodeWithTag(CalendarsTags.SERVER_COLOR).performClick()
        compose.onNodeWithTag(CalendarsTags.NOTIFIES).performScrollTo().performClick()
        assertEquals(listOf("color:null", "notifies:false"), done)
    }

    /** The page's end: Show in Calendars, which takes a calendar out of the list on every device. */
    @Test
    fun aCalendarsPageEndsWithShowInCalendars() {
        val work = calendars.single { it.id == EventFixtures.WORK }
        val page = CalendarPageModel.of(work, "alex@example.com", links, 15, calendars)
        show { CalendarPageScreen(page, false, pageCallbacks) }
        compose.onNodeWithTag(CalendarsTags.ENABLED).performScrollTo()
        compose.waitForIdle()
        picture("c8-2-bottom")
    }

    /**
     * A name typed is saved when the page is left, by its arrow as by Back; a rename arriving from another device
     * reaches the field only while nothing is typed in it.
     */
    @Test
    fun aTypedNameIsSavedOnLeavingAndARenameFromElsewhereNeverOverwritesIt() {
        val work = calendars.single { it.id == EventFixtures.WORK }
        var page by mutableStateOf(CalendarPageModel.of(work, "alex@example.com", links, 15, calendars))
        show { CalendarPageScreen(page, false, pageCallbacks) }
        page = page.copy(name = "Work (renamed on the web)")
        compose.waitForIdle()
        compose.onNodeWithTag(CalendarsTags.NAME).assertTextEquals("Work (renamed on the web)")
        compose.onNodeWithTag(CalendarsTags.NAME).performTextReplacement("Work (Kaltwasser)")
        page = page.copy(name = "Work (again on the web)")
        compose.waitForIdle()
        compose.onNodeWithTag(CalendarsTags.NAME).assertTextEquals("Work (Kaltwasser)")
        done.clear()
        compose.onNodeWithContentDescription("Back").performClick()
        // The field losing focus may save first as well; either way the name is saved before the page goes.
        assertEquals("back", done.last())
        assertEquals("rename:Work (Kaltwasser)", done.first())
    }

    /** Closing New calendar with a name typed asks first; Discard closes it. */
    @Test
    fun closingANewCalendarWithANameAsksFirst() {
        show {
            NewCalendarScreen(
                servers = listOf("d1" to "Nextcloud"),
                saving = false,
                failure = null,
                onAdd = { name, server, _ -> done += "add:$name:$server" },
                onClose = { done += "close" },
            )
        }
        compose.onNodeWithTag(CalendarsTags.NEW_NAME).performTextInput("Climbing trips")
        compose.onNodeWithTag(CalendarsTags.NEW_CLOSE).performClick()
        assertEquals(emptyList<String>(), done)
        compose.onNodeWithTag(CalendarsTags.NEW_DISCARD).performClick()
        assertEquals(listOf("close"), done)
    }

    @Test
    @Config(qualifiers = "w740dp-h360dp-xxhdpi")
    fun aCalendarsPageOnAShortWindow() {
        val work = calendars.single { it.id == EventFixtures.WORK }
        show {
            CalendarPageScreen(
                CalendarPageModel.of(work, "alex@example.com", links, 15, calendars),
                false,
                pageCallbacks,
            )
        }
        compose.waitForIdle()
        picture("c8-2-short")
    }
}
