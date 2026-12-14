package com.frederikberg.mailverdict.launch

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.frederikberg.mailverdict.MainActivity
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.kit.compose.MailtoLink
import com.frederikberg.mailverdict.kit.push.PushTarget
import com.frederikberg.mailverdict.push.PushNotifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ExternalLaunchTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    private fun mailto(
        data: String,
        action: String = Intent.ACTION_SENDTO,
    ) = Intent(action, Uri.parse(data))

    private fun linkOf(intent: Intent) =
        MailtoLink.parse(
            (ExternalLaunch.targetOf(intent) as LaunchTarget.Mailto).url,
        )!!

    @Test
    fun aMailtoLinkFromAnotherAppReachesTheComposerWithEveryFieldItNames() {
        val link = linkOf(mailto("mailto:ada@example.com?cc=b@x.test&subject=Hi%20there&body=Line%201"))

        assertEquals(listOf("ada@example.com"), link.to)
        assertEquals(listOf("b@x.test"), link.cc)
        assertEquals("Hi there", link.subject)
        assertEquals("Line 1", link.body)
    }

    @Test
    fun theExtrasABareMailtoCarriesAreNotLost() {
        val intent =
            mailto("mailto:")
                .putExtra(Intent.EXTRA_EMAIL, arrayOf("ada@example.com"))
                .putExtra(Intent.EXTRA_SUBJECT, "Feedback")
                .putExtra(Intent.EXTRA_TEXT, "It works")

        val link = linkOf(intent)

        assertEquals(listOf("ada@example.com"), link.to)
        assertEquals("Feedback", link.subject)
        assertEquals("It works", link.body)
    }

    @Test
    fun aMailtoLinkInABrowserIsViewedTheSameWay() {
        assertNotNull(ExternalLaunch.targetOf(mailto("mailto:ada@example.com", Intent.ACTION_VIEW)))
    }

    @Test
    fun whatIsNotAMailtoLinkOpensNothing() {
        assertNull(ExternalLaunch.targetOf(mailto("https://example.com", Intent.ACTION_VIEW)))
        assertNull(ExternalLaunch.targetOf(mailto("tel:+4912345", Intent.ACTION_SENDTO)))
        assertNull(ExternalLaunch.targetOf(Intent(Intent.ACTION_MAIN)))
        assertNull(ExternalLaunch.targetOf(null))
    }

    @Test
    fun anIntentAndroidReplaysFromRecentsOpensNothingAgain() {
        val replayed = mailto("mailto:ada@example.com").addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)

        assertNull(ExternalLaunch.targetOf(replayed))
    }

    @Test
    fun aNotificationTapStillLeadsToItsMessage() {
        val tap =
            Intent(PushNotifier.ACTION_OPEN).putExtra(PushNotifier.EXTRA_MESSAGE_ID, "m1")

        assertEquals(LaunchTarget.Notification(PushTarget.Message("m1")), ExternalLaunch.targetOf(tap))
    }

    @Test
    fun everyLauncherShortcutLeadsSomewhereAndStartsTheActivity() {
        val parser = context.resources.getXml(R.xml.shortcuts)
        val ns = "http://schemas.android.com/apk/res/android"
        val actions = mutableListOf<String>()
        while (parser.next() != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
            if (parser.eventType != org.xmlpull.v1.XmlPullParser.START_TAG || parser.name != "intent") continue
            assertEquals(context.packageName, parser.getAttributeValue(ns, "targetPackage"))
            assertEquals(MainActivity::class.java.name, parser.getAttributeValue(ns, "targetClass"))
            actions += parser.getAttributeValue(ns, "action")
        }

        assertEquals(3, actions.size)
        actions.forEach { assertNotNull(it, ExternalLaunch.targetOf(Intent(it))) }
    }

    @Test
    fun theIntentATileFiresLeadsToItsTarget() {
        val intent = ExternalLaunch.intentFor(context, ExternalLaunch.ACTION_OPEN_TICKETS)

        assertEquals(LaunchTarget.OpenTickets, ExternalLaunch.targetOf(intent))
        assertEquals(MainActivity::class.java.name, intent.component?.className)
    }
}
