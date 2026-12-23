package com.frederikberg.mailverdict.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.frederikberg.mailverdict.contract.EventCreateRequest
import com.frederikberg.mailverdict.contract.EventInstanceOut
import com.frederikberg.mailverdict.contract.EventReminder
import com.frederikberg.mailverdict.contract.OwnReplyOut
import com.frederikberg.mailverdict.contract.Partstat
import com.frederikberg.mailverdict.kit.calendar.AnswerStatus
import com.frederikberg.mailverdict.kit.calendar.ApiCalendarBackend
import com.frederikberg.mailverdict.kit.calendar.CalendarBackend
import com.frederikberg.mailverdict.kit.calendar.CalendarClock
import com.frederikberg.mailverdict.kit.calendar.CalendarStore
import com.frederikberg.mailverdict.kit.calendar.EventKey
import com.frederikberg.mailverdict.kit.calendar.EventPage
import com.frederikberg.mailverdict.kit.calendar.EventPageStore
import com.frederikberg.mailverdict.kit.calendar.EventPageSubject
import com.frederikberg.mailverdict.kit.calendar.EventReplyConfirmation
import com.frederikberg.mailverdict.kit.calendar.ReminderObstacle
import com.frederikberg.mailverdict.kit.calendar.Reply
import com.frederikberg.mailverdict.kit.fixtures.EventFixtures
import com.frederikberg.mailverdict.kit.net.ApiError
import com.frederikberg.mailverdict.ui.clickOnText
import com.frederikberg.mailverdict.ui.theme.MailVerdictTheme
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.ZoneId

private const val ALEX = "alex@example.com"

