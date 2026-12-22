package com.frederikberg.mailverdict.calendar

import android.content.Intent
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.frederikberg.mailverdict.FixtureMode
import com.frederikberg.mailverdict.MailVerdictApp
import com.frederikberg.mailverdict.MainActivity
import com.frederikberg.mailverdict.mailboxes.MailboxesTags
import com.frederikberg.mailverdict.nav.calendarMailboxesEntry
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Who can reach the calendar and an event's page: nobody using the released app, where their destinations
 * are not mounted and Mailboxes has no way in; a fixture run, through its own row on Mailboxes, and the page
 * from a row of the List.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
class CalendarReachTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val app get() = ApplicationProvider.getApplicationContext<MailVerdictApp>()

    @Test
    fun outsideAFixtureRunTheCalendarIsNotReachable() {
        val live = app.graphFor(fixtureMode = false)
        assertFalse("destinations mounted", live.calendarContactsSwitchOn)
        assertNull(calendarMailboxesEntry(live, "Calendar") {})
    }

    /**
     * The page's destination is declared with the calendar's and opened from nowhere else, and the calendar's
     * destinations are mounted only under the switch, so with the switch off nothing can open the page.
     */
    @Test
    fun outsideAFixtureRunNothingOpensAnEventsPage() {
        assertFalse(app.graphFor(fixtureMode = false).calendarContactsSwitchOn)
        val sources = File("src/main/kotlin").walk().filter { it.extension == "kt" }.toList()
        assertTrue("no sources found from ${File(".").absolutePath}", sources.size > 50)
        val opening = sources.filter { "EventDestination(" in it.readText() }.map { it.name }.toSet()
        assertEquals(setOf("CalendarDestinations.kt"), opening)
        val navigation = sources.single { it.name == "AppNavigation.kt" }.readText()
        assertTrue(
            "the calendar's destinations are mounted behind the switch",
            Regex("""if \(graph\.calendarContactsSwitchOn\) \{\s*calendarDestinations\(""").containsMatchIn(navigation),
        )
    }

    @Test
    fun aFixtureRunOpensTheCalendarFromMailboxesAndBackReturns() {
        assertNotNull(calendarMailboxesEntry(app.graphFor(fixtureMode = true), "Calendar") {})
        val intent =
            Intent(ApplicationProvider.getApplicationContext(), MainActivity::class.java)
                .putExtra(FixtureMode.EXTRA, true)
        ActivityScenario.launch<MainActivity>(intent).use { scenario ->
            waitFor(MailboxesTags.LIST)
            compose.waitUntil(10_000) { compose.onAllNodes(hasText("Inboxes")).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithTag(MailboxesTags.LIST).performScrollToKey(MailboxesTags.entry("calendar"))
            compose.onNodeWithTag(MailboxesTags.entry("calendar")).performClick()
            waitFor(CalendarTags.LIST)
            try {
                compose.waitUntil(30_000) {
                    compose.onAllNodes(hasText("1:1 with Mira")).fetchSemanticsNodes().isNotEmpty()
                }
            } finally {
                compose.onRoot().captureRoboImage("build/outputs/roborazzi/calendar-fixture-run.png")
            }

            // A row opens the event's page, and Back returns to the List.
            compose.onNode(hasText("1:1 with Mira")).performClick()
            waitFor(EventPageTags.SCREEN)
            compose.waitUntil(
                30_000,
            ) { compose.onAllNodes(hasText("Organizer · you")).fetchSemanticsNodes().isNotEmpty() }
            compose.onRoot().captureRoboImage("build/outputs/roborazzi/calendar-event-fixture-run.png")
            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            waitFor(CalendarTags.LIST)

            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            waitFor(MailboxesTags.LIST)
        }
    }

    private fun waitFor(tag: String) =
        compose.waitUntil(timeoutMillis = 30_000) {
            compose.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty()
        }
}
