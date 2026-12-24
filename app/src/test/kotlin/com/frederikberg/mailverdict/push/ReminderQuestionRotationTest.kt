package com.frederikberg.mailverdict.push

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import com.frederikberg.mailverdict.ui.theme.MailVerdictTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The first-open reminder question brought back with the screen's saved state (a rotation, the process ending): the
 * page behind it is dimmed as when it first opened, also where the question shows a moment after the screen does,
 * as it does while this phone's notification settings are read.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w914dp-h411dp-land-xxhdpi")
class ReminderQuestionRotationTest {
    @get:Rule
    val compose = createComposeRule()

    private fun scrimBesideTheSheet(): Float {
        val window = compose.onNode(isDialog()).captureToImage().toPixelMap()
        // Beside the sheet, which is at most 640 dp wide and centred.
        return window[window.width * 880 / 914, window.height / 3].alpha
    }

    @Test
    fun theQuestionKeepsThePageDimmedWhenItComesBack() {
        val restoration = StateRestorationTester(compose)
        restoration.setContent {
            // Shown a frame after the screen, as the host waits for the settings.
            var ready by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { ready = true }
            MailVerdictTheme { if (ready) ReminderQuestionSheet(onAnswer = {}, onDismiss = {}) }
        }
        compose.waitForIdle()
        val before = scrimBesideTheSheet()
        assertTrue("dimmed when it opens: $before", before > 0.2f)
        restoration.emulateSavedInstanceStateRestore()
        compose.waitForIdle()
        val after = scrimBesideTheSheet()
        assertTrue("dimmed when it comes back: $after", after > 0.2f)
    }
}
