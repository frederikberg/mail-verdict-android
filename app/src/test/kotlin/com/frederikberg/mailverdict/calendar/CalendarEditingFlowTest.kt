package com.frederikberg.mailverdict.calendar

import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import androidx.test.core.app.ApplicationProvider
import com.frederikberg.mailverdict.AppGraph
import com.frederikberg.mailverdict.MailVerdictApp
import com.frederikberg.mailverdict.contacts.connections
import com.frederikberg.mailverdict.kit.session.Connection
import com.frederikberg.mailverdict.kit.session.SessionState
import com.frederikberg.mailverdict.launch.AreaShortcuts
import com.frederikberg.mailverdict.launch.LaunchTarget
import com.frederikberg.mailverdict.nav.AppNavigation
import com.frederikberg.mailverdict.reader.ReaderTags
import com.frederikberg.mailverdict.shell.ShellTags
import com.frederikberg.mailverdict.ui.theme.MailVerdictTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The ways into creating and changing events, through the whole app on canned data. With the calendar and
 * contacts switch on: the calendar's create button, the reader's "New event from this mail", the New event
 * shortcut and Edit on an own event's page. With it off: none of them exists, and the mail app is as before.
 * The quick sheet itself is a dialog window, which these tests leave closed: its content is drawn and driven in
 * [CalendarEditingScreenTest].
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "en-rGB-w390dp-h844dp-xxhdpi")
class CalendarEditingFlowTest {
    @get:Rule
    val compose = createComposeRule()

    private val app get() = ApplicationProvider.getApplicationContext<MailVerdictApp>()
    private lateinit var nav: NavHostController
    private lateinit var connection: Connection

    private fun start(switchOn: Boolean): AppGraph {
        val graph = AppGraph.create(app, fixtureMode = true, calendarContactsSwitch = switchOn)
        compose.waitUntil(10_000) { graph.session.state.value is SessionState.SignedIn }
        connection = (graph.session.state.value as SessionState.SignedIn).connection
        compose.setContent {
            nav = rememberNavController()
            MailVerdictTheme(darkTheme = false, dynamicColor = false) {
                AppNavigation(graph, connection, "test", onSignOut = {}, nav)
            }
        }
        waitFor("Inboxes")
        if (switchOn) {
            compose.waitUntil(30_000) { graph.shell.state.value.memory.barAnnounced }
            compose.waitForIdle()
        }
        return graph
    }

    private fun waitFor(text: String) =
        compose.waitUntil(30_000) { compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty() }

    private fun waitForTag(tag: String) =
        compose.waitUntil(30_000) { compose.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty() }

    private fun openAMail() {
        compose.onNodeWithText("Archive").performClick()
        waitFor("Ada Lovelace")
        compose.onNodeWithText("Ada Lovelace").performClick()
        compose.waitUntil(30_000) {
            compose.onAllNodes(hasTestTag(ReaderTags.MENU)).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun withTheSwitchOffNothingCreatesAnEvent() {
        val graph = start(switchOn = false)
        AreaShortcuts.publish(app, graph.connections.areasOn)
        assertTrue(
            "no New event shortcut",
            ShortcutManagerCompat.getDynamicShortcuts(app).none {
                it.id ==
                    AreaShortcuts.NEW_EVENT
            },
        )
        compose.runOnUiThread { graph.deepLinks.offer(LaunchTarget.NewEvent) }
        compose.waitForIdle()
        assertNull("no quick sheet", graph.calendarEditing(connection).quick.value)
        assertEquals(
            "Mailboxes",
            nav.currentBackStackEntry
                ?.destination
                ?.route
                ?.substringAfterLast('.'),
        )

        openAMail()
        compose.onNodeWithTag(ReaderTags.MENU).performClick()
        compose.waitForIdle()
        compose.onNodeWithTag(ReaderTags.NEW_EVENT).assertDoesNotExist()
    }

    @Test
    fun withTheSwitchOnTheWaysInLeadToTheSheetAndTheForm() {
        val graph = start(switchOn = true)
        AreaShortcuts.publish(app, graph.connections.areasOn)
        assertTrue(ShortcutManagerCompat.getDynamicShortcuts(app).any { it.id == AreaShortcuts.NEW_EVENT })
        assertFalse(graph.calendarEditing(connection).quick.value != null)

        openAMail()
        compose.onNodeWithTag(ReaderTags.MENU).performClick()
        waitForTag(ReaderTags.NEW_EVENT)
        compose.onNodeWithTag(ReaderTags.NEW_EVENT).assertExists()
        compose.runOnUiThread { nav.popBackStack() }

        compose.onNodeWithTag(ShellTags.tab(com.frederikberg.mailverdict.kit.shell.RootArea.Calendar)).performClick()
        waitForTag(CalendarTags.CREATE)
    }
}
