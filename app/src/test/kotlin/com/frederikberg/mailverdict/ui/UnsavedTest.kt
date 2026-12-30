package com.frederikberg.mailverdict.ui

import androidx.activity.ComponentActivity
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import com.frederikberg.mailverdict.kit.net.WriteOutcome
import com.frederikberg.mailverdict.settings.rememberSettingWrites
import com.frederikberg.mailverdict.ui.theme.MailVerdictTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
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

    /** Back starts the write and takes the screen away in the same moment, long before the server has answered. */
    @Test
    fun aSettingIsStillWrittenAfterItsScreenHasGone() {
        var shown by mutableStateOf(true)
        val app = CoroutineScope(Dispatchers.Main)
        val answer = CompletableDeferred<Unit>()
        val stored = mutableListOf<String>()
        compose.setContent {
            if (shown) {
                val writes = rememberSettingWrites(app)
                val snackbar = remember { SnackbarHostState() }
                CommittedTextField("5", "Retries", "field") { typed ->
                    writes.write(snackbar) {
                        answer.await()
                        stored += typed
                        WriteOutcome.Done
                    }
                    true
                }
            }
        }
        compose.onNodeWithTag("field").performClick()
        compose.onNodeWithTag("field").performTextReplacement("57")
        shown = false
        compose.waitForIdle()
        answer.complete(Unit)
        compose.waitForIdle()
        assertEquals(listOf("57"), stored)
        app.cancel()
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
