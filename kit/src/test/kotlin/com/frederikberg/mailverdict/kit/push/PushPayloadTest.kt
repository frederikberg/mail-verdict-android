package com.frederikberg.mailverdict.kit.push

import com.frederikberg.mailverdict.contract.PushChannel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class PushPayloadTest {
    private fun parse(json: String) = PushPayload.parse(json.toByteArray())

    @Test
    fun aMailAlertNamesItsMessageAndIsTheMailChannel() {
        val payload =
            parse(
                """{"title":"Ada","body":"Invoice","url":"/?message=7f3c1e0a-0000-4000-8000-000000000001","tag":"alert-1"}""",
            )
        assertEquals("7f3c1e0a-0000-4000-8000-000000000001", payload.messageId)
        assertEquals(PushChannel.Mail, payload.channel)
        assertEquals(PushTarget.Message("7f3c1e0a-0000-4000-8000-000000000001"), payload.target)
        assertEquals("alert-1", payload.tag)
    }

    @Test
    fun anAlertWithoutAMessageIsTheSystemChannelAndOpensTheAlertList() {
        val payload = parse("""{"title":"Send stuck","body":"x","url":null,"tag":"a"}""")
        assertNull(payload.messageId)
        assertEquals(PushChannel.System, payload.channel)
        assertEquals(PushTarget.Alerts, payload.target)
    }

    @Test
    fun aWaitingChatAlertNamesItsChatIsTheSystemChannelAndOpensTheChat() {
        val payload =
            parse(
                """{"title":"Waiting for your answer: Loose ends","body":"Send it?","url":"/assistant?chat=c-1","tag":"a"}""",
            )
        assertEquals("c-1", payload.chatId)
        assertNull(payload.messageId)
        assertEquals(PushChannel.System, payload.channel)
        assertEquals(PushTarget.Chat("c-1"), payload.target)
        assertNull(PushPayload.chatIdOf("/settings?chat=c-1"))
        assertNull(PushPayload.chatIdOf("/assistant"))
    }

    @Test
    fun theMessageIdIsFoundAmongOtherQueryParameters() {
        assertEquals("abc", PushPayload.messageIdOf("/?folder=f&message=abc&x=1"))
        assertNull(PushPayload.messageIdOf("/?message="))
        assertNull(PushPayload.messageIdOf("/inbox"))
        assertNull(PushPayload.messageIdOf("not a uri with spaces"))
        assertNull(PushPayload.messageIdOf(null))
    }

    @Test
    fun contentThatIsNotTheExpectedJsonStillBecomesANotification() {
        val payload = parse("plain text, not json")
        assertNull(payload.title)
        assertEquals(PushTarget.Alerts, payload.target)
        assertEquals(PushTarget.Alerts, parse("""{"title":[1]}""").target)
        assertEquals("T", parse("""{"title":"T","extra":1}""").title)
    }

    private class RecordingShown : ShownNotifications {
        val cancelled = mutableListOf<String>()

        override fun shownTags(): List<String> = emptyList()

        override fun cancel(alertId: String) {
            cancelled += alertId
        }
    }

    @Test
    fun aReadSyncWithdrawsWhatItNamesAndShowsNothing() {
        val shown = RecordingShown()
        val raised = mutableListOf<PushPayload>()

        parse("""{"type":"read-sync","resolved":["alert-1","alert-2"]}""").deliverTo(shown, raised::add)

        assertEquals(listOf("alert-1", "alert-2"), shown.cancelled)
        assertEquals(emptyList<PushPayload>(), raised)
    }

    @Test
    fun anOrdinaryMessageIsShownAndWithdrawsNothing() {
        val shown = RecordingShown()
        val raised = mutableListOf<PushPayload>()

        parse("""{"title":"Ada","tag":"alert-1"}""").deliverTo(shown, raised::add)

        assertEquals(listOf("Ada"), raised.map { it.title })
        assertEquals(emptyList<String>(), shown.cancelled)
    }

    /** A tap leads where the alert's link says; a link the app does not know opens the alert list. */
    @Test
    fun aLinkWithoutAMessageLeadsToItsPage() {
        fun target(
            kind: String,
            url: String,
        ) = parse("""{"title":"x","body":"y","kind":"$kind","url":"$url","tag":"a"}""").target

        assertEquals(
            PushTarget.CalendarDay(LocalDate.of(2027, 1, 4)),
            target("calendar_refused", "/calendar?view=day&date=2027-01-04"),
        )
        assertEquals(PushTarget.CalendarDay(null), target("calendar_waiting", "/calendar"))
        assertEquals(PushTarget.Contacts, target("calendar_refused", "/contacts"))
        assertEquals(PushTarget.Accounts, target("calendar_waiting", "/settings/accounts"))
        assertEquals(PushTarget.Mailboxes, target("mail_summary", "/"))
        assertEquals(PushTarget.Alerts, target("something_new", "/somewhere/else?x=1"))
        assertEquals(PushTarget.Alerts, target("something_new", "not a url at all %"))
    }
}
