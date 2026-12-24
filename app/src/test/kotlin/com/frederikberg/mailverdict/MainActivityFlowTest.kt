package com.frederikberg.mailverdict

import android.content.Intent
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.frederikberg.mailverdict.mailboxes.MailboxesTags
import com.frederikberg.mailverdict.reader.ReaderTags
import com.frederikberg.mailverdict.search.SearchTags
import com.frederikberg.mailverdict.settings.SettingsTags
import com.frederikberg.mailverdict.signin.SignInTags
import com.frederikberg.mailverdict.spamreview.SpamReviewTags
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The whole signed-in path on canned data: overview, a folder, settings, sign-out back to the sign-in screen. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
class MainActivityFlowTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private fun launchFixture(): ActivityScenario<MainActivity> {
        val intent =
            Intent(ApplicationProvider.getApplicationContext(), MainActivity::class.java)
                .putExtra(FixtureMode.EXTRA, true)
        return ActivityScenario.launch(intent)
    }

    private fun waitForText(text: String) =
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithTextCount(text) > 0
        }

    private fun androidx.compose.ui.test.junit4.ComposeTestRule.onAllNodesWithTextCount(text: String) =
        onAllNodes(
            androidx.compose.ui.test
                .hasText(text),
        ).fetchSemanticsNodes().size

    @Test
    fun fixtureModeOpensOnTheOverviewAndWalksToSettingsAndBackToSignIn() {
        launchFixture().use {
            waitForText("Inboxes")
            compose.onNodeWithText("Private").assertExists()

            compose.onNodeWithTag(MailboxesTags.SETTINGS).performClick()
            waitForText("Alex Example")

            compose.onNodeWithTag(SettingsTags.SIGN_OUT).performScrollTo().performClick()
            compose.onNodeWithTag(SettingsTags.CONFIRM_SIGN_OUT).performClick()

            compose.waitUntil(timeoutMillis = 10_000) {
                compose
                    .onAllNodes(
                        androidx.compose.ui.test
                            .hasTestTag(SignInTags.SIGN_IN),
                    ).fetchSemanticsNodes()
                    .isNotEmpty()
            }
        }
    }

    @Test
    fun aFolderOpensItsMessagesTheReaderShowsOneAndBackRetracesTheSteps() {
        launchFixture().use { scenario ->
            waitForText("Inboxes")
            check((ApplicationProvider.getApplicationContext<MailVerdictApp>()).currentGraph().fixtureMode)

            compose.onNodeWithText("Archive").performClick()
            waitForText("Quarterly planning")
            compose.onNodeWithText("Ada Lovelace").performClick()
            waitForText("First draft is in.")

            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            waitForText("Quarterly planning")
            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            waitForText("Inboxes")
        }
    }

    /**
     * Leaving the reader is a cut: the reader is gone and its list is there in the first frames after Back, where
     * the navigation's fade would keep the reader (and a web view in it) drawn into a fading layer for 700 ms.
     */
    @Test
    fun theReaderLeavesWithoutAFade() {
        launchFixture().use { scenario ->
            waitForText("Inboxes")
            compose.onNodeWithText("Archive").performClick()
            waitForText("Quarterly planning")
            compose.onNodeWithText("Ada Lovelace").performClick()
            waitForTag(ReaderTags.PAGER)
            compose.waitForIdle()

            compose.mainClock.autoAdvance = false
            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            compose.mainClock.advanceTimeBy(200)
            compose.onAllNodes(hasTestTag(ReaderTags.PAGER)).assertCountEquals(0)
            compose.onNodeWithText("Ada Lovelace").assertExists()
            compose.mainClock.autoAdvance = true
        }
    }

    private fun waitForTag(tag: String) =
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty()
        }

    private fun fixtureMessage(n: Int) = "00000000-0000-4000-8000-0000000010" + n.toString().padStart(2, '0')

    /** The reader's arrows follow the queue it was opened from: three rows, opened on the first. */
    @Test
    fun aSpamReviewRowOpensTheReaderPagingThroughTheQueue() {
        launchFixture().use {
            waitForText("Inboxes")
            // A fixture run's first Mailboxes says once where Calendar and Contacts went, over the list's lowest
            // rows; scrolled to once it is there, the row stands clear of it.
            val shell = ApplicationProvider.getApplicationContext<MailVerdictApp>().currentGraph().shell
            compose.waitUntil(10_000) { shell.state.value.memory.barAnnounced }
            compose.waitForIdle()
            compose.onNodeWithTag(MailboxesTags.LIST).performScrollToKey(MailboxesTags.entry("spam-review"))
            compose.onNodeWithTag(MailboxesTags.entry("spam-review")).performClick()
            waitForTag(SpamReviewTags.row(fixtureMessage(3)))
            compose.onNodeWithTag(SpamReviewTags.row(fixtureMessage(3))).performClick()
            waitForTag(ReaderTags.PAGER)

            compose.onNodeWithTag(ReaderTags.PREVIOUS).assertIsNotEnabled()
            compose.onNodeWithTag(ReaderTags.NEXT).performClick()
            compose.onNodeWithTag(ReaderTags.PREVIOUS).assertIsEnabled()
            compose.onNodeWithTag(ReaderTags.NEXT).performClick()
            compose.onNodeWithTag(ReaderTags.NEXT).assertIsNotEnabled()
        }
    }

    @Test
    fun aSearchResultOpensTheReaderPagingThroughTheResults() {
        launchFixture().use {
            waitForText("Inboxes")
            compose.onNodeWithTag(MailboxesTags.SEARCH).performClick()
            compose.onNodeWithTag(SearchTags.FIELD).performTextInput("planning")
            waitForTag(SearchTags.row(fixtureMessage(1)))
            compose.onNodeWithTag(SearchTags.row(fixtureMessage(1))).performClick()
            waitForTag(ReaderTags.PAGER)

            compose.onNodeWithTag(ReaderTags.PREVIOUS).assertIsNotEnabled()
            compose.onNodeWithTag(ReaderTags.NEXT).performClick()
            compose.onNodeWithTag(ReaderTags.PREVIOUS).assertIsEnabled()
        }
    }
}
