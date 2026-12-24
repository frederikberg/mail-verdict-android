package com.frederikberg.mailverdict.calendar

import android.content.Intent
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.frederikberg.mailverdict.FixtureMode
import com.frederikberg.mailverdict.MailVerdictApp
import com.frederikberg.mailverdict.MainActivity
import com.frederikberg.mailverdict.kit.shell.RootArea
import com.frederikberg.mailverdict.shell.ShellTags
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import java.time.ZoneId

/**
 * The Calendar brought back after the system ended the app's process: the first frame that draws it already has
 * the bar and the List on the day that was chosen, so nothing moves under a tap that follows. The process ending
 * is the activity recreated from its saved state over a new graph, as a new process builds one.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "en-rGB-w390dp-h844dp-xxhdpi")
class CalendarRestoreTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val app get() = ApplicationProvider.getApplicationContext<MailVerdictApp>()

    private fun waitFor(tag: String) =
        compose.waitUntil(30_000) { compose.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty() }

    @Test
    fun theFirstFrameAfterTheProcessEndedHasTheBarAndTheChosenDay() {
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
            val today =
                app
                    .graphFor(fixtureMode = true)
                    .calendarClock()
                    .atZone(ZoneId.systemDefault())
                    .toLocalDate()
            // A day of the strip's week other than today, whose title the List brings to its top.
            val chosen =
                (1L..6L)
                    .flatMap { listOf(today.plusDays(it), today.minusDays(it)) }
                    .first { day ->
                        compose.onAllNodes(hasTestTag(CalendarTags.day(day))).fetchSemanticsNodes().isNotEmpty()
                    }
            compose.onNodeWithTag(CalendarTags.day(chosen)).performClick()
            compose.waitForIdle()
            assertAtTop(chosen, "before")

            // A new process builds a new graph; the activity comes back from its saved state.
            app.graphFor(fixtureMode = false)
            compose.mainClock.autoAdvance = false
            scenario.recreate()
            // The first frame that draws the Calendar: what a person sees before anything has answered.
            compose.mainClock.advanceTimeByFrame()
            try {
                val bar = compose.onAllNodes(hasTestTag(ShellTags.BAR)).fetchSemanticsNodes()
                assertTrue("the bar is drawn with the first frame", bar.isNotEmpty())
                assertTrue("the bar is whole, not growing in: ${bar.first().size}", bar.first().size.height >= 200)
                assertAtTop(chosen, "first frames")
            } finally {
                compose.onRoot().captureRoboImage("build/outputs/roborazzi/calendar-restored-first-frame.png")
                compose.mainClock.autoAdvance = true
            }
        }
    }

    private fun assertAtTop(
        day: LocalDate,
        moment: String,
    ) {
        val list = compose.onNodeWithTag(CalendarTags.LIST).getBoundsInRoot()
        val titles = compose.onAllNodes(hasTestTag(CalendarTags.row("day:$day"))).fetchSemanticsNodes()
        assertTrue("$moment: $day is not listed", titles.isNotEmpty())
        val top = compose.onAllNodes(hasTestTag(CalendarTags.row("day:$day")))[0].getBoundsInRoot().top
        assertTrue("$moment: $day's title at $top, the List from ${list.top}", top - list.top < 60.dp)
    }
}
