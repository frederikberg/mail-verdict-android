package com.frederikberg.mailverdict.contacts

import android.content.Intent
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.frederikberg.mailverdict.FixtureMode
import com.frederikberg.mailverdict.MailVerdictApp
import com.frederikberg.mailverdict.MainActivity
import com.frederikberg.mailverdict.kit.fixtures.ContactFixtures
import com.frederikberg.mailverdict.kit.fixtures.ReaderFixtures
import com.frederikberg.mailverdict.kit.session.SessionState
import com.frederikberg.mailverdict.kit.shell.RootArea
import com.frederikberg.mailverdict.mailboxes.MailboxesTags
import com.frederikberg.mailverdict.reader.ReaderLinkMenuTags
import com.frederikberg.mailverdict.reader.ReaderTags
import com.frederikberg.mailverdict.shell.ShellTags
import com.frederikberg.mailverdict.ui.clickOnText
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * What a contacts write said, with its Undo, outlives a rotation in the running activity (a fixture run): the
 * sentence comes back on the recreated screen and its Undo still takes the change back. A number added from a mail
 * goes to the contact as the mail wrote it.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
class ContactMessagesFlowTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val app get() = ApplicationProvider.getApplicationContext<MailVerdictApp>()

    private fun shown(text: String) =
        compose.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()

    private fun waitFor(text: String) = compose.waitUntil(30_000) { shown(text) }

    private fun waitForTag(tag: String) =
        compose.waitUntil(30_000) { compose.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty() }

    private fun launch() =
        ActivityScenario.launch<MainActivity>(
            Intent(ApplicationProvider.getApplicationContext(), MainActivity::class.java)
                .putExtra(FixtureMode.EXTRA, true),
        )

    private fun lenasPatches() =
        app
            .currentGraph()
            .fixtures!!
            .recorded
            .filter { it.key == "PATCH /api/contacts/${ContactFixtures.LENA}" }
            .map { String(it.body) }

    private fun lena() =
        app.currentGraph().let { graph ->
            val connection = (graph.session.state.value as SessionState.SignedIn).connection
            graph
                .contactStore(connection)
                .state.value.book
                .contact(ContactFixtures.LENA)
        }

    @Test
    fun aGroupAddsUndoIsSaidAgainAfterARotationAndTakesTheGroupOff() {
        launch().use { scenario ->
            waitFor("Inboxes")
            compose.waitUntil(30_000) {
                app
                    .currentGraph()
                    .shell.state.value.memory.barAnnounced
            }
            compose.waitForIdle()
            compose.onNodeWithTag(ShellTags.tab(RootArea.Contacts)).performClick()
            waitForTag(ContactsTags.LIST)
            compose.onNodeWithTag(ContactsTags.LIST).performScrollToKey(ContactFixtures.LENA)
            compose.onNodeWithTag(ContactsTags.row(ContactFixtures.LENA)).performClick()
            waitForTag(PersonTags.PAGE)
            compose.onNodeWithTag(PersonTags.MORE).performClick()
            compose.onNodeWithTag(PersonTags.ADD_TO_GROUP).performClick()
            compose.onNodeWithTag(ContactsTags.groupChoice("Work")).performClick()
            waitFor("Added to Work")
            assertTrue(lenasPatches().last().contains("\"Work\""))
            assertTrue("Work" in lena()!!.categories)

            scenario.recreate()
            waitForTag(PersonTags.PAGE)
            waitFor("Added to Work")
            compose.waitForIdle()
            compose.onNodeWithText("Undo").performClick()
            // Later writes to a contact are answered by the fixture run's own memory, so the book says what Undo did.
            compose.waitUntil(30_000) { lena()?.categories == listOf("Family", "Climbing") }
        }
    }

    @Test
    fun aNumberAddedFromAMailKeepsItsUndoThroughARotation() {
        launch().use { scenario ->
            waitFor("Inboxes")
            compose.waitUntil(30_000) {
                app
                    .currentGraph()
                    .shell.state.value.memory.barAnnounced
            }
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
            // The number goes to the contact as the mail wrote it, not as the digits its link dials.
            assertTrue(lenasPatches().last().contains("\"+49 241 123456\""))
            assertTrue(lena()!!.phones.any { it.number == "+49 241 123456" })

            scenario.recreate()
            waitForTag(PersonTags.PAGE)
            waitFor("to Lena Hofmann")
            compose.waitForIdle()
            compose.onNodeWithText("Undo").performClick()
            compose.waitUntil(30_000) { lena()?.phones?.none { it.number == "+49 241 123456" } == true }
        }
    }

    private companion object {
        /** The invitation to the team offsite, a plain-text mail with a phone number. */
        const val INVITE = "00000000-0000-4000-8000-000000007002"
    }
}
