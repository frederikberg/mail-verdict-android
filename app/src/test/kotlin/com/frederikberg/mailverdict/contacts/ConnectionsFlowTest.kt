package com.frederikberg.mailverdict.contacts

import android.content.Intent
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import androidx.test.core.app.ApplicationProvider
import com.frederikberg.mailverdict.AppGraph
import com.frederikberg.mailverdict.MailVerdictApp
import com.frederikberg.mailverdict.calendar.EventPageTags
import com.frederikberg.mailverdict.compose.ComposeTags
import com.frederikberg.mailverdict.kit.actions.UiAction
import com.frederikberg.mailverdict.kit.compose.RecipientField
import com.frederikberg.mailverdict.kit.fixtures.ContactFixtures
import com.frederikberg.mailverdict.kit.fixtures.ReaderFixtures
import com.frederikberg.mailverdict.kit.session.Connection
import com.frederikberg.mailverdict.kit.session.SessionState
import com.frederikberg.mailverdict.kit.shell.RootArea
import com.frederikberg.mailverdict.launch.AreaShortcuts
import com.frederikberg.mailverdict.launch.ExternalLaunch
import com.frederikberg.mailverdict.launch.LaunchTarget
import com.frederikberg.mailverdict.mailboxes.MailboxesTags
import com.frederikberg.mailverdict.nav.AppNavigation
import com.frederikberg.mailverdict.reader.AddressRole
import com.frederikberg.mailverdict.reader.InvitationTags
import com.frederikberg.mailverdict.reader.ReaderLinkMenuTags
import com.frederikberg.mailverdict.reader.ReaderTags
import com.frederikberg.mailverdict.search.SearchTags
import com.frederikberg.mailverdict.shell.ShellTags
import com.frederikberg.mailverdict.ui.clickOnText
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The ways from mail to people and back, through the whole app on canned data. With the calendar and contacts
 * switch on: a sender and a number in a mail, an invitation's event, a recipient in the composer, a person's mail
 * and events, and the New contact shortcut. With it off: every one of those mail screens exactly as before.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
class ConnectionsFlowTest {
    @get:Rule
    val compose = createComposeRule()

    private val app get() = ApplicationProvider.getApplicationContext<MailVerdictApp>()
    private lateinit var nav: NavHostController

    private fun start(switchOn: Boolean): AppGraph {
        val graph = AppGraph.create(app, fixtureMode = true, calendarContactsSwitch = switchOn)
        compose.waitUntil(10_000) { graph.session.state.value is SessionState.SignedIn }
        val connection: Connection = (graph.session.state.value as SessionState.SignedIn).connection
        compose.setContent {
            nav = rememberNavController()
            ContactsLook(dark = false, large = false) { AppNavigation(graph, connection, "test", onSignOut = {}, nav) }
        }
        waitFor("Inboxes")
        if (switchOn) {
            // The first Mailboxes with the bar says where Calendar and Contacts went; taps wait until it is there.
            compose.waitUntil(30_000) { graph.shell.state.value.memory.barAnnounced }
            compose.waitForIdle()
        }
        return graph
    }

    private fun waitFor(
        text: String,
        substring: Boolean = false,
    ) = compose.waitUntil(30_000) {
        compose.onAllNodes(hasText(text, substring = substring)).fetchSemanticsNodes().isNotEmpty()
    }

    private fun waitForTag(tag: String) =
        compose.waitUntil(30_000) { compose.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty() }

    private fun back() = compose.runOnUiThread { nav.popBackStack() }

    private fun openAdasMail() {
        compose.onNodeWithText("Archive").performClick()
        waitFor("Quarterly planning")
        compose.onNodeWithText("Ada Lovelace").performClick()
        waitForTag(ReaderTags.answer(UiAction.Reply, OPENED))
    }

    private fun openTheInvitation() {
        compose
            .onNodeWithTag(MailboxesTags.LIST)
            .performScrollToNode(hasTestTag(MailboxesTags.folder(ReaderFixtures.RECEIPTS)))
        compose.onNodeWithTag(MailboxesTags.folder(ReaderFixtures.RECEIPTS)).performClick()
        waitFor("Invitation: Team offsite")
        compose.onNodeWithText("Invitation: Team offsite").performClick()
        waitFor("+49 241 123456", substring = true)
    }

