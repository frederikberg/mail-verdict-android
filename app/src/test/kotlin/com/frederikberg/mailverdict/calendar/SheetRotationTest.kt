package com.frederikberg.mailverdict.calendar

import android.content.Intent
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.frederikberg.mailverdict.FixtureMode
import com.frederikberg.mailverdict.MainActivity
import com.frederikberg.mailverdict.contract.Partstat
import com.frederikberg.mailverdict.kit.fixtures.EventFixtures
import com.frederikberg.mailverdict.kit.shell.RootArea
import com.frederikberg.mailverdict.mailboxes.MailboxesTags
import com.frederikberg.mailverdict.shell.ShellTags
import com.github.takahirom.roborazzi.captureScreenRoboImage
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A sheet open when the phone turns comes back over a dimmed page, as one opened on its side does. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h914dp-xxhdpi")
class SheetRotationTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private fun waitFor(tag: String) =
        compose.waitUntil(30_000) { compose.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty() }

    @Test
    fun theReplySheetKeepsThePageDimmedAfterARotation() {
        val intent =
            Intent(ApplicationProvider.getApplicationContext(), MainActivity::class.java)
                .putExtra(FixtureMode.EXTRA, true)
        ActivityScenario.launch<MainActivity>(intent).use { scenario ->
            waitFor(MailboxesTags.LIST)
            waitFor(ShellTags.tab(RootArea.Calendar))
            compose.onNodeWithTag(ShellTags.tab(RootArea.Calendar)).performClick()
            waitFor(CalendarTags.LIST)
            compose.onNodeWithTag(CalendarTags.SEARCH).performClick()
            waitFor(EventSearchTags.FIELD)
            compose.onNodeWithTag(EventSearchTags.FIELD).performTextInput("Quarterly planning Q1")
            waitFor(EventSearchTags.row(EventFixtures.PLANNING))
            compose.onNodeWithTag(EventSearchTags.row(EventFixtures.PLANNING)).performClick()
            waitFor(EventPageTags.answer(Partstat.Accepted))
            compose.onNodeWithTag(EventPageTags.answer(Partstat.Accepted)).performClick()
            waitFor(EventAnswerTags.SEND)

            RuntimeEnvironment.setQualifiers("w914dp-h411dp-land")
            scenario.recreate()
            waitFor(EventAnswerTags.SEND)
            compose.waitForIdle()
            captureScreenRoboImage("build/outputs/roborazzi/calendar-reply-sheet-rotated.png")
            // The sheet's window beside the sheet (640 dp wide, centred) holds only the scrim over the page.
            val window = compose.onNode(isDialog()).captureToImage().toPixelMap()
            val scrim = window[window.width * 880 / 914, window.height * 150 / 411].alpha
            assertTrue("the scrim beside the sheet has alpha $scrim", scrim > 0.2f)
        }
    }
}
