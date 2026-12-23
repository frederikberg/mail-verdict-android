package com.frederikberg.mailverdict.calendar

import android.content.Intent
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.frederikberg.mailverdict.FixtureMode
import com.frederikberg.mailverdict.MainActivity
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.kit.fixtures.EventFixtures
import com.frederikberg.mailverdict.kit.shell.RootArea
import com.frederikberg.mailverdict.mailboxes.MailboxesTags
import com.frederikberg.mailverdict.shell.ShellTags
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The invitations list, search, the calendar's settings and the calendars, reached the way a person reaches them in
 * a fixture run: the line over the List, the calendar's "..." menu; Back returns to the screen they came from.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
class CalendarListsFlowTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private fun waitFor(tag: String) =
        compose.waitUntil(
            timeoutMillis = 30_000,
        ) { compose.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty() }

    private fun waitForText(text: String) =
        compose.waitUntil(timeoutMillis = 30_000) {
            compose.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()
        }

    private fun inCalendar(steps: (ActivityScenario<MainActivity>) -> Unit) {
        val intent =
            Intent(
                ApplicationProvider.getApplicationContext(),
                MainActivity::class.java,
            ).putExtra(FixtureMode.EXTRA, true)
        ActivityScenario.launch<MainActivity>(intent).use { scenario ->
            waitFor(MailboxesTags.LIST)
            waitFor(ShellTags.tab(RootArea.Calendar))
            compose.onNodeWithTag(ShellTags.tab(RootArea.Calendar)).performClick()
            waitFor(CalendarTags.LIST)
            steps(scenario)
        }
    }

    private fun back(scenario: ActivityScenario<MainActivity>) =
        scenario.onActivity {
            it.onBackPressedDispatcher.onBackPressed()
        }

    /** The line opens the list; Not now leaves the count at once, the line says the list's number, and Back returns to it. */
    @Test
    fun theInvitationsLineOpensTheListWhoseCountItSays() =
        inCalendar { scenario ->
            waitFor(CalendarTags.INVITATIONS)
            waitForText("4 invitations wait for you")
            compose.onNodeWithTag(CalendarTags.INVITATIONS).performClick()
            waitFor(InvitationsTags.SCREEN)
            waitForText("Quarterly planning Q1")
            compose.onNodeWithText("Waiting for your answer · 2").assertIsDisplayed()
            val housewarming = "event:${EventFixtures.HOUSEWARMING}"
            compose.onNodeWithTag(InvitationsTags.aside(housewarming)).performScrollTo().performClick()
            // Set aside, it leaves the answers owed at once: its fold is at the list's end, out of sight.
            compose.waitUntil(30_000) {
                compose.onAllNodes(hasTestTag(InvitationsTags.row(housewarming))).fetchSemanticsNodes().isEmpty()
            }
            back(scenario)
            waitFor(CalendarTags.LIST)
            waitForText("3 invitations wait for you")
        }

    /** "Not now" says what it did with Undo, the sentence stays until closed, and Undo brings the row back. */
    @Test
    fun notNowSaysWhatItDidAndItsUndoStaysUntilPressed() =
        inCalendar {
            waitFor(CalendarTags.INVITATIONS)
            compose.onNodeWithTag(CalendarTags.INVITATIONS).performClick()
            waitForText("Quarterly planning Q1")
            val housewarming = "event:${EventFixtures.HOUSEWARMING}"
            compose.onNodeWithTag(InvitationsTags.aside(housewarming)).performScrollTo().performClick()
            waitForText("set aside ·")
            // A moment later the sentence and its Undo are still there: nothing takes them down but the person.
            compose.mainClock.advanceTimeBy(10_000)
            compose.waitForIdle()
            compose.onNode(hasText("set aside ·", substring = true)).assertIsDisplayed()
            compose.onNodeWithText("Undo").assertIsDisplayed().performClick()
            waitFor(InvitationsTags.row(housewarming))
        }

    /**
     * Search is the magnifier in the bar; the menu holds Calendars, Invitations with what waits there, and Calendar
     * settings. Each opens its screen and Back returns.
     */
    @Test
    fun theBarAndTheMenuOpenEachScreenAndBackReturnsToTheList() =
        inCalendar { scenario ->
            compose.onNodeWithTag(CalendarTags.SEARCH).performClick()
            waitFor(EventSearchTags.SCREEN)
            back(scenario)
            waitFor(CalendarTags.LIST)
            waitForText("4 invitations wait for you")
            for ((label, screen) in listOf(
                R.string.calendar_menu_calendars to CalendarsTags.SCREEN,
                R.string.calendar_menu_invitations to InvitationsTags.SCREEN,
                R.string.calendar_menu_settings to CalendarSettingsTags.SCREEN,
            )) {
                compose.onNodeWithTag(CalendarTags.MORE).performClick()
                compose.onAllNodes(hasTestTag(CalendarTags.menu(R.string.calendar_menu_search))).assertCountEquals(0)
                compose.onNodeWithText("Invitations · 4").assertIsDisplayed()
                compose.onNodeWithTag(CalendarTags.menu(label)).performClick()
                waitFor(screen)
                back(scenario)
                waitFor(CalendarTags.LIST)
            }
        }

    /** A hit opens the event's page, and Back returns to the results, the typed words still there. */
    @Test
    fun aSearchHitOpensItsPageAndBackReturnsToTheResults() =
        inCalendar { scenario ->
            compose.onNodeWithTag(CalendarTags.SEARCH).performClick()
            waitFor(EventSearchTags.FIELD)
            compose.onNodeWithTag(EventSearchTags.FIELD).performTextInput("dentist")
            waitFor(EventSearchTags.row(EventFixtures.DENTIST))
            compose.onNodeWithTag(EventSearchTags.row(EventFixtures.DENTIST)).performClick()
            waitFor(EventPageTags.SCREEN)
            back(scenario)
            waitFor(EventSearchTags.row(EventFixtures.DENTIST))
            compose.onNodeWithTag(EventSearchTags.row(EventFixtures.DENTIST)).assertIsDisplayed()
        }
}
