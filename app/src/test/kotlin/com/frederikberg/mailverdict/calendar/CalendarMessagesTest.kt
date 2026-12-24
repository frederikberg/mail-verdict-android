package com.frederikberg.mailverdict.calendar

import android.view.accessibility.AccessibilityManager
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation.compose.rememberNavController
import androidx.test.core.app.ApplicationProvider
import com.frederikberg.mailverdict.AppGraph
import com.frederikberg.mailverdict.MailVerdictApp
import com.frederikberg.mailverdict.kit.calendar.MemoryEventDrafts
import com.frederikberg.mailverdict.kit.calendar.QuickEventStore
import com.frederikberg.mailverdict.kit.session.Connection
import com.frederikberg.mailverdict.kit.session.SessionState
import com.frederikberg.mailverdict.kit.shell.RootArea
import com.frederikberg.mailverdict.nav.AppNavigation
import com.frederikberg.mailverdict.shell.ShellTags
import com.frederikberg.mailverdict.ui.theme.MailVerdictTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Duration
import java.time.Instant

/**
 * What a tap did is said on the calendar's screen and stays there to be read and taken back: after a move and
 * after a quick add, the sentence and its Undo are still on screen once the screen has settled, and Undo puts the
 * event back.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "en-rGB-w390dp-h844dp-xxhdpi")
class CalendarMessagesTest {
    @get:Rule
    val compose = createComposeRule()

    private val app get() = ApplicationProvider.getApplicationContext<MailVerdictApp>()

    private fun startOnTheCalendar(): Pair<AppGraph, Connection> {
        val graph = AppGraph.create(app, fixtureMode = true, calendarContactsSwitch = true)
        compose.waitUntil(10_000) { graph.session.state.value is SessionState.SignedIn }
        val connection = (graph.session.state.value as SessionState.SignedIn).connection
        compose.setContent {
            MailVerdictTheme(darkTheme = false, dynamicColor = false) {
                AppNavigation(graph, connection, "test", onSignOut = {}, rememberNavController())
            }
        }
        compose.waitUntil(30_000) { graph.shell.state.value.memory.barAnnounced }
        compose.waitForIdle()
        compose.onNodeWithTag(ShellTags.tab(RootArea.Calendar)).performClick()
        waitFor("Dentist")
        return graph to connection
    }

    private fun waitFor(text: String) =
        compose.waitUntil(30_000) { compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty() }

    @Test
    fun aMovesUndoStaysOnScreenAndTakesTheMoveBack() {
        val (graph, connection) = startOnTheCalendar()
        val calendar = graph.calendarStore(connection)
        val dentist =
            calendar.state.value.events.values
                .flatten()
                .first { it.summary == "Dentist" }
        val start =
            com.frederikberg.mailverdict.kit.format.MailFormat
                .parseInstant(dentist.dtstart)!!
        compose.runOnIdle {
            // A move without a question is made at once: the drop returns without waiting.
            kotlinx.coroutines.runBlocking {
                graph
                    .calendarMoves(connection)
                    .drop(dentist, start.plus(Duration.ofHours(1)), start.plus(Duration.ofMinutes(105)))
            }
        }
        compose.waitUntil(30_000) {
            compose.onAllNodes(hasText("Dentist moved", substring = true)).fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()
        compose.onNodeWithText("Undo").assertIsDisplayed().performClick()
        compose.waitUntil(30_000) {
            calendar.state.value.events.values
                .flatten()
                .any {
                    it.summary == "Dentist" &&
                        com.frederikberg.mailverdict.kit.format.MailFormat
                            .parseInstant(it.dtstart) == start
                }
        }
    }

    @Test
    fun aQuickAddsUndoStaysOnScreenAfterTheSheetCloses() {
        val (graph, connection) = startOnTheCalendar()
        val editing = graph.calendarEditing(connection)
        compose.runOnIdle { editing.openQuick(QuickEventStore.Context()) }
        compose.waitUntil(10_000) {
            editing.quick.value
                ?.state
                ?.value
                ?.isOpen == true
        }
        val sheet = editing.quick.value!!
        compose.runOnIdle {
            sheet.setLine("Call the plumber tomorrow 9:30")
            editing.launchWrite { sheet.add() }
        }
        compose.waitUntil(30_000) { sheet.state.value.added != null }
        compose.runOnIdle { editing.closeQuick() }
        compose.waitUntil(30_000) {
            compose.onAllNodes(hasText("Added", substring = true)).fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()
        compose.onNodeWithText("Undo").assertIsDisplayed()
        compose.onNode(hasTestTag(CalendarTags.LIST)).assertIsDisplayed()
    }

    // When a message is said: a screen out of front, a message older than its Undo, an add made away from the calendar

    /** The calendar screen in front or not, as its lifecycle says. */
    private class Front : LifecycleOwner {
        val registry = LifecycleRegistry.createUnsafe(this).apply { currentState = Lifecycle.State.RESUMED }
        override val lifecycle: Lifecycle get() = registry
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @After
    fun stop() = scope.cancel()

    private var clock: Instant = CalendarTestData.now

    /** An editing of the fixture calendar whose clock the test moves. */
    private fun editing(): CalendarEditing {
        val calendar =
            CalendarTestData.opened(
                CalendarTestData.store(),
                listOf(java.time.YearMonth.from(CalendarTestData.today)),
            )
        return CalendarEditing(calendar, MemoryEventDrafts(), scope) { clock }
    }

    private val front = Front()
    private var composed by mutableStateOf(true)
    private val host = SnackbarHostState()

    /** One calendar screen saying [editing]'s messages; [composed] false takes it out as a rotation does. */
    private fun screen(editing: CalendarEditing) {
        compose.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides front) {
                if (composed) CalendarMessages(editing, host, "Undo")
                SnackbarHost(host)
            }
        }
        compose.waitForIdle()
    }

    private fun shown(text: String) =
        compose
            .onAllNodes(
                hasText(text, substring = true),
            ).fetchSemanticsNodes()
            .isNotEmpty()

    @Test
    fun aRefusalOnShowIsSaidAgainAfterItsScreenLeftTheFrontAndAfterARotation() {
        val editing = editing()
        screen(editing)
        compose.runOnIdle { editing.sayRefusal("Not renamed: the server is read-only.") }
        compose.waitUntil(10_000) { shown("Not renamed") }

        compose.runOnIdle { front.registry.currentState = Lifecycle.State.STARTED }
        compose.waitUntil(10_000) { !shown("Not renamed") }
        compose.runOnIdle { front.registry.currentState = Lifecycle.State.RESUMED }
        compose.waitUntil(10_000) { shown("Not renamed") }

        compose.runOnIdle { composed = false }
        compose.waitUntil(10_000) { !shown("Not renamed") }
        compose.runOnIdle { composed = true }
        compose.waitUntil(10_000) { shown("Not renamed") }
        // Long after, a refusal is still said: it keeps no time limit.
        compose.runOnIdle { composed = false }
        clock = clock.plusSeconds(3_600)
        compose.runOnIdle { composed = true }
        compose.waitUntil(10_000) { shown("Not renamed") }
    }

    @Test
    fun anUndoCutShortIsSaidAgainForTheTimeLeftAndNotAfterItsWindow() {
        val editing = editing()
        screen(editing)
        compose.mainClock.autoAdvance = false
        compose.runOnIdle { editing.say(CalendarEditing.Message("Dentist moved to 16:00", clock, undo = {})) }
        compose.mainClock.advanceTimeBy(1_000)
        assertTrue(shown("Dentist moved"))

        // Four seconds later the person leaves and comes back: six seconds of the window are left.
        clock = clock.plusSeconds(4)
        compose.runOnIdle { front.registry.currentState = Lifecycle.State.STARTED }
        compose.mainClock.advanceTimeBy(1_000)
        assertFalse(shown("Dentist moved"))
        compose.runOnIdle { front.registry.currentState = Lifecycle.State.RESUMED }
        compose.mainClock.advanceTimeBy(1_000)
        assertTrue(shown("Dentist moved"))
        compose.mainClock.advanceTimeBy(6_000)
        assertFalse(shown("Dentist moved"))
        assertNull(editing.message.value)
    }

    @Test
    fun anAddMadeAwayFromTheCalendarIsNotOfferedForUndoOnACalendarScreenOpenedAfterItsWindow() {
        val editing = editing()
        // The quick sheet opened over a mail: no calendar screen is composed while the event is added and the sheet closes.
        editing.openQuick(QuickEventStore.Context())
        compose.waitUntil(10_000) {
            editing.quick.value
                ?.state
                ?.value
                ?.isOpen == true
        }
        val sheet = editing.quick.value!!
        sheet.setLine("Call the plumber tomorrow 9:30")
        editing.launchWrite { sheet.add() }
        compose.waitUntil(30_000) { sheet.state.value.added != null }
        // The sheet stays open over the mail a while after the add; its Undo counts from the add, not from the close.
        val added = clock
        clock = clock.plusSeconds(11)
        editing.closeQuick()
        compose.waitUntil(10_000) { editing.message.value != null }
        assertEquals(added, editing.message.value?.at)

        screen(editing)
        compose.waitUntil(10_000) { editing.message.value == null }
        compose.waitForIdle()
        assertFalse(shown("Added"))
    }

    @Test
    fun aRefusalOnShowIsNotReplacedByALesserSentenceWhichWaitsUntilItIsClosed() {
        val editing = editing()
        screen(editing)
        compose.runOnIdle { editing.sayRefusal("Not renamed: the server is read-only.") }
        compose.waitUntil(10_000) { shown("Not renamed") }

        compose.runOnIdle { editing.say(CalendarEditing.Message("Only the organizer can move this", clock)) }
        compose.waitForIdle()
        assertTrue(shown("Not renamed"))
        assertFalse(shown("Only the organizer"))

        compose.runOnIdle { host.currentSnackbarData?.dismiss() }
        compose.waitUntil(10_000) { shown("Only the organizer") }
    }

    /**
     * With TalkBack exploring by touch an Undo stands three times as long, as the iPhone's does under VoiceOver, and
     * the sentence is a polite live region, so it is read out as it appears.
     */
    @Test
    fun withTalkBackAnUndoStandsThriceAsLongAndIsReadOut() {
        val manager =
            ApplicationProvider
                .getApplicationContext<MailVerdictApp>()
                .getSystemService(AccessibilityManager::class.java)
        Shadows.shadowOf(manager).setTouchExplorationEnabled(true)
        val editing = editing()
        screen(editing)
        compose.mainClock.autoAdvance = false
        compose.runOnIdle { editing.say(CalendarEditing.Message("Dentist moved to 16:00", clock, undo = {})) }
        compose.mainClock.advanceTimeBy(1_000)
        assertTrue(shown("Dentist moved"))
        val region =
            compose
                .onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion))
                .fetchSemanticsNodes()
        assertEquals(LiveRegionMode.Polite, region.single().config[SemanticsProperties.LiveRegion])

        compose.mainClock.advanceTimeBy(20_000)
        assertTrue("still offered after 21 s", shown("Dentist moved"))
        compose.mainClock.advanceTimeBy(10_000)
        assertFalse(shown("Dentist moved"))
    }
}
