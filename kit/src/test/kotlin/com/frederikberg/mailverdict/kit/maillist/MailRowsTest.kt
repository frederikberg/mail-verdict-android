package com.frederikberg.mailverdict.kit.maillist

import com.frederikberg.mailverdict.contract.AddressList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId
import java.util.TimeZone

class MailRowsTest {
    private val factory = MailRowFactory(ZoneId.of("UTC")) { Instant.parse("2026-11-14T12:00:00Z") }

    @Test
    fun aRowCarriesWhatTheViewDrawsAndNothingTheViewMustCompute() {
        val row =
            factory.make(
                message(7, seen = false, subject = "  Quarterly\n  numbers ", snippet = "Hello\n\nthere"),
            )
        assertEquals("Sender 7", row.sender)
        assertEquals("Quarterly numbers", row.subject)
        assertEquals("Hello there", row.snippet)
        assertTrue(row.isUnread)
        assertEquals(1, row.threadCount)
    }

    /** The phone's zone changes under a running app, in a train across a border. */
    @Test
    fun aRowTellsTheTimeOfWhereThePhoneIsNow() {
        val before = TimeZone.getDefault()
        try {
            val factory = MailRowFactory { Instant.parse("2026-11-14T12:00:00Z") }
            TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
            val today = message(1, receivedAt = "2026-11-14T08:00:00+00:00")
            val there = factory.make(today).date
            TimeZone.setDefault(TimeZone.getTimeZone("Asia/Kolkata"))
            assertNotEquals(there, factory.make(today).date)
        } finally {
            TimeZone.setDefault(before)
        }
    }

    @Test
    fun aMissingSubjectIsSaidSo() = assertEquals("(no subject)", factory.make(message(1, subject = null)).subject)

    @Test
    fun aHugeTextIsCutBeforeLayoutAndSaysSo() {
        val row =
            factory.make(
                message(1, subject = "S".repeat(20_000), snippet = "x ".repeat(20_000), from = "F".repeat(5_000)),
            )
        assertEquals(MailRowFactory.SUBJECT_MAX, row.subject.length)
        assertTrue(row.subject.endsWith("…"))
        assertTrue(row.snippet.length <= MailRowFactory.SNIPPET_MAX && row.snippet.endsWith("…"))
        assertTrue(row.sender.length <= MailRowFactory.SENDER_MAX)
    }

    @Test
    fun aTextWithinTheBoundIsLeftAlone() {
        val subject = "s".repeat(MailRowFactory.SUBJECT_MAX)
        assertEquals(subject, factory.make(message(1, subject = subject)).subject)
    }

    @Test
    fun aSentFolderShowsWhoTheMailWentTo() {
        val row = factory.make(message(1), showRecipients = true)
        assertEquals("To: me@example.com", row.sender)
    }

    /** The server's name where it has one, the address otherwise; the number is the whole conversation's. */
    @Test
    fun aSentRowNamesItsRecipientsAndCountsTheWholeConversation() {
        val sent =
            message(1).copy(
                toAddrs = AddressList(listOf("ada@example.com", "bo@example.com")),
                toNames = listOf("Ada Lovelace", null),
                threadCount = 1,
                conversationCount = 3,
            )
        val row = factory.make(sent, showRecipients = true)
        assertEquals("To: Ada Lovelace, bo@example.com", row.sender)
        assertEquals("Ada Lovelace", row.avatarName)
        assertEquals(3, row.conversationCount)
        assertEquals(1, row.threadCount)
    }

    @Test
    fun theAvatarIsThePersonTheRowNames() {
        val sent = factory.make(message(1, from = "Ada Lovelace <Ada@Example.COM>"), showRecipients = true)
        assertEquals("To: me@example.com", sent.sender)
        assertEquals("me", sent.avatarName)
        val received = factory.make(message(1, from = "Ada Lovelace <Ada@Example.COM>"))
        assertEquals("Ada Lovelace", received.avatarName)
        assertEquals("ada@example.com", received.avatarEmail)
        assertEquals("ada@example.com", received.avatarIdentity)
    }

    @Test
    fun anAvatarsKeysAreBoundedLikeTheTextBesideThem() {
        val row = factory.make(message(1, from = "F".repeat(5_000) + " <" + "e".repeat(5_000) + ">"))
        assertTrue(row.avatarName.length <= MailRowFactory.SENDER_MAX)
        assertTrue(row.avatarEmail.length <= MailRowFactory.ADDRESS_MAX)
    }

    @Test
    fun anAccountEmojiIsCarriedOnlyWhenTheListAsksForIt() {
        assertEquals("🏠", factory.make(message(1), accountEmoji = "🏠").accountEmoji)
        assertEquals(null, factory.make(message(1)).accountEmoji)
    }

    @Test
    fun pagingLoadsTwoScreensBeforeEitherEdgeAndNeverAtIt() {
        // Ten rows on a screen, 200 loaded.
        assertEquals(
            PagingNeeds(older = false, newer = false),
            PagingNeeds.of(firstVisible = 90, lastVisible = 99, visibleCount = 10, total = 200),
        )
        assertEquals(
            PagingNeeds(older = true, newer = false),
            PagingNeeds.of(firstVisible = 171, lastVisible = 180, visibleCount = 10, total = 200),
        )
        assertEquals(
            PagingNeeds(older = false, newer = true),
            PagingNeeds.of(firstVisible = 19, lastVisible = 28, visibleCount = 10, total = 200),
        )
        assertEquals(PagingNeeds(older = false, newer = false), PagingNeeds.of(0, -1, 0, 0))
    }
}
