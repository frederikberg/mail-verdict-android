package com.frederikberg.mailverdict.ui

import androidx.activity.ComponentActivity
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.espresso.Espresso
import com.frederikberg.mailverdict.accounts.AccountFormScreen
import com.frederikberg.mailverdict.accounts.AccountFormTags
import com.frederikberg.mailverdict.kit.accounts.AccountFormInput
import com.frederikberg.mailverdict.ui.theme.MailVerdictTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** What was typed survives leaving the screen, or the person is asked. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
class UnsavedTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun aFieldIsWrittenWhenItsScreenGoesWhileItIsBeingTypedIn() {
        var shown by mutableStateOf(true)
        val written = mutableListOf<String>()
        compose.setContent {
            if (shown) CommittedTextField("5", "Retries", "field", onCommit = { written.add(it) }) else Text("gone")
        }
        compose.onNodeWithTag("field").performClick()
        compose.onNodeWithTag("field").performTextReplacement("57")
        assertEquals(emptyList<String>(), written)
        shown = false
        compose.waitForIdle()
        assertEquals(listOf("57"), written)
    }

    @Test
    fun aFieldNobodyChangedWritesNothing() {
        var shown by mutableStateOf(true)
        val written = mutableListOf<String>()
        compose.setContent { if (shown) CommittedTextField("5", "Retries", "field", onCommit = { written.add(it) }) }
        compose.onNodeWithTag("field").performClick()
        shown = false
        compose.waitForIdle()
        assertEquals(emptyList<String>(), written)
    }

    @Test
    fun aHalfFilledAccountFormAsksBeforeItGoes() {
        var left = 0
        compose.setContent {
            MailVerdictTheme(dynamicColor = false) {
                AccountFormScreen(
                    editing = false,
                    initial = AccountFormInput(),
                    submitting = false,
                    serverError = null,
                    onBack = { left++ },
                    onCreate = {},
                    onUpdate = {},
                )
            }
        }
        compose.onNodeWithTag(AccountFormTags.NAME).performTextInput("Work")
        compose.waitForIdle()
        Espresso.pressBack()
        compose.waitForIdle()
        assertEquals(0, left)
        compose.onNodeWithTag(UnsavedTags.KEEP).performClick()
        compose.waitForIdle()
        Espresso.pressBack()
        compose.waitForIdle()
        compose.onNodeWithTag(UnsavedTags.DISCARD).performClick()
        assertEquals(1, left)
    }
}
