package com.frederikberg.mailverdict.launch

import android.content.Intent
import android.net.Uri
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.frederikberg.mailverdict.FixtureMode
import com.frederikberg.mailverdict.MailVerdictApp
import com.frederikberg.mailverdict.MainActivity
import com.frederikberg.mailverdict.assistant.AssistantChatTags
import com.frederikberg.mailverdict.compose.ComposeTags
import com.frederikberg.mailverdict.orders.OrdersTags
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** What something outside the app asks for lands on its screen, on canned data. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
class LaunchFlowTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private fun launch(intent: Intent): ActivityScenario<MainActivity> =
        ActivityScenario.launch(
            intent
                .setClass(ApplicationProvider.getApplicationContext(), MainActivity::class.java)
                .putExtra(FixtureMode.EXTRA, true),
        )

    private fun waitForTag(tag: String) =
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty()
        }

    private fun waitForText(text: String) =
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()
        }

    @Test
    fun aMailtoLinkOpensTheComposerFilledIn() {
        launch(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:ada@example.com?subject=Lunch%20plans"))).use {
            waitForTag(ComposeTags.SEND)
            waitForText("Lunch plans")
            compose.onNodeWithText("ada@example.com").assertExists()
        }
    }

    @Test
    fun theNewMessageShortcutOpensAnEmptyComposer() {
        launch(Intent(ExternalLaunch.ACTION_NEW_MESSAGE)).use { waitForTag(ComposeTags.SEND) }
    }

    @Test
    fun theOpenTicketsShortcutOpensTheTicketsStillOpen() {
        launch(Intent(ExternalLaunch.ACTION_OPEN_TICKETS)).use {
            waitForTag(OrdersTags.CHIP_OPEN)
            compose.onNodeWithTag(OrdersTags.CHIP_OPEN).assertIsSelected()
            compose.onNodeWithTag(OrdersTags.kind("Tickets")).assertIsSelected()
        }
    }

    @Test
    fun theNewAssistantChatShortcutOpensABlankChatWithTheKeyboardUp() {
        launch(Intent(ExternalLaunch.ACTION_NEW_ASSISTANT_CHAT)).use {
            waitForTag(AssistantChatTags.FIELD)
            compose.onNodeWithTag(AssistantChatTags.FIELD).assertIsFocused()
        }
    }

    @Test
    fun aRecreatedActivityDoesNotOpenTheLinkAgain() {
        launch(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:ada@example.com"))).use { scenario ->
            waitForTag(ComposeTags.SEND)

            scenario.recreate()
            waitForTag(ComposeTags.SEND)
            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }

            waitForText("Inboxes")
            assertEquals(
                null,
                ApplicationProvider
                    .getApplicationContext<MailVerdictApp>()
                    .currentGraph()
                    .deepLinks.pending.value,
            )
        }
    }
}
