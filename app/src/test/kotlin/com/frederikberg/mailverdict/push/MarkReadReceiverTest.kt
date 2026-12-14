package com.frederikberg.mailverdict.push

import android.app.NotificationManager
import androidx.test.core.app.ApplicationProvider
import com.frederikberg.mailverdict.MailVerdictApp
import com.frederikberg.mailverdict.kit.push.PushPayload
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MarkReadReceiverTest {
    private val app = ApplicationProvider.getApplicationContext<MailVerdictApp>()
    private val shown get() = shadowOf(app.getSystemService(NotificationManager::class.java)).allNotifications

    private val messageId = "00000000-0000-4000-8000-000000001001"
    private val alertId = "11111111-1111-1111-1111-111111111111"

    private fun mailAlert() =
        PushPayload(title = "Ada", body = "Lunch?", url = "/?message=$messageId", tag = alertId)

    @Test
    fun aMailNotificationOffersMarkAsReadAndAnyOtherAlertDoesNot() {
        val notifier = PushNotifier(app)
        notifier.show(mailAlert())
        notifier.show(PushPayload(title = "System", body = "Disk", url = "/admin", tag = "other"))

        val (mail, other) = shown.sortedBy { it.extras.getString("android.title") != "Ada" }
        assertEquals(listOf("Mark as read"), mail.actions.map { it.title.toString() })
        assertTrue(other.actions == null)
    }

    @Test
    fun theButtonReadsTheMailAndTakesTheNotificationAway() {
        val graph = app.graphFor(fixtureMode = true)
        val notifier = PushNotifier(app)
        notifier.show(mailAlert())

        shown
            .single()
            .actions
            .single()
            .actionIntent
            .send()

        val deadline = System.currentTimeMillis() + 10_000
        while (shown.isNotEmpty() && System.currentTimeMillis() < deadline) {
            shadowOf(android.os.Looper.getMainLooper()).idle()
            Thread.sleep(20)
        }
        assertTrue(shown.isEmpty())
        assertTrue(graph.fixtures!!.requests.contains("POST /api/messages/$messageId/action"))
        assertTrue(
            graph.fixtures!!
                .recorded
                .last()
                .body
                .decodeToString()
                .contains("mark_read"),
        )
    }
}