    @Test
    fun aSenderOpensTheirPageOverTheMailAndBackReturnsToIt() {
        start(switchOn = true)
        openAdasMail()
        compose.onNodeWithTag(ReaderTags.address(AddressRole.From, OPENED)).performClick()
        waitForTag(ReaderLinkMenuTags.SHOW_PERSON)
        compose.onNodeWithText("Show Ada Lovelace").assertExists()
        compose.onNodeWithTag(ReaderLinkMenuTags.COPY_ALL).assertDoesNotExist()
        compose.waitForIdle()
        captureScreenRoboImage("build/outputs/roborazzi/connections-x1-4.png")

        compose.onNodeWithTag(ReaderLinkMenuTags.SHOW_PERSON).performClick()
        waitForTag(PersonTags.PAGE)
        waitFor("Analytical Engines Ltd", substring = true)

        back()
        waitForTag(ReaderTags.address(AddressRole.From, OPENED))
    }

    @Test
    fun aRecipientOffersCopyingEveryRecipient() {
        start(switchOn = true)
        openAdasMail()
        compose.onNodeWithTag(ReaderTags.recipients(OPENED), useUnmergedTree = true).clickOnText("Alex")
        waitForTag(ReaderLinkMenuTags.COPY_ALL)
        compose.onNodeWithTag(ReaderLinkMenuTags.NEW_MESSAGE).assertExists()
    }

    @Test
    fun aNumberInAMailOffersCallMessageAndAddingItToAContact() {
        start(switchOn = true)
        openTheInvitation()
        compose.onNodeWithTag(ReaderTags.body(INVITE)).clickOnText("+49 241 123456")
        waitForTag(ReaderLinkMenuTags.ADD_TO_A_CONTACT)
        compose.onNodeWithTag(ReaderLinkMenuTags.CALL).assertExists()
        compose.onNodeWithTag(ReaderLinkMenuTags.MESSAGE).assertExists()
        compose.waitForIdle()
        captureScreenRoboImage("build/outputs/roborazzi/connections-x1-call.png")
    }

    @Test
    fun anInvitationsEventDetailsOpenTheEventsPage() {
        start(switchOn = true)
        openTheInvitation()
        compose.onNodeWithTag(InvitationTags.DETAILS).performScrollTo().performClick()
        waitForTag(EventPageTags.SCREEN)
        back()
        waitForTag(InvitationTags.DETAILS)
    }

    @Test
    fun aRecipientInTheComposerShowsTheirPageAndTheMessageWaitsUnderIt() {
        start(switchOn = true)
        openAdasMail()
        compose.onNodeWithTag(ReaderTags.answer(UiAction.Reply, OPENED)).performScrollTo().performClick()
        val chip = ComposeTags.chip(RecipientField.To, "ada@example.com")
        waitForTag(chip)
        compose.onNodeWithTag(chip).performTouchInput { longClick() }
        waitForTag(ComposeTags.CHIP_SHOW_PERSON)
        compose.onNodeWithTag(ComposeTags.CHIP_SHOW_PERSON).performClick()
        waitForTag(PersonTags.PAGE)
        // Over the composer the page shows and hands off; it starts no second message.
        compose.onNodeWithTag(PersonTags.action("mail")).assertIsNotEnabled()

        back()
        waitForTag(chip)
        waitFor("Re: Quarterly planning")
    }