/**
 * The event's page for the same events, per screen id, as the iPhone app's pictures (`c6-*`, `c7-*`), read through
 * the real calendar store and page store from the fixtures, recorded for a person to compare with the
 * design's screens; and what each page offers in words. `-dark`, `-larger` (1.5x text) and `-large` (2x)
 * say how a picture differs.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "en-rGB-w390dp-h844dp-xxhdpi")
class EventPageScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val events = mutableListOf<String>()
    private val clock = CalendarClock(CalendarTestData.zone, clock24 = true)

    private val callbacks =
        EventPageCallbacks(
            onBack = { events += "back" },
            onAction = { events += "action:${it.title}" },
            onOpenPlace = { events += "place:${it.mapsUri}" },
            onCopyPlace = { events += "copy:${it.title}" },
            onOpenPerson = { events += "person:${it.email}" },
            onOpenNotesLink = { events += "link:$it" },
            onStatusAction = { events += "status:$it" },
            onMenu = { events += "menu:$it" },
            onTurnOnNotifications = { events += "turn-on:$it" },
            onRetry = { events += "retry" },
            onAnswer = { reply -> events += "answer:${reply.name}" },
            onSendAgain = { events += "send-again" },
            onSendOne = { events += "send-one" },
            onChangeReminders = { events += "change-reminders" },
            onEdit = { events += "edit" },
        )

    /** The fixture server with the page's events, and what a real one can do wrong on a single read. */
    private class Backend(
        private val real: CalendarBackend =
            ApiCalendarBackend(CalendarTestData.api(CalendarTestData.routes(pageEvents = true))),
        var eventFailure: ApiError? = null,
        var holdEvent: Boolean = false,
    ) : CalendarBackend by real {
        override suspend fun event(
            key: EventKey,
            zone: ZoneId,
        ): EventInstanceOut {
            if (holdEvent) awaitCancellation()
            eventFailure?.let { throw it }
            return real.event(key, zone)
        }

        override suspend fun create(request: EventCreateRequest): EventInstanceOut = throw ApiError.Detail(
            "This calendar is read-only",
            400,
        )
    }

    private fun store(backend: Backend): CalendarStore = CalendarTestData.opened(CalendarTestData.store(backend))

    private fun key(
        store: CalendarStore,
        objectId: String,
    ): EventKey =
        store.state.value.events.values
            .flatten()
            .first { it.objectId == objectId }
            .let { EventKey.of(it) }

    /** The page for [key] once its own read has ended (or, with [settle] false, as it opens). */
    private fun view(
        store: CalendarStore,
        backend: Backend,
        key: EventKey,
        obstacle: ReminderObstacle? = null,
        settle: Boolean = true,
    ): EventPageView =
        runBlocking {
            val page =
                EventPageStore(
                    key,
                    store,
                    backend,
                    CoroutineScope(SupervisorJob() + Dispatchers.IO),
                    { CalendarTestData.zone },
                )
            if (settle) withTimeout(10_000) { page.refresh() }
            when (val phase = page.phase.first()) {
                EventPageStore.Phase.Loading -> EventPageView.Loading
                EventPageStore.Phase.Deleted -> EventPageView.Deleted
                is EventPageStore.Phase.Unavailable -> EventPageView.Unavailable(phase.failure)
                is EventPageStore.Phase.Shown ->
                    EventPageView.Shown(
                        EventPage.build(phase.input(CalendarTestData.now, clock, obstacle)),
                    )
            }
        }

    private fun scene(
        objectId: String,
        obstacle: ReminderObstacle? = null,
    ): EventPageView {
        val backend = Backend()
        val store = store(backend)
        return view(store, backend, key(store, objectId), obstacle)
    }

    private fun show(
        view: EventPageView,
        dark: Boolean = false,
        fontScale: Float? = null,
        answer: EventAnswerState = EventAnswerState(),
        sheet: (@Composable () -> Unit)? = null,
    ) {
        compose.setContent {
            MailVerdictTheme(darkTheme = dark, dynamicColor = false) {
                val density = LocalDensity.current
                CompositionLocalProvider(
                    LocalDensity provides Density(density.density, fontScale ?: density.fontScale),
                ) {
                    Box(Modifier.fillMaxSize()) {
                        EventPageScreen(view, callbacks, answer)
                        // A sheet as the app shows it over the page: the page dimmed, the sheet from just under the top, its handle and corners.
                        if (sheet != null) {
                            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.32f)))
                            Surface(
                                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier.fillMaxSize().padding(top = 48.dp),
                            ) {
                                Column {
                                    Box(
                                        Modifier.fillMaxWidth().padding(vertical = 16.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Box(
                                            Modifier
                                                .size(32.dp, 4.dp)
                                                .background(
                                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                                                    RoundedCornerShape(2.dp),
                                                ),
                                        )
                                    }
                                    sheet()
                                }
                            }
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    /** The node showing exactly [text] inside the reply confirmation, not on the page under it. */
    private fun inSheet(text: String) =
        compose.onNode(
            hasText(text) and hasAnyAncestor(hasTestTag(EventAnswerTags.SHEET)),
        )

    /** The page for [objectId] with its event changed by [change], as the server would answer after an answer. */
    private fun answered(
        objectId: String,
        change: (EventInstanceOut) -> EventInstanceOut,
    ): Pair<EventPageView, EventInstanceOut> {
        val backend = Backend()
        val store = store(backend)
        val key = key(store, objectId)
        val phase =
            runBlocking {
                EventPageStore(
                    key,
                    store,
                    backend,
                    CoroutineScope(SupervisorJob() + Dispatchers.IO),
                    { CalendarTestData.zone },
                ).phase
                    .first() as EventPageStore.Phase.Shown
            }
        val event = change((phase.subject as EventPageSubject.Event).event)
        val page =
            EventPage.build(
                phase.copy(subject = EventPageSubject.Event(event)).input(CalendarTestData.now, clock),
            )
        return EventPageView.Shown(page) to event
    }

    private fun status(
        event: EventInstanceOut,
        silent: Boolean = false,
        offline: Boolean = false,
    ) = AnswerStatus.make(
        event,
        sending = false,
        silent = silent,
        offline = offline,
        ownAddress = ALEX,
        now = CalendarTestData.now,
        clock = clock,
    )

    private fun confirmation(
        event: EventInstanceOut,
        reply: Reply = Reply.Accepted,
        purpose: EventReplyConfirmation.Purpose = EventReplyConfirmation.Purpose.Answer,
        wholeSeries: Boolean = true,
    ): EventReplyConfirmation {
        val calendars =
            CalendarTestData
                .opened(store(Backend()))
                .state.value.calendars
                .orEmpty()
        return EventReplyConfirmation.make(
            event,
            calendars.firstOrNull { it.id == event.calendarId },
            calendars,
            ALEX,
            reply,
            mailUnread = true,
            now = CalendarTestData.now,
            clock = clock,
            purpose = purpose,
            wholeSeries = wholeSeries,
        )
    }

    private val sheetCallbacks =
        ReplySheetCallbacks(
            onWholeSeries = { events += "whole-series:$it" },
            onNote = { events += "note:$it" },
            onSend = { reminder, sendReply, markRead -> events += "send:$reminder:$sendReply:$markRead" },
            onCancel = { events += "cancel" },
        )

    /** The reply confirmation for [objectId] over its page. */
    private fun confirm(
        objectId: String,
        reply: Reply = Reply.Accepted,
        note: String = "",
        failure: String? = null,
        offline: Boolean = false,
        dark: Boolean = false,
        fontScale: Float? = null,
    ) {
        val view = scene(objectId)
        val event = (answered(objectId) { it }.second)
        val state =
            ReplySheetState(
                confirmation(event, reply, wholeSeries = (view as EventPageView.Shown).page.answersWholeSeriesFirst),
                view.page.answersWholeSeriesFirst,
                false,
                offline,
                failure,
            )
        show(view, dark, fontScale) {
            val colors = rememberCalendarColors()
            ReplyConfirmationContent(state, note, colors, sheetCallbacks)
        }
    }

    private fun capture(name: String) = compose.onRoot().captureRoboImage("build/outputs/roborazzi/calendar-$name.png")

    // C6.1: an own meeting

    @Test
    fun anOwnMeetingHandsOnToTheMeetingThePlaceAndTheGuests() {
        show(scene(EventFixtures.DESIGN_REVIEW))

        compose.onNodeWithText("Organized by").assertIsDisplayed()
        compose.onNodeWithText("3 guests · 1 accepted, 1 tentative, 1 no answer").assertIsDisplayed()
        compose.onNodeWithTag(EventPageTags.action("Join Zoom meeting")).performClick()
        compose.onNodeWithTag(EventPageTags.action("Mail guests")).performClick()
        compose.onNodeWithTag(EventPageTags.ANSWER_BAR).assertDoesNotExist()
        assertEquals(listOf("action:Join Zoom meeting", "action:Mail guests"), events)
        capture("c6-1")
        compose.onNodeWithTag(EventPageTags.person("ada@example.org")).performScrollTo().performClick()
        assertEquals("person:ada@example.org", events.last())
    }

    @Test
    fun anOwnMeetingInTheDark() {
        show(scene(EventFixtures.DESIGN_REVIEW), dark = true)
        capture("c6-1-dark")
    }

    @Test
    fun anOwnMeetingAtALargeTextSize() {
        show(scene(EventFixtures.DESIGN_REVIEW), fontScale = 1.5f)
        capture("c6-1-larger")
    }

    @Test
    fun anOwnMeetingAtTheLargestTextSize() {
        show(scene(EventFixtures.DESIGN_REVIEW), fontScale = 2f)
        capture("c6-1-large")
    }

    // C6.2: an invitation to answer

    /**
     * Quarterly planning, one occurrence of a series every three months, overlapping the Dentist: the bar is live,
     * a tap answers; which events the answer is for is asked only in the confirmation.
     */
    @Test
    fun anInvitationSaysWhatItOverlapsAndWhomAnAnswerTells() {
        show(scene(EventFixtures.PLANNING))
        compose.onNodeWithText("Answer Mira Klein as alex@example.com").assertIsDisplayed()
        compose.onNodeWithText("Whole series").assertDoesNotExist()
        compose.onNodeWithText(unbreakableTimes("Overlaps Dentist, 15:00 – 15:45 in Personal.")).assertIsDisplayed()
        compose.onNodeWithText("You choose one when you answer").assertIsDisplayed()
        compose.onNodeWithTag(EventPageTags.CHANGE_REMINDERS).assertDoesNotExist()
        compose.onNodeWithTag(EventPageTags.action("Directions")).assertDoesNotExist()
        compose.onNodeWithTag(EventPageTags.answer(Partstat.Tentative)).performClick()
        assertEquals("answer:Tentative", events.last())
        capture("c6-2")
    }

    /** On a phone of the commonest width the three answers stand side by side while each one's words fit a third of the bar. */
    @Test
    @Config(qualifiers = "+w360dp-h780dp")
    fun anInvitationOnANarrowPhone() {
        show(scene(EventFixtures.PLANNING))
        compose.onNodeWithTag(EventPageTags.answer(Partstat.Tentative)).assertIsDisplayed()
        capture("c6-2-360")
    }

    /**
     * One step up the text sizes on the same phone: the three answers no longer fit beside their icons, and stand
     * side by side without them rather than hide behind one more tap.
     */
    @Test
    @Config(qualifiers = "+w360dp-h780dp")
    fun anInvitationOnANarrowPhoneAtALargerTextSize() {
        show(scene(EventFixtures.PLANNING), fontScale = 1.3f)
        compose.onNodeWithTag(EventPageTags.answer(Partstat.Tentative)).assertIsDisplayed()
        compose.onNodeWithTag(EventPageTags.ANSWER_MENU).assertDoesNotExist()
        capture("c6-2-360-1.3")
    }

    @Test
    fun anInvitationInTheDark() {
        show(scene(EventFixtures.PLANNING), dark = true)
        capture("c6-2-dark")
    }

    @Test
    fun anInvitationAtALargeTextSize() {
        show(scene(EventFixtures.PLANNING), fontScale = 1.5f)
        capture("c6-2-larger")
    }

    /** Above 1.3x the three answers are one button in the colour of the answer it shows. */
    @Test
    fun anInvitationAtTheLargestTextSize() {
        show(scene(EventFixtures.PLANNING), fontScale = 2f)
        compose.onNodeWithTag(EventPageTags.ANSWER_MENU).assertIsDisplayed()
        capture("c6-2-large")
    }

    // C6.3: the menu of an own event

    @Test
    fun anOwnEventsMenuOffersWhatWorksAndEditIsInTheBar() {
        show(scene(EventFixtures.TRAIN))
        compose.onNodeWithTag(EventPageTags.EDIT).performClick()
        assertEquals("edit", events.last())
        compose.onNodeWithTag(EventPageTags.MENU).performClick()
        compose.waitForIdle()
        compose.onNodeWithTag(EventPageTags.menu(EventPage.MenuEntry.Kind.Delete)).assertIsEnabled()
        compose.onNodeWithTag(EventPageTags.menu(EventPage.MenuEntry.Kind.Duplicate)).assertIsEnabled()
        captureScreenRoboImage("build/outputs/roborazzi/calendar-c6-3.png")
        compose.onNodeWithTag(EventPageTags.menu(EventPage.MenuEntry.Kind.Delete)).performClick()
        assertEquals("menu:Delete", events.last())
    }

    // C6.4: cancelled, another zone, read-only

    @Test
    fun aCancelledEventOfAReadOnlyCalendarInAnotherZone() {
        show(scene(EventFixtures.WRAP_UP))
        compose
            .onNodeWithText(
                "Cancelled by Ada Lovelace. It stays in this read-only calendar, crossed out.",
            ).assertIsDisplayed()
        compose.onNodeWithText("15:00 – 15:30 in Lisbon").assertIsDisplayed()
        // The card says read-only; the chip has the lock.
        compose.onNodeWithTag(EventPageTags.status(EventPage.StatusLine.Kind.ReadOnly)).assertDoesNotExist()
        compose.onNodeWithText("Accepted").assertDoesNotExist()
        capture("c6-4")
    }

    @Test
    fun aCancelledEventInTheDark() {
        show(scene(EventFixtures.WRAP_UP), dark = true)
        capture("c6-4-dark")
    }

    // C6.5: several status lines

    /**
     * The dinner from the copy saved a quarter of an hour ago, the server out of reach: the reply not sent and the
     * last change not kept are one card about one answer, under the event's name; that declined events are hidden is
     * a grey line of its own.
     */
    @Test
    fun severalStatusLinesKeepTheCataloguesOrder() {
        val backend = Backend()
        val store = store(backend)
        val key = key(store, EventFixtures.FAMILY_DINNER)
        backend.eventFailure = ApiError.Transport("offline")
        val view = view(store, backend, key)
        show(view)

        val kinds = ((view as EventPageView.Shown).page.statusLines).map { it.kind }
        assertEquals(
            listOf(
                EventPage.StatusLine.Kind.Offline,
                EventPage.StatusLine.Kind.AnswerNotSent,
                EventPage.StatusLine.Kind.Declined,
            ),
            kinds,
        )
        compose.onNodeWithText("Offline · saved 13:47").assertIsDisplayed()
        compose.onNodeWithText("You declined, but Ben Fischer has not been told.", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Show declined events", substring = true).clickOnText("Show declined events")
        compose.waitForIdle()
        assertEquals("status:ShowDeclined", events.last())
        capture("c6-5")
    }

    @Test
    fun severalStatusLinesInTheDark() {
        val backend = Backend()
        val store = store(backend)
        val key = key(store, EventFixtures.FAMILY_DINNER)
        backend.eventFailure = ApiError.Transport("offline")
        show(view(store, backend, key), dark = true)
        capture("c6-5-dark")
    }

    // C6.6: reminders this phone will not show

    @Test
    fun remindersThisPhoneWillNotShowSayWhyAndHowToTurnThemOn() {
        show(scene(EventFixtures.TRAIN, ReminderObstacle.NotificationsOff))
        compose.onNodeWithText("1 h before").assertIsDisplayed()
        compose.onNodeWithText("1 day before").assertIsDisplayed()
        compose.onNodeWithTag(EventPageTags.action("Original mail")).assertIsDisplayed()
        compose.onNodeWithTag(EventPageTags.action("Open in ns.nl")).assertIsDisplayed()
        compose.onNodeWithTag(EventPageTags.CHANGE_REMINDERS).assertIsDisplayed()
        compose.onNodeWithTag(EventPageTags.OBSTACLE).performScrollTo()
        compose.onNodeWithText("Turn on", substring = true).clickOnText("Turn on")
        compose.waitForIdle()
        assertEquals("turn-on:SystemSettings", events.last())
        capture("c6-6")
    }

    /** A choice made on this phone reads grey, and its Turn on is this phone's switch, not the system's settings. */
    @Test
    fun remindersOffOnThisPhoneSayItAndTurnOnIsThisPhonesSwitch() {
        show(scene(EventFixtures.TRAIN, ReminderObstacle.OffOnThisPhone))
        compose.onNodeWithTag(EventPageTags.OBSTACLE).performScrollTo()
        compose.onNodeWithText("Reminders are off on this phone.", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Turn on", substring = true).clickOnText("Turn on")
        compose.waitForIdle()
        assertEquals("turn-on:ThisPhone", events.last())
        capture("c6-6-phone-off")
    }

    @Test
    fun remindersThisPhoneWillNotShowInTheDark() {
        show(scene(EventFixtures.TRAIN, ReminderObstacle.NotificationsOff), dark = true)
        capture("c6-6-dark")
    }

    @Test
    fun remindersThisPhoneWillNotShowAtTheLargestTextSize() {
        show(scene(EventFixtures.TRAIN, ReminderObstacle.NotificationsOff), fontScale = 2f)
        capture("c6-6-large")
    }

    @Test
    fun remindersThisPhoneWillNotShowAtALargeTextSize() {
        show(scene(EventFixtures.TRAIN, ReminderObstacle.NotificationsOff), fontScale = 1.5f)
        capture("c6-6-larger")
    }

    // The states

    /** "Collect the parcel" made offline in the read-only shared calendar, which the server refused. */
    @Test
    fun aRefusedEventMadeOnThePhoneOffersDiscard() {
        val backend = Backend()
        val store = store(backend)
        val entry =
            runBlocking {
                store
                    .enqueue(
                        EventCreateRequest(
                            EventFixtures.SHARED,
                            "Collect the parcel",
                            "2026-12-23T21:30:00",
                            "2026-12-23T21:45:00",
                            uid = "u-parcel",
                            tz = CalendarTestData.zone.id,
                        ),
                    ).also { store.drain() }
            }
        show(view(store, backend, entry.key))
        compose.onNodeWithText("Could not be saved. This calendar is read-only.", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Discard", substring = true).clickOnText("Discard")
        compose.waitForIdle()
        assertEquals("status:DiscardQueued(uid=u-parcel)", events.last())
        capture("c6-queued")
    }

    @Test
    fun openingWithNothingOnThePhoneWaitsForTheServer() {
        val backend = Backend(holdEvent = true)
        val store = store(backend)
        show(view(store, backend, EventKey("unknown", null), settle = false))
        compose.onNodeWithTag(EventPageTags.LOADING).assertIsDisplayed()
        capture("c6-loading")
    }

    /** The dentist, deleted on another device after the List read it. */
    @Test
    fun anEventDeletedWhileOpenSaysSoAndLeavesTheList() {
        val backend = Backend(eventFailure = ApiError.Http(404, "Not Found"))
        val store = store(backend)
        val key = key(store, EventFixtures.DENTIST)
        show(view(store, backend, key))
        compose.onNodeWithText("This event is no longer in your calendars").assertIsDisplayed()
        assertTrue("left the List too", store.state.value.event(key) == null)
        compose.onNodeWithTag(EventPageTags.STAND_IN_BUTTON).performClick()
        assertEquals("back", events.last())
        capture("c6-deleted")
    }

    @Test
    fun noConnectionAndNoCopySaysSoAndOffersTryAgain() {
        val backend = Backend(eventFailure = ApiError.Transport("offline"))
        show(view(CalendarTestData.store(backend), backend, EventKey(EventFixtures.DENTIST, null)))
        compose.onNodeWithText("This event is not on this phone").assertIsDisplayed()
        compose.onNodeWithTag(EventPageTags.STAND_IN_BUTTON).performClick()
        assertEquals("retry", events.last())
        capture("c6-no-copy")
    }

    @Test
    fun theServerFailingWithNoCopySaysWhatItAnswered() {
        val backend = Backend(eventFailure = ApiError.Detail("The calendar service failed to answer.", 500))
        show(view(CalendarTestData.store(backend), backend, EventKey(EventFixtures.DENTIST, null)))
        compose.onNodeWithText("The calendar service failed to answer.").assertIsDisplayed()
        capture("c6-failed")
    }

    // C7.1: the reply confirmation

    /** Accept on Quarterly planning: which event, the overlap, whom it tells and from which address, the series switch, the reminder, the note; Send reply in sight. */
    @Test
    fun theReplyConfirmationNamesTheEventAndWhomItTells() {
        confirm(EventFixtures.PLANNING)
        inSheet("Accept this invitation?").assertIsDisplayed()
        inSheet("Quarterly planning Q1").assertIsDisplayed()
        inSheet(unbreakableTimes("Overlaps Dentist, 15:00 – 15:45 in Personal.")).assertIsDisplayed()
        inSheet("Mira Klein").assertIsDisplayed()
        inSheet("alex@example.com").assertIsDisplayed()
        inSheet("15 min before").assertIsDisplayed()
        compose.onNodeWithTag(EventAnswerTags.SEND).assertIsDisplayed()
        compose.onNodeWithTag(EventAnswerTags.SILENT).assertIsDisplayed()
        capture("c7-1")
        compose.onNodeWithTag(EventAnswerTags.SEND).performClick()
        assertEquals("send:Offset(minutes=-15):true:true", events.last())
    }

    /**
     * A phone on its side: too little height to pin the buttons under the form, so they end the one scrolling
     * column and the note can be reached and read; scrolled there, Send reply is in sight.
     */
    @Test
    @Config(qualifiers = "+w844dp-h390dp")
    fun theReplyConfirmationOnAPhoneOnItsSideScrollsItsButtonsWithTheForm() {
        confirm(EventFixtures.PLANNING, note = "Running ten minutes late.")
        capture("c7-1-landscape")
        compose.onNodeWithTag(EventAnswerTags.NOTE).performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag(EventAnswerTags.SEND).performScrollTo().assertIsDisplayed()
        capture("c7-1-landscape-scrolled")
    }

    @Test
    @Config(qualifiers = "+w360dp-h780dp")
    fun theReplyConfirmationOnANarrowPhone() {
        confirm(EventFixtures.PLANNING)
        compose.onNodeWithTag(EventAnswerTags.SEND).assertIsDisplayed()
        capture("c7-1-360")
    }

    @Test
    @Config(qualifiers = "+w360dp-h780dp")
    fun theReplyConfirmationOnANarrowPhoneAtALargerTextSize() {
        confirm(EventFixtures.PLANNING, fontScale = 1.3f)
        capture("c7-1-360-1.3")
    }

    @Test
    fun theReplyConfirmationInTheDark() {
        confirm(EventFixtures.PLANNING, dark = true)
        capture("c7-1-dark")
    }

    @Test
    fun theReplyConfirmationAtALargeTextSize() {
        confirm(EventFixtures.PLANNING, fontScale = 1.5f)
        compose.onNodeWithTag(EventAnswerTags.SEND).assertIsDisplayed()
        capture("c7-1-larger")
    }

    @Test
    fun theReplyConfirmationAtTheLargestTextSize() {
        confirm(EventFixtures.PLANNING, fontScale = 2f)
        compose.onNodeWithTag(EventAnswerTags.SEND).assertIsDisplayed()
        capture("c7-1-large")
    }

    /** The offsite is all-day: the reminder starts at None, never the evening before; its venue has Directions. */
    @Test
    fun anAllDayInvitationStartsWithoutAReminder() {
        confirm(EventFixtures.TEAM_OFFSITE)
        inSheet("None").assertIsDisplayed()
        capture("c7-1-all-day")
    }

    @Test
    fun declineAsksNothingAboutAReminder() {
        confirm(EventFixtures.PLANNING, Reply.Declined)
        inSheet("Decline this invitation?").assertIsDisplayed()
        compose.onNodeWithTag(EventAnswerTags.REMINDER).assertDoesNotExist()
        capture("c7-1-decline")
    }

    /** A refused send: the note as typed, the reason over Send reply, both buttons still in sight. */
    @Test
    fun aRefusedReplyKeepsTheNoteAndSaysWhy() {
        confirm(
            EventFixtures.PLANNING,
            note = "Running ten minutes late, start without me.",
            failure = "Not sent. This calendar is read-only. Your answer and note are still here.",
        )
        inSheet("Running ten minutes late, start without me.").assertIsDisplayed()
        compose.onNodeWithTag(EventAnswerTags.BLOCKING).assertIsDisplayed()
        compose.onNodeWithText(EventReplyConfirmation.SILENT_NOTE_LINE).assertIsDisplayed()
        capture("c7-1-failed")
    }

    @Test
    fun offlineTheReplyWaitsAndSaysSo() {
        confirm(EventFixtures.PLANNING, offline = true)
        compose.onNodeWithText(EventReplyConfirmation.NEEDS_CONNECTION).assertIsDisplayed()
        compose.onNodeWithTag(EventAnswerTags.SEND).assertIsNotEnabled()
        capture("c7-1-offline")
    }

    /** Send again on Budget review, its reply dead: which answer goes out to whom, for which events, and nothing asked again. */
    @Test
    fun sendAgainSaysWhichAnswerGoesOut() {
        val (view, event) =
            answered(EventFixtures.BUDGET_REVIEW) {
                it.copy(
                    partstat = Partstat.Accepted,
                    ownReply =
                        OwnReplyOut(
                            Partstat.Accepted,
                            "o1",
                            "dead",
                            "Connection refused",
                            "2026-12-23T13:01:00Z",
                        ),
                )
            }
        val sheet =
            ReplySheetState(
                confirmation(event, purpose = EventReplyConfirmation.Purpose.SendAgain),
                true,
                false,
                false,
                null,
            )
        show(view, answer = EventAnswerState(status(event))) {
            ReplyConfirmationContent(sheet, "Numbers are ready.", rememberCalendarColors(), sheetCallbacks)
        }
        compose.onNodeWithText("Send again?").assertIsDisplayed()
        compose.onNodeWithText("Accepted · to Mira Klein").assertIsDisplayed()
        compose.onNodeWithText("For the whole series").assertIsDisplayed()
        compose.onNodeWithTag(EventAnswerTags.REMINDER).assertDoesNotExist()
        compose.onNodeWithTag(EventAnswerTags.SILENT).assertDoesNotExist()
        capture("c7-resend")
    }

    // The sent states under the bar

    private fun sent(
        outbox: String?,
        name: String,
        silent: Boolean = false,
    ) {
        val (view, event) =
            answered(EventFixtures.BUDGET_REVIEW) { it ->
                it.copy(
                    partstat = Partstat.Accepted,
                    attendees =
                        it.attendees.map { a ->
                            if (a.email ==
                                ALEX
                            ) {
                                a.copy(partstat = Partstat.Accepted)
                            } else {
                                a
                            }
                        },
                    ownReply =
                        outbox?.let { o ->
                            OwnReplyOut(Partstat.Accepted, "o1", o, null, "2026-12-23T13:01:00Z")
                        },
                )
            }
        val shown = (view as EventPageView.Shown).page
        val status = status(event, silent = silent)
        show(EventPageView.Shown(shown.withReply(status)), answer = EventAnswerState(status))
        capture(name)
    }

    @Test
    fun aSentReplyNamesWhomItReached() {
        sent("sent", "c7-sent")
        compose.onNodeWithText("Reply sent to Mira Klein 14:01").assertIsDisplayed()
        compose.onNodeWithText("Change your answer to Mira Klein").assertIsDisplayed()
    }

    @Test
    fun aReplyOnItsWayIsSaidOnTheOwnRowToo() {
        sent("pending", "c7-sending")
        compose.onNodeWithText("Sending to Mira Klein…").assertIsDisplayed()
        compose.onNodeWithText("sending").assertExists()
    }

    @Test
    fun aDeadReplyOffersSendAgain() {
        sent("dead", "c7-not-sent")
        compose.onNodeWithText("Your answer was not sent to Mira Klein.").assertIsDisplayed()
        compose.onNodeWithTag(EventPageTags.ANSWER_STATUS_ACTION).performClick()
        assertEquals("send-again", events.last())
    }

    @Test
    fun aSilentAnswerReadAgainSaysNobodyWasToldAndOffersSendOne() {
        sent(null, "c7-silent")
        compose.onNodeWithText("No reply to Mira Klein was mailed from MailVerdict.").assertIsDisplayed()
        compose.onNodeWithTag(EventPageTags.ANSWER_STATUS_ACTION).performClick()
        assertEquals("send-one", events.last())
    }

    // C6.6: the reminders' Change list

    /** The list the person works on: [failure] is a refusal of their last Done. */
    private fun reminders(failure: String? = null): MutableList<List<EventReminder>> {
        val (view, event) = answered(EventFixtures.TRAIN) { it }
        val changes = mutableListOf<List<EventReminder>>()
        show(view) {
            RemindersContent(
                RemindersSheetState(event.reminders, event.allDay, event.isRecurring, busy = false, failure = failure),
                { EventPage.reminderText(it, clock, CalendarTestData.today, event.allDay) },
                { changes += it },
                { events += "reminders-done" },
                { events += "reminders-close" },
            )
        }
        return changes
    }

    @Test
    fun theRemindersChangeListOffersEveryReminderAndTheTimesThatFit() {
        val changes = reminders()
        compose
            .onNode(
                hasText("1 h before") and hasAnyAncestor(hasTestTag(EventAnswerTags.REMINDERS)),
            ).assertIsDisplayed()
        compose.onNodeWithText("Only your reminders change. Nobody is mailed.").assertIsDisplayed()
        capture("c6-6-change")
        compose.onNodeWithTag(EventAnswerTags.reminderRemove(0)).performClick()
        assertEquals(1, changes.last().size)
        compose.onNodeWithTag(EventAnswerTags.REMINDERS_DONE).performClick()
        assertEquals("reminders-done", events.last())
    }

    /** A refused Done: the server's words in the list, over Done, and the list as the person made it. */
    @Test
    fun aRefusedReminderChangeIsSaidInTheList() {
        reminders(failure = "Not saved. This calendar is read-only. Your reminders are still here.")
        compose.onNodeWithTag(EventAnswerTags.REMINDERS_FAILURE).assertIsDisplayed()
        compose.onNodeWithTag(EventAnswerTags.REMINDERS_DONE).assertIsEnabled()
        capture("c6-6-change-failed")
    }
}
