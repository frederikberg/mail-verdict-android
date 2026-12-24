package com.frederikberg.mailverdict.contacts

import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import com.frederikberg.mailverdict.calendar.CalendarEditing
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Instant

/** When a contacts sentence with Undo is said: its window is counted from the write, not from when a screen shows. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
class ContactMessagesTest {
    @get:Rule
    val compose = createComposeRule()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @After
    fun stop() = scope.cancel()

    private fun shown(text: String) =
        compose.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun anUndoIsCountedFromTheWriteNotFromTheScreenThatSaysIt() {
        var clock = Instant.parse("2026-12-23T13:02:00Z")
        val messages = ContactMessages(scope) { clock }
        val written = clock
        messages.say(CalendarEditing.Message("Added to Work", written, undo = {}))
        // The person was on another screen for eleven seconds: the window has passed before any contacts screen shows.
        clock = clock.plusSeconds(11)
        val host = SnackbarHostState()
        compose.setContent {
            ContactMessages(messages, host, "Undo")
            SnackbarHost(host)
        }
        compose.waitUntil(10_000) { messages.message.value == null }
        compose.waitForIdle()
        assertFalse(shown("Added to Work"))
        // One written now is said, with its Undo.
        compose.runOnIdle { messages.say(CalendarEditing.Message("Added to Climbing", clock, undo = {})) }
        compose.waitUntil(10_000) { shown("Added to Climbing") }
        assertTrue(shown("Undo"))
    }
}
