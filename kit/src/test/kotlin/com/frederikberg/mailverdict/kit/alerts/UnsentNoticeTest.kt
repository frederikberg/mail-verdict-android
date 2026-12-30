package com.frederikberg.mailverdict.kit.alerts

import com.frederikberg.mailverdict.contract.NotificationResponse
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UnsentNoticeTest {
    private fun entry(
        id: Int,
        action: String = "send",
        outboxId: String? = "o$id",
        headline: String? = null,
        errorClass: String? = null,
    ) = NotificationResponse(
        id,
        "a1",
        action,
        outboxId = outboxId,
        error = "refused",
        errorClass = errorClass,
        headline = headline,
        detail = Json.parseToJsonElement("""{"subject":"Lunch","to":["anna@example.org"]}""").jsonObject,
        createdAt = "2026-12-01T00:00:00Z",
    )

    @Test
    fun aMailThatMayHaveGoneOutIsNeverCalledUnsent() {
        val (failed, unsure) =
            UnsentNotice.of(
                listOf(entry(1), entry(2, headline = "May have been sent"), entry(3, action = "move", outboxId = null)),
            )
        assertEquals("“Lunch” to anna@example.org was not sent: refused.", failed.text)
        assertTrue(failed.pointsToAccounts)
        assertEquals(
            "“Lunch” to anna@example.org may have been sent. Check with the recipient before sending it again.",
            unsure.text,
        )
        assertFalse(unsure.pointsToAccounts)
    }

    @Test
    fun aRefusalOfTheMessageItselfDoesNotSendAnybodyToTheAccountSettings() {
        val notice = UnsentNotice.of(listOf(entry(1, errorClass = "server_refused"))).single()
        assertFalse(notice.pointsToAccounts)
    }
}