    @Test
    fun aPersonsPageListsTheirEventsAndMailAndEachOpens() {
        start(switchOn = true)
        waitForTag(ShellTags.tab(RootArea.Contacts))
        compose.onNodeWithTag(ShellTags.tab(RootArea.Contacts)).performClick()
        waitForTag(ContactsTags.LIST)
        compose.onNodeWithTag(ContactsTags.LIST).performScrollToKey(ContactFixtures.LENA)
        compose.onNodeWithTag(ContactsTags.row(ContactFixtures.LENA)).performClick()
        waitForTag(PersonTags.PAGE)
        waitFor("Lunch with Lena")
        compose.onNodeWithText("Book club").assertDoesNotExist()
        compose.onNodeWithText("Lunch with Lena").performScrollTo()
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/connections-k2-2.png")

        compose.onNodeWithText("Lunch with Lena").performClick()
        waitForTag(EventPageTags.SCREEN)
        waitFor("Pizzeria Roma", substring = true)
        back()

        waitForTag(PersonTags.ALL_MAIL)
        compose.onNodeWithTag(PersonTags.ALL_MAIL).performScrollTo().performClick()
        waitForTag(SearchTags.FIELD)
        waitFor("lena@example.com")
    }

    @Test
    fun theNewContactShortcutOpensTheFormInContacts() {
        val graph = start(switchOn = true)
        compose.runOnUiThread { graph.deepLinks.offer(LaunchTarget.NewContact) }
        waitForTag(ContactEditorTags.FORM)
        assertEquals(LaunchTarget.NewContact, ExternalLaunch.targetOf(Intent(ExternalLaunch.ACTION_NEW_CONTACT)))
        AreaShortcuts.publish(app, graph.connections.areasOn)
        assertEquals(listOf(AreaShortcuts.NEW_CONTACT), ShortcutManagerCompat.getDynamicShortcuts(app).map { it.id })
    }

    /** With the switch off every mail screen these connections touch is the mail app it was. */
    @Test
    fun withTheSwitchOffTheMailScreensLeadNowhereNew() {
        val graph = start(switchOn = false)
        assertFalse(graph.connections.areasOn)
        AreaShortcuts.publish(app, graph.connections.areasOn)
        assertTrue(ShortcutManagerCompat.getDynamicShortcuts(app).isEmpty())
        compose.runOnUiThread { graph.deepLinks.offer(LaunchTarget.NewContact) }
        compose.waitForIdle()
        assertEquals(listOf("Mailboxes"), stack())

        openAdasMail()
        compose.onNodeWithTag(ReaderTags.address(AddressRole.From, OPENED)).assertDoesNotExist()
        compose.onNodeWithTag(ReaderTags.recipients(OPENED)).assertDoesNotExist()
        compose.onNodeWithTag(ReaderTags.MENU).performClick()
        compose.onNodeWithTag(ReaderTags.ADD_TO_CONTACTS).assertDoesNotExist()
        compose.onNodeWithTag(ReaderTags.MENU).performClick()

        compose.onNodeWithTag(ReaderTags.answer(UiAction.Reply, OPENED)).performScrollTo().performClick()
        val chip = ComposeTags.chip(RecipientField.To, "ada@example.com")
        waitForTag(chip)
        compose.onNodeWithTag(chip).performTouchInput { longClick() }
        waitForTag(ComposeTags.CHIP_COPY)
        compose.onNodeWithTag(ComposeTags.CHIP_SHOW_PERSON).assertDoesNotExist()
    }

    @Test
    fun withTheSwitchOffANumberOpensNoMenuAndAnInvitationKeepsItsSheet() {
        start(switchOn = false)
        openTheInvitation()
        compose.onNodeWithTag(ReaderTags.body(INVITE)).clickOnText("+49 241 123456")
        compose.waitForIdle()
        compose.onNodeWithTag(ReaderLinkMenuTags.MENU).assertDoesNotExist()
        compose.onNodeWithTag(InvitationTags.DETAILS).performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithTag(EventPageTags.SCREEN).assertDoesNotExist()
    }

    private fun stack(): List<String> =
        nav.currentBackStack.value.mapNotNull {
            it.destination.route
                ?.substringBefore('?')
                ?.substringBefore('/')
                ?.substringAfterLast('.')
        }

    private companion object {
        const val OPENED = "00000000-0000-4000-8000-000000001001"

        /** The invitation to the team offsite, a plain-text mail with a phone number. */
        const val INVITE = "00000000-0000-4000-8000-000000007002"
    }
}
