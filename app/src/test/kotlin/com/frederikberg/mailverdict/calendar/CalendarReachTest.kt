package com.frederikberg.mailverdict.calendar

import android.content.Intent
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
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
 * Who can reach the calendar and an event's page: nobody whose server has not listed the feature, where no bar is
 * drawn although the destinations are mounted; a fixture run, through the bar's Calendar tab, and the page from a
 * row of the List.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
class CalendarReachTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val app get() = ApplicationProvider.getApplicationContext<MailVerdictApp>()

    @Test
    fun outsideAFixtureRunTheCalendarIsNotOfferedBeforeTheServerListsIt() {
        val live = app.graphFor(fixtureMode = false)
        assertTrue("destinations mounted", live.calendarContactsSwitchOn)
        assertFalse("the bar offered", live.shell.offered)
    }

    /**
     * The page's destination is declared with the calendar's and opened only from there, from the pages a
     * person, a mail or a chat leads to, whose own tests show they lead nowhere while the areas are not offered, and
     * from a calendar notification's tap, which resolves to the page only while the calendar shows; the
     * calendar's destinations are mounted only under the switch, so with the switch off nothing can open the page.
     */
    @Test
    fun onlyTheCalendarsOwnPathsOpenAnEventsPage() {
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
     * A phone on its side, as the one the calendar was walked on: 914 x 411 dp under a 24 dp status bar and a 24 dp
     * navigation bar. A rail at the start in place of the bar, no invitations band (the menu's button counts them,
     * beside its dots), no week strip over any view, so the List shows at least four events whole. Pictured per view.
     */
    @Test
    @Config(qualifiers = "en-rGB-w914dp-h411dp-land-xxhdpi")
    fun onItsSideEveryViewKeepsItsHeight() {
        val intent =
            Intent(ApplicationProvider.getApplicationContext(), MainActivity::class.java)
                .putExtra(FixtureMode.EXTRA, true)
        ActivityScenario.launch<MainActivity>(intent).use { scenario ->
            waitFor(ShellTags.tab(RootArea.Calendar))
            compose.onNodeWithTag(ShellTags.tab(RootArea.Calendar)).performClick()
            waitFor(CalendarTags.LIST)
            compose.waitUntil(
                30_000,
            ) { compose.onAllNodes(hasText("1:1 with Mira")).fetchSemanticsNodes().isNotEmpty() }
            phoneBars(scenario)
            // The count sits inside the menu's button, whose node merges it.
            compose.waitUntil(30_000) {
                compose
                    .onAllNodes(hasTestTag(CalendarTags.MORE_COUNT), useUnmergedTree = true)
                    .fetchSemanticsNodes()
                    .isNotEmpty()
            }
            assertTrue(compose.onAllNodesWithTag(CalendarTags.INVITATIONS).fetchSemanticsNodes().isEmpty())
            assertTrue(compose.onAllNodesWithTag(CalendarTags.WEEK_STRIP).fetchSemanticsNodes().isEmpty())
            val bar = compose.onNodeWithTag(ShellTags.BAR).getBoundsInRoot()
            assertTrue("the rail stands at the start: $bar", bar.left.value == 0f && bar.right.value < 120f)
            val list = compose.onNodeWithTag(CalendarTags.LIST).fetchSemanticsNode().boundsInRoot
            val whole =
                compose
                    .onAllNodes(hasTestTagStarting("calendar-row:event:"))
                    .fetchSemanticsNodes()
                    .map { it.boundsInRoot }
                    .count { it.top >= list.top && it.bottom <= list.bottom }
            assertTrue("$whole events whole in the List", whole >= 4)
            val dots = compose.onNodeWithTag(CalendarTags.MORE_ICON, useUnmergedTree = true).getBoundsInRoot()
            val count = compose.onNodeWithTag(CalendarTags.MORE_COUNT, useUnmergedTree = true).getBoundsInRoot()
            // The three dots stand in the middle 4 dp of the icon.
            assertTrue(
                "the count at $count covers the dots at $dots",
                count.left >= (dots.left + dots.right) / 2 + 2.dp,
            )
            val screen = compose.onRoot().getBoundsInRoot()
            assertTrue("the count at $count touches the screen's edge", count.right <= screen.right - 4.dp)
            compose.onRoot().captureRoboImage("build/outputs/roborazzi/calendar-landscape-list.png")
            for (view in listOf(CalendarView.Day, CalendarView.ThreeDays, CalendarView.Week, CalendarView.Month)) {
                compose.onNodeWithTag(CalendarViewTags.MENU).performClick()
                compose.onNodeWithTag(CalendarViewTags.entry(view)).performClick()
                compose.waitForIdle()
                phoneBars(scenario)
                assertTrue(
                    "no week strip over $view",
                    compose.onAllNodesWithTag(CalendarTags.WEEK_STRIP).fetchSemanticsNodes().isEmpty(),
                )
                // With neither strip nor a header of its own, Day names its day in the title ("Thu 24 Dec"); the
                // views with day headers keep the month there.
                val title = titleText()
                val namesADay = Regex("""[A-Z][a-z]{2} \d{1,2} [A-Z][a-z]{2}( \d{4})?""").matches(title)
                assertEquals("the title \"$title\" over $view", view == CalendarView.Day, namesADay)
                compose.onRoot().captureRoboImage("build/outputs/roborazzi/calendar-landscape-${view.name}.png")
            }
        }
    }

    /** What a sentence after a move says on a phone on its side stands at the bottom edge, beside the create button. */
    @Test
    @Config(qualifiers = "en-rGB-w914dp-h411dp-land-xxhdpi")
    fun onItsSideASentenceStandsAtTheBottomBesideTheCreateButton() {
        val intent =
            Intent(ApplicationProvider.getApplicationContext(), MainActivity::class.java)
                .putExtra(FixtureMode.EXTRA, true)
        ActivityScenario.launch<MainActivity>(intent).use { scenario ->
            waitFor(ShellTags.tab(RootArea.Calendar))
            compose.onNodeWithTag(ShellTags.tab(RootArea.Calendar)).performClick()
            waitFor(CalendarTags.LIST)
            compose.onNodeWithTag(CalendarViewTags.MENU).performClick()
            compose.onNodeWithTag(CalendarViewTags.entry(CalendarView.Day)).performClick()
            compose.waitUntil(30_000) {
                compose.onAllNodes(hasTestTagStarting("calendar-pill:")).fetchSemanticsNodes().isNotEmpty()
            }
            phoneBars(scenario)
            // A long press on an all-day pill says where such an event is moved.
            compose.onAllNodes(hasTestTagStarting("calendar-pill:"))[0].performTouchInput { longClick() }
            compose.waitUntil(30_000) {
                compose.onAllNodes(hasTestTag(CalendarTags.SNACKBAR)).fetchSemanticsNodes().any {
                    it.size.height > 0
                }
            }
            compose.waitForIdle()
            val root = compose.onRoot().getBoundsInRoot()
            val sentence = compose.onNodeWithTag(CalendarTags.SNACKBAR).getBoundsInRoot()
            val create = compose.onNodeWithTag(CalendarTags.CREATE).getBoundsInRoot()
            assertTrue(
                "the sentence at $sentence is not at the bottom of $root",
                sentence.bottom >= root.bottom - 24.dp,
            )
            assertTrue("the sentence at $sentence covers the button at $create", sentence.right <= create.left)
            compose.onRoot().captureRoboImage("build/outputs/roborazzi/calendar-landscape-sentence.png")
        }
    }

    /** The words of the top bar's title. */
    private fun titleText(): String =
        compose
            .onAllNodes(hasAnyAncestor(hasTestTag(CalendarTags.TITLE)), useUnmergedTree = true)
            .fetchSemanticsNodes()
            .flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }
            .joinToString(" ") { it.text }

    /** The system bars of the phone on its side: a 24 dp status bar and a 24 dp gesture bar. */
    private fun phoneBars(scenario: ActivityScenario<MainActivity>) {
        val px = with(compose.density) { 24.dp.roundToPx() }
        val insets =
            WindowInsetsCompat
                .Builder()
                .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, px, 0, 0))
                .setVisible(WindowInsetsCompat.Type.statusBars(), true)
                .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, px))
                .setVisible(WindowInsetsCompat.Type.navigationBars(), true)
                .build()
        scenario.onActivity { ViewCompat.dispatchApplyWindowInsets(it.window.decorView, insets) }
        compose.waitForIdle()
    }

    private fun hasTestTagStarting(prefix: String) =
        SemanticsMatcher("test tag starting with $prefix") {
            it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith(prefix) == true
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
