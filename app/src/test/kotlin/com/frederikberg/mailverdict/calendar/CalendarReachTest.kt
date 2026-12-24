package com.frederikberg.mailverdict.calendar

import android.content.Intent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToKey
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.frederikberg.mailverdict.FixtureMode
import com.frederikberg.mailverdict.MailVerdictApp
import com.frederikberg.mailverdict.MainActivity
import com.frederikberg.mailverdict.contacts.ContactsTags
import com.frederikberg.mailverdict.contacts.PersonTags
import com.frederikberg.mailverdict.kit.calendar.CalendarView
import com.frederikberg.mailverdict.kit.calendar.EventPage
import com.frederikberg.mailverdict.kit.fixtures.ContactFixtures
import com.frederikberg.mailverdict.kit.shell.RootArea
import com.frederikberg.mailverdict.mailboxes.MailboxesTags
import com.frederikberg.mailverdict.shell.ShellTags
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Duration
import java.time.LocalTime
import java.time.ZoneOffset
import java.util.TimeZone

/**
 * Who can reach the calendar and an event's page: nobody using the released app, where their destinations
 * are not mounted and no bar is drawn; a fixture run, through the bar's Calendar tab, and the page from a row
 * of the List.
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
        assertFalse("the bar offered", live.shell.offered)
    }

    /**
     * The page's destination is declared with the calendar's and opened only from there, from the pages a
     * person, a mail or a chat leads to, whose own tests show they lead nowhere with the switch off, and from a
     * calendar notification's tap, which resolves to the page only while the calendar shows; the
     * calendar's destinations are mounted only under the switch, so with the switch off nothing can open the page.
     */
    @Test
    fun outsideAFixtureRunNothingOpensAnEventsPage() {
        assertFalse(app.graphFor(fixtureMode = false).calendarContactsSwitchOn)
        val sources = File("src/main/kotlin").walk().filter { it.extension == "kt" }.toList()
        assertTrue("no sources found from ${File(".").absolutePath}", sources.size > 50)
        val opening = sources.filter { "EventDestination(" in it.readText() }.map { it.name }.toSet()
        assertEquals(
            setOf("CalendarDestinations.kt", "ContactsDestinations.kt", "CalendarNotificationDestinations.kt"),
            opening,
        )
        val navigation = sources.single { it.name == "AppNavigation.kt" }.readText()
        assertTrue(
            "the calendar's destinations are mounted behind the switch",
            Regex("""if \(mounted\) \{\s*NavHost\([\s\S]*?navigation<CalendarArea>[^{]*\{\s*calendarDestinations\(""")
                .containsMatchIn(navigation),
        )
    }

    /**
     * Run at ten to midnight wherever the test runs: an event running then reaches into tomorrow and is listed
     * on both days, unless the fixture run keeps its own clock, as it must for its story to hold at any hour.
     */
    @Test
    fun aFixtureRunOpensTheCalendarFromItsTabAndBackReturnsToMailboxes() {
        val zone = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone(zoneWhereItIs(LocalTime.of(23, 50))))
        try {
            opensTheCalendarFromItsTabAndBackReturnsToMailboxes()
        } finally {
            TimeZone.setDefault(zone)
        }
    }

    /**
     * The tab, not a row of the list: on the first showing of the bar, Mailboxes' message about it lies over
     * the lowest rows of the list, and a tap there lands on the message.
     */
    private fun opensTheCalendarFromItsTabAndBackReturnsToMailboxes() {
        val intent =
            Intent(ApplicationProvider.getApplicationContext(), MainActivity::class.java)
                .putExtra(FixtureMode.EXTRA, true)
        ActivityScenario.launch<MainActivity>(intent).use { scenario ->
            waitFor(MailboxesTags.LIST)
            compose.waitUntil(10_000) { compose.onAllNodes(hasText("Inboxes")).fetchSemanticsNodes().isNotEmpty() }
            waitFor(ShellTags.tab(RootArea.Calendar))
            compose.onNodeWithTag(ShellTags.tab(RootArea.Calendar)).performClick()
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
            ) { compose.onAllNodes(hasText("Organized by")).fetchSemanticsNodes().isNotEmpty() }
            compose.onRoot().captureRoboImage("build/outputs/roborazzi/calendar-event-fixture-run.png")
            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            waitFor(CalendarTags.LIST)

            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            waitFor(MailboxesTags.LIST)
        }
    }

    /**
     * "Show in calendar" on an event opened from a person's page: the Calendar area opens on its List with the
     * event's row on screen, though the List had been left far from that day, the bar says Calendar, and the
     * Contacts tab still shows the person, where the event was opened from.
     */
    @Test
    fun showInCalendarFromAPersonsEventOpensTheCalendarAreaAndLeavesThePersonWhereTheyWere() {
        val intent =
            Intent(ApplicationProvider.getApplicationContext(), MainActivity::class.java)
                .putExtra(FixtureMode.EXTRA, true)
        ActivityScenario.launch<MainActivity>(intent).use {
            waitFor(MailboxesTags.LIST)
            // The Calendar area left with its List far from the event's day: the place it opens on again.
            waitFor(ShellTags.tab(RootArea.Calendar))
            compose.onNodeWithTag(ShellTags.tab(RootArea.Calendar)).performClick()
            waitFor(CalendarTags.LIST)
            compose.waitUntil(
                30_000,
            ) { compose.onAllNodes(hasText("1:1 with Mira")).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithTag(CalendarTags.LIST).performScrollToIndex(120)
            compose.waitForIdle()
            assertTrue(
                "the List left away from the event",
                compose.onAllNodes(hasText("Lunch with Lena")).fetchSemanticsNodes().isEmpty(),
            )
            waitFor(ShellTags.tab(RootArea.Contacts))
            compose.onNodeWithTag(ShellTags.tab(RootArea.Contacts)).performClick()
            waitFor(ContactsTags.LIST)
            compose.onNodeWithTag(ContactsTags.LIST).performScrollToKey(ContactFixtures.LENA)
            compose.onNodeWithTag(ContactsTags.row(ContactFixtures.LENA)).performClick()
            waitFor(PersonTags.PAGE)
            compose.waitUntil(
                30_000,
            ) { compose.onAllNodes(hasText("Lunch with Lena")).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("Lunch with Lena").performScrollTo().performClick()
            waitFor(EventPageTags.MENU)
            compose.onNodeWithTag(EventPageTags.MENU).performClick()
            compose.onNodeWithTag(EventPageTags.menu(EventPage.MenuEntry.Kind.ShowInCalendar)).performClick()

            waitFor(CalendarTags.LIST)
            compose.onNodeWithTag(ShellTags.tab(RootArea.Calendar)).assertIsSelected()
            compose.waitUntil(30_000) {
                compose
                    .onAllNodes(hasText("Lunch with Lena") and hasAnyAncestor(hasTestTag(CalendarTags.LIST)))
                    .fetchSemanticsNodes()
                    .isNotEmpty()
            }
            compose
                .onNode(hasText("Lunch with Lena") and hasAnyAncestor(hasTestTag(CalendarTags.LIST)))
                .assertIsDisplayed()
            compose.onNodeWithTag(ShellTags.tab(RootArea.Contacts)).performClick()
            waitFor(PersonTags.PAGE)
            compose.onNodeWithTag(EventPageTags.SCREEN).assertDoesNotExist()
        }
    }

    /**
     * A phone on its side: a rail at the start in place of the bar, no invitations band (the menu's button counts
     * them), no week strip over the grids and the month, so each view keeps its content. Pictured per view.
     */
    @Test
    @Config(qualifiers = "en-rGB-w891dp-h411dp-land-xxhdpi")
    fun onItsSideEveryViewKeepsItsHeight() {
        val intent =
            Intent(ApplicationProvider.getApplicationContext(), MainActivity::class.java)
                .putExtra(FixtureMode.EXTRA, true)
        ActivityScenario.launch<MainActivity>(intent).use {
            waitFor(ShellTags.tab(RootArea.Calendar))
            compose.onNodeWithTag(ShellTags.tab(RootArea.Calendar)).performClick()
            waitFor(CalendarTags.LIST)
            compose.waitUntil(
                30_000,
            ) { compose.onAllNodes(hasText("1:1 with Mira")).fetchSemanticsNodes().isNotEmpty() }
            compose.onRoot().captureRoboImage("build/outputs/roborazzi/calendar-landscape-list.png")
            // The count sits inside the menu's button, whose node merges it.
            compose.waitUntil(30_000) {
                compose
                    .onAllNodes(hasTestTag(CalendarTags.MORE_COUNT), useUnmergedTree = true)
                    .fetchSemanticsNodes()
                    .isNotEmpty()
            }
            assertTrue(compose.onAllNodesWithTag(CalendarTags.INVITATIONS).fetchSemanticsNodes().isEmpty())
            val bar = compose.onNodeWithTag(ShellTags.BAR).getBoundsInRoot()
            assertTrue("the rail stands at the start: $bar", bar.left.value == 0f && bar.right.value < 120f)
            compose.onRoot().captureRoboImage("build/outputs/roborazzi/calendar-landscape-list.png")
            for (view in listOf(CalendarView.Day, CalendarView.ThreeDays, CalendarView.Week, CalendarView.Month)) {
                compose.onNodeWithTag(CalendarViewTags.MENU).performClick()
                compose.onNodeWithTag(CalendarViewTags.entry(view)).performClick()
                compose.waitForIdle()
                assertTrue(
                    "no week strip over $view",
                    compose.onAllNodesWithTag(CalendarTags.WEEK_STRIP).fetchSemanticsNodes().isEmpty(),
                )
                compose.onRoot().captureRoboImage("build/outputs/roborazzi/calendar-landscape-${view.name}.png")
            }
        }
    }

    /** The fixed offset at which the wall clock reads [time] now, to the minute. */
    private fun zoneWhereItIs(time: LocalTime): ZoneOffset {
        val ahead = Duration.between(LocalTime.now(ZoneOffset.UTC), time).toMinutes()
        val minutes = Math.floorMod(ahead + 12 * 60, 24 * 60L) - 12 * 60
        return ZoneOffset.ofTotalSeconds(minutes.toInt() * 60)
    }

    private fun waitFor(tag: String) =
        compose.waitUntil(timeoutMillis = 30_000) {
            compose.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty()
        }
}
