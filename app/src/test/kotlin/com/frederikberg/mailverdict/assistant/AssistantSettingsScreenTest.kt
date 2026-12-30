package com.frederikberg.mailverdict.assistant

import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.espresso.Espresso
import com.frederikberg.mailverdict.contract.AssistantAllowance
import com.frederikberg.mailverdict.contract.AssistantKeyStatus
import com.frederikberg.mailverdict.contract.AssistantNotes
import com.frederikberg.mailverdict.kit.assistant.AssistantSettingsState
import com.frederikberg.mailverdict.ui.UnsavedTags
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
    private val keys = mutableListOf<String>()

    private fun show(
        ownKey: AssistantKeyStatus = AssistantKeyStatus(configured = false, applies = true),
        keyError: String? = null,
        usedEur: Double? = 1.27,
    ) {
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
                    allowance =
                        AssistantAllowance(
                            exhausted = false,
                            limited = true,
                            resetsAt = "2027-01-01T00:00:00+00:00",
                            usedFraction = 0.34,
                            usedEur = usedEur,
                        ),
                    ownKey = ownKey,
                    keyBusy = false,
                    keyError = keyError,
                    snackbar = SnackbarHostState(),
                    onBack = { left++ },
                    onSet = { _, _ -> },
                    onSaveKey = { key, onStored ->
                        keys += key
                        onStored()
                    },
                    onDismissKeyError = {},
                    onRemoveKey = { keys += "removed" },
                    onSaveNotes = { body, assistantBody, onAnswer ->
                        saved += body to assistantBody
                        onAnswer(taken)
                    },
                )
            }
        }
    }

    private var left = 0
    private var taken = true

    /** Back with a sentence typed: asked, saved in one tap and gone, but never gone while the server refuses it. */
    @Test
    fun leavingWithNotesTypedAsksAndCanSaveThem() {
        taken = false
        show()
        compose.onNodeWithTag(AssistantSettingsTags.NOTES).performScrollTo().performTextInput("Tea, not coffee. ")
        compose.onNodeWithTag(AssistantSettingsTags.NOTES_SAVE_TOP).assertExists()
        Espresso.pressBack()
        compose.waitForIdle()
        assertEquals(0, left)
        compose.onNodeWithTag(UnsavedTags.SAVE).performClick()
        assertEquals("Tea, not coffee. Family is shared with Sam." to null, saved.last())
        assertEquals("refused, so the text is still here", 0, left)

        taken = true
        compose.waitForIdle()
        Espresso.pressBack()
        compose.waitForIdle()
        compose.onNodeWithTag(UnsavedTags.SAVE).performClick()
        assertEquals(1, left)
    }

    @Test
    fun eachPartOfTheNotesIsSentOnlyWhenItWasEdited() {
        show()
        compose
            .onNodeWithTag(AssistantSettingsTags.ASSISTANT_NOTES)
            .performScrollTo()
            .assertTextContains("Receipts", substring = true)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/assistant_settings_notes.png")

        compose.onNodeWithTag(AssistantSettingsTags.NOTES).performScrollTo().performTextInput("Tea, not coffee. ")
        compose.onNodeWithTag(AssistantSettingsTags.NOTES_SAVE).performScrollTo().performClick()
        assertEquals("Tea, not coffee. Family is shared with Sam." to null, saved.last())

        compose.onNodeWithTag(AssistantSettingsTags.ASSISTANT_NOTES).performScrollTo().performTextClearance()
        compose.onNodeWithTag(AssistantSettingsTags.NOTES_SAVE).performScrollTo().performClick()
        assertEquals(null to "", saved.last())
    }

    @Test
    fun theMonthShowsItsCostInEurosOrSaysItIsUnknown() {
        show()
        compose.onNodeWithTag(AssistantSettingsTags.COST).assertTextContains("€1.27", substring = true)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/assistant_settings_euros.png")
    }

    @Test
    fun aModelWithoutAPriceLeavesTheCostUnknownInsteadOfZero() {
        show(usedEur = null)
        compose.onNodeWithTag(AssistantSettingsTags.COST).assertTextContains("unknown", substring = true)
    }

    @Test
    fun anOwnKeyIsAddedThroughAMaskedFieldAndItsRefusalStaysWithTheTypedKey() {
        show(keyError = "Anthropic refused this key: invalid x-api-key. Nothing was stored.")
        compose.onNodeWithTag(AssistantSettingsTags.KEY_STATUS).assertTextContains("No key of your own")
        compose.onNodeWithTag(AssistantSettingsTags.KEY_EDIT).performScrollTo().performClick()
        compose
            .onNodeWithTag(AssistantSettingsTags.KEY_FIELD)
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Password))
        compose.onNodeWithTag(AssistantSettingsTags.KEY_SAVE).assertIsNotEnabled()
        compose.onNodeWithTag(AssistantSettingsTags.KEY_FIELD).performTextInput(" sk-ant-example ")
        compose
            .onNodeWithTag(
                AssistantSettingsTags.KEY_ERROR,
            ).assertTextContains("Nothing was stored", substring = true)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/assistant_settings_key_refused.png")

        compose.onNodeWithTag(AssistantSettingsTags.KEY_SAVE).performClick()

        assertEquals(listOf("sk-ant-example"), keys)
        compose.onNodeWithTag(AssistantSettingsTags.KEY_FIELD).assertDoesNotExist()
    }

    @Test
    fun aStoredKeyShowsOnlyItsLastFourAndRemovingAsksFirst() {
        show(ownKey = AssistantKeyStatus(configured = true, applies = true, hint = "a1b2", usedEur = 0.42))
        compose.onNodeWithTag(AssistantSettingsTags.KEY_STATUS).assertTextContains("a1b2", substring = true)
        compose.onNodeWithTag(AssistantSettingsTags.COST).assertTextContains("on your key", substring = true)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/assistant_settings_own_key.png")

        compose.onNodeWithTag(AssistantSettingsTags.KEY_REMOVE).performScrollTo().performClick()
        assertEquals(emptyList<String>(), keys)
        compose.onNodeWithTag(AssistantSettingsTags.KEY_REMOVE_CONFIRM).performClick()

        assertEquals(listOf("removed"), keys)
    }

    @Test
    fun whereTheServersProviderUsesNoPersonalKeyNoneCanBeAddedARemainingOneCanGoAndTheAllowanceShows() {
        show(ownKey = AssistantKeyStatus(configured = true, applies = false, hint = "a1b2"))

        compose.onNodeWithTag(AssistantSettingsTags.KEY_NOT_USED).assertExists()
        compose.onNodeWithTag(AssistantSettingsTags.KEY_EDIT).assertDoesNotExist()
        compose.onNodeWithTag(AssistantSettingsTags.KEY_REMOVE).assertExists()
        compose.onNodeWithTag(AssistantSettingsTags.COST).assertTextContains("on this server", substring = true)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/assistant_settings_key_not_used.png")
    }
}
