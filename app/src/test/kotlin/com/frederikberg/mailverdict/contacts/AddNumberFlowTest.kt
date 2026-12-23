package com.frederikberg.mailverdict.contacts

import android.content.Intent
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.frederikberg.mailverdict.FixtureMode
import com.frederikberg.mailverdict.MailVerdictApp
import com.frederikberg.mailverdict.MainActivity
import com.frederikberg.mailverdict.kit.fixtures.ContactFixtures
import com.frederikberg.mailverdict.kit.fixtures.ReaderFixtures
import com.frederikberg.mailverdict.mailboxes.MailboxesTags
import com.frederikberg.mailverdict.reader.ReaderLinkMenuTags
import com.frederikberg.mailverdict.reader.ReaderTags
import com.frederikberg.mailverdict.ui.clickOnText
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * A phone number in a mail added to a contact, in the running activity (a fixture run): the write goes out with
 * the number as the mail wrote it, and the contact's page says where it went, with Undo.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
class AddNumberFlowTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val app get() = ApplicationProvider.getApplicationContext<MailVerdictApp>()

    private fun waitFor(text: String) =
        compose.waitUntil(30_000) {
            compose.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()
        }

    private fun waitForTag(tag: String) =
        compose.waitUntil(30_000) { compose.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty() }

    @Test
    fun aNumberInAMailIsAddedToAContactAndThePageSaysWhereItWent() {
        val intent =
            Intent(ApplicationProvider.getApplicationContext(), MainActivity::class.java)
                .putExtra(FixtureMode.EXTRA, true)
        ActivityScenario.launch<MainActivity>(intent).use {
            waitFor("Inboxes")
            val graph = app.currentGraph()
            // The first Mailboxes with the bar says where Calendar and Contacts went; taps wait until it is there.
            compose.waitUntil(30_000) { graph.shell.state.value.memory.barAnnounced }
            compose
                .onNodeWithTag(MailboxesTags.LIST)
                .performScrollToNode(hasTestTag(MailboxesTags.folder(ReaderFixtures.RECEIPTS)))
            compose.onNodeWithTag(MailboxesTags.folder(ReaderFixtures.RECEIPTS)).performClick()
            waitFor("Invitation: Team offsite")
            compose.onNodeWithText("Invitation: Team offsite").performClick()
            waitFor("+49 241 123456")
            compose.onNodeWithTag(ReaderTags.body(INVITE)).clickOnText("+49 241 123456")
            waitForTag(ReaderLinkMenuTags.ADD_TO_A_CONTACT)
            compose.onNodeWithTag(ReaderLinkMenuTags.ADD_TO_A_CONTACT).performClick()

            waitForTag(ContactPickerTags.row(ContactFixtures.LENA))
            compose.onNodeWithTag(ContactPickerTags.row(ContactFixtures.LENA)).performClick()
            waitForTag(PersonTags.PAGE)
            waitFor("to Lena Hofmann")
            val patch = graph.fixtures!!.recorded.last { it.key == "PATCH /api/contacts/${ContactFixtures.LENA}" }
            // The number goes to the contact as the mail wrote it, not as the digits its link dials.
            assertTrue(String(patch.body), String(patch.body).contains("\"+49 241 123456\""))
        }
    }

    private companion object {
        /** The invitation to the team offsite, a plain-text mail with a phone number. */
        const val INVITE = "00000000-0000-4000-8000-000000007002"
    }
}
