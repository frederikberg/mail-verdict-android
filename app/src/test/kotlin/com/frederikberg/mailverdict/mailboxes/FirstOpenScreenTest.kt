package com.frederikberg.mailverdict.mailboxes

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.frederikberg.mailverdict.assistant.AssistantSetupTags
import com.frederikberg.mailverdict.ui.theme.MailVerdictTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
class FirstOpenScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val calls = mutableListOf<String>()

    private fun show(
        working: Boolean = false,
        error: String? = null,
        byHandOnly: Boolean = false,
    ) {
        compose.setContent {
            var email by remember { mutableStateOf("") }
            MailVerdictTheme {
                FirstOpenScreen(
                    email = email,
                    working = working,
                    error = error,
                    byHandOnly = byHandOnly,
                    onEmail = { email = it },
                    onConnect = { calls += "connect" },
                    onByHand = { calls += "by-hand" },
                    onOpenSettings = { calls += "settings" },
                )
            }
        }
    }

    @Test
    fun theAddressAloneStartsTheSetup() {
        show()

        compose.onNodeWithText("Your email address").assertIsDisplayed()
        compose.onNodeWithTag(AssistantSetupTags.CONNECT).assertIsNotEnabled()
        compose.onNodeWithTag(AssistantSetupTags.EMAIL).performTextInput("anna@example.com")
        compose.onNodeWithTag(AssistantSetupTags.CONNECT).assertIsEnabled().performClick()

        assertEquals(listOf("connect"), calls)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/first-open.png")
    }

    @Test
    fun theFormStaysOneTapAway() {
        show()

        compose.onNodeWithTag(AssistantSetupTags.MANUAL).performClick()

        assertEquals(listOf("by-hand"), calls)
    }

    @Test
    fun whereTheAssistantCannotSetUpAccountsTheFormTakesTheFieldsPlace() {
        show(byHandOnly = true)

        compose.onNodeWithTag(AssistantSetupTags.EMAIL).assertDoesNotExist()
        compose.onNodeWithTag(FirstOpenTags.BY_HAND_ONLY).performClick()

        assertEquals(listOf("by-hand"), calls)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/first-open-by-hand.png")
    }
}
