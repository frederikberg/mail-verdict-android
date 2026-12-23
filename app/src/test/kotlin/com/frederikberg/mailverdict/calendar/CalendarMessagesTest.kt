package com.frederikberg.mailverdict.calendar

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.navigation.compose.rememberNavController
import androidx.test.core.app.ApplicationProvider
import com.frederikberg.mailverdict.AppGraph
import com.frederikberg.mailverdict.MailVerdictApp
import com.frederikberg.mailverdict.kit.calendar.QuickEventStore
import com.frederikberg.mailverdict.kit.session.Connection
import com.frederikberg.mailverdict.kit.session.SessionState
import com.frederikberg.mailverdict.kit.shell.RootArea
import com.frederikberg.mailverdict.nav.AppNavigation
import com.frederikberg.mailverdict.shell.ShellTags
import com.frederikberg.mailverdict.ui.theme.MailVerdictTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Duration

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
            graph
                .calendarMoves(
                    connection,
                ).drop(dentist, start.plus(Duration.ofHours(1)), start.plus(Duration.ofMinutes(105)))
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
}
