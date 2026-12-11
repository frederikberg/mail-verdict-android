package com.frederikberg.mailverdict.assistant

import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import com.frederikberg.mailverdict.contract.AssistantNotes
import com.frederikberg.mailverdict.kit.assistant.AssistantSettingsState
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
class AssistantSettingsScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val saved = mutableListOf<Pair<String?, String?>>()

    private fun show() {
        val notes =
            AssistantNotes(
                body = "Family is shared with Sam.",
                assistantBody = "You file invoices under Receipts.",
                updatedAt = "2026-12-01T10:00:00+00:00",
            )
        compose.setContent {
            MailVerdictTheme(dynamicColor = false) {
                AssistantSettingsScreen(
                    state = AssistantSettingsState(notes = notes),
                    allowance = null,
                    snackbar = SnackbarHostState(),
                    onBack = {},
                    onSet = { _, _ -> },
                    onSaveNotes = { body, assistantBody -> saved += body to assistantBody },
                )
            }
        }
    }

    @Test
    fun eachPartOfTheNotesIsSentOnlyWhenItWasEdited() {
        show()
        compose.onNodeWithTag(AssistantSettingsTags.ASSISTANT_NOTES).assertTextContains("Receipts", substring = true)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/assistant_settings_notes.png")

        compose.onNodeWithTag(AssistantSettingsTags.NOTES).performTextInput("Tea, not coffee. ")
        compose.onNodeWithTag(AssistantSettingsTags.NOTES_SAVE).performClick()
        assertEquals("Tea, not coffee. Family is shared with Sam." to null, saved.last())

        compose.onNodeWithTag(AssistantSettingsTags.ASSISTANT_NOTES).performTextClearance()
        compose.onNodeWithTag(AssistantSettingsTags.NOTES_SAVE).performClick()
        assertEquals(null to "", saved.last())
    }
}
