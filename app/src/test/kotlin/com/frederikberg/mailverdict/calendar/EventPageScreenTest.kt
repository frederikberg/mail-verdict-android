package com.frederikberg.mailverdict.calendar

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import com.frederikberg.mailverdict.contract.EventCreateRequest
import com.frederikberg.mailverdict.contract.EventInstanceOut
import com.frederikberg.mailverdict.contract.Partstat
import com.frederikberg.mailverdict.kit.calendar.ApiCalendarBackend
import com.frederikberg.mailverdict.kit.calendar.CalendarBackend
import com.frederikberg.mailverdict.kit.calendar.CalendarClock
import com.frederikberg.mailverdict.kit.calendar.CalendarStore
import com.frederikberg.mailverdict.kit.calendar.EventKey
import com.frederikberg.mailverdict.kit.calendar.EventPage
import com.frederikberg.mailverdict.kit.calendar.EventPageStore
import com.frederikberg.mailverdict.kit.calendar.ReminderObstacle
import com.frederikberg.mailverdict.kit.fixtures.EventFixtures
import com.frederikberg.mailverdict.kit.net.ApiError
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

/**
 * The event's page for the same events, per screen id, as the iPhone app's pictures (`c6-*`), read through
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
            onTurnOnNotifications = { events += "turn-on" },
            onRetry = { events += "retry" },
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
    ) {
        compose.setContent {
            MailVerdictTheme(darkTheme = dark, dynamicColor = false) {
                val density = LocalDensity.current
                CompositionLocalProvider(
                    LocalDensity provides Density(density.density, fontScale ?: density.fontScale),
                ) {
                    EventPageScreen(view, callbacks)
                }
            }
        }
        compose.waitForIdle()
    }

    private fun capture(name: String) = compose.onRoot().captureRoboImage("build/outputs/roborazzi/calendar-$name.png")

    // C6.1: an own meeting

    @Test
    fun anOwnMeetingHandsOnToTheMeetingThePlaceAndTheGuests() {
        show(scene(EventFixtures.DESIGN_REVIEW))

        compose.onNodeWithText("Organizer · you").assertIsDisplayed()
        compose.onNodeWithText("4 guests · 2 accepted, 1 tentative, 1 no answer").assertIsDisplayed()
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

    /** The answer bar shows how the person would answer, but answering is not on the page yet: every button is disabled. */
    @Test
    fun anInvitationShowsItsAnswerBarWithNothingLiveOnIt() {
        show(scene(EventFixtures.BUDGET_REVIEW))

        compose.onNodeWithText("Answer as alex@example.com").assertIsDisplayed()
        compose.onNodeWithText("Whole series").assertIsDisplayed()
        for (answer in listOf(Partstat.Accepted, Partstat.Tentative, Partstat.Declined)) {
            compose.onNodeWithTag(EventPageTags.answer(answer)).assertIsNotEnabled()
        }
        compose.onNodeWithText("No reminder yet").assertIsDisplayed()
        compose.onNodeWithTag(EventPageTags.action("Invitation mail")).assertIsDisplayed()
        capture("c6-2")
    }

    @Test
    fun anInvitationInTheDark() {
        show(scene(EventFixtures.BUDGET_REVIEW), dark = true)
        capture("c6-2-dark")
    }

    @Test
    fun anInvitationAtALargeTextSize() {
        show(scene(EventFixtures.BUDGET_REVIEW), fontScale = 1.5f)
        capture("c6-2-larger")
    }

    @Test
    fun anInvitationAtTheLargestTextSize() {
        show(scene(EventFixtures.BUDGET_REVIEW), fontScale = 2f)
        capture("c6-2-large")
    }

    /** The planning meeting the person has not answered overlaps the dentist, as the server works out. */
    @Test
    fun anUndecidedInvitationSaysWhatItOverlaps() {
        show(scene(EventFixtures.PLANNING))
        compose.onNodeWithTag(EventPageTags.status(EventPage.StatusLine.Kind.Overlap)).assertIsDisplayed()
        compose.onNodeWithText("Overlaps Dentist,", substring = true).assertIsDisplayed()
        capture("c6-2-overlap")
    }

    // C6.3: the menu of an own event

    @Test
    fun anOwnEventsMenuOffersWhatWorksAndListsTheRestDisabled() {
        show(scene(EventFixtures.TRAIN))
        compose.onNodeWithTag(EventPageTags.MENU).performClick()
        compose.waitForIdle()
        compose.onNodeWithTag(EventPageTags.menu(EventPage.MenuEntry.Kind.Delete)).assertIsNotEnabled()
        compose.onNodeWithTag(EventPageTags.menu(EventPage.MenuEntry.Kind.Duplicate)).assertIsNotEnabled()
        captureScreenRoboImage("build/outputs/roborazzi/calendar-c6-3.png")
        compose.onNodeWithTag(EventPageTags.menu(EventPage.MenuEntry.Kind.ShowInCalendar)).performClick()
        assertEquals("menu:ShowInCalendar", events.last())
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
        compose.onNodeWithTag(EventPageTags.status(EventPage.StatusLine.Kind.ReadOnly)).assertIsDisplayed()
        capture("c6-4")
    }

    @Test
    fun aCancelledEventInTheDark() {
        show(scene(EventFixtures.WRAP_UP), dark = true)
        capture("c6-4-dark")
    }

    // C6.5: several status lines

    /** The dinner from the copy saved a quarter of an hour ago, the server out of reach: every line in the catalogue's order. */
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
                EventPage.StatusLine.Kind.ChangeNotKept,
                EventPage.StatusLine.Kind.AnswerNotSent,
                EventPage.StatusLine.Kind.Declined,
                EventPage.StatusLine.Kind.Exception,
            ),
            kinds,
        )
        compose.onNodeWithText("Offline. Showing the copy saved at 13:47.").assertIsDisplayed()
        compose.onNodeWithTag(EventPageTags.statusAction(EventPage.StatusLine.Kind.Declined)).performClick()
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
        compose.onNodeWithTag(EventPageTags.TURN_ON).performScrollTo().performClick()
        assertEquals("turn-on", events.last())
        capture("c6-6")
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
                            "2026-12-22T21:30:00",
                            "2026-12-22T21:45:00",
                            uid = "u-parcel",
                            tz = CalendarTestData.zone.id,
                        ),
                    ).also { store.drain() }
            }
        show(view(store, backend, entry.key))
        compose.onNodeWithText("Could not be saved: this calendar is read-only.", substring = true).assertIsDisplayed()
        compose.onNodeWithTag(EventPageTags.statusAction(EventPage.StatusLine.Kind.CouldNotBeSaved)).performClick()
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
        compose.onNodeWithText("This event was deleted").assertIsDisplayed()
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
}
