package com.frederikberg.mailverdict.contacts

import android.content.Intent
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.frederikberg.mailverdict.FixtureMode
import com.frederikberg.mailverdict.MailVerdictApp
import com.frederikberg.mailverdict.MainActivity
import com.frederikberg.mailverdict.kit.fixtures.ContactFixtures
import com.frederikberg.mailverdict.mailboxes.MailboxesTags
import com.frederikberg.mailverdict.nav.contactsMailboxesEntry
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Who can reach the contacts screens: nobody using the released app, where the destinations are not
 * mounted and Mailboxes has no way in; a fixture run, through its own row on Mailboxes.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
class ContactsReachTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val app get() = ApplicationProvider.getApplicationContext<MailVerdictApp>()

    @Test
    fun outsideAFixtureRunNoContactsScreenIsReachable() {
        val live = app.graphFor(fixtureMode = false)
        assertFalse("destinations mounted", live.calendarContactsSwitchOn)
        assertNull(contactsMailboxesEntry(live, "Contacts") {})
    }

    @Test
    fun aFixtureRunOpensTheListAndAPersonFromMailboxesAndBackReturns() {
        assertNotNull(contactsMailboxesEntry(app.graphFor(fixtureMode = true), "Contacts") {})
        val intent =
            Intent(ApplicationProvider.getApplicationContext(), MainActivity::class.java)
                .putExtra(FixtureMode.EXTRA, true)
        ActivityScenario.launch<MainActivity>(intent).use { scenario ->
            waitFor(MailboxesTags.LIST)
            compose.waitUntil(10_000) { compose.onAllNodes(hasText("Inboxes")).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithTag(MailboxesTags.LIST).performScrollToKey(MailboxesTags.entry("contacts"))
            compose.onNodeWithTag(MailboxesTags.entry("contacts")).performClick()
            waitFor(ContactsTags.LIST)
            // The app as it runs, every control wired by the routes themselves.
            compose.waitForIdle()
            compose.onRoot().captureRoboImage("build/outputs/roborazzi/contacts-app-list.png")
            compose.onNodeWithTag(ContactsTags.LIST).performScrollToKey(ContactFixtures.LENA)
            compose.onNodeWithTag(ContactsTags.row(ContactFixtures.LENA)).performClick()
            waitFor(PersonTags.PAGE)
            compose.waitUntil(10_000) { compose.onAllNodes(hasText("Lena Hofmann")).fetchSemanticsNodes().isNotEmpty() }
            compose.waitForIdle()
            compose.onRoot().captureRoboImage("build/outputs/roborazzi/contacts-app-person.png")

            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            waitFor(ContactsTags.LIST)
        }
    }

    private fun waitFor(tag: String) =
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty()
        }
}
