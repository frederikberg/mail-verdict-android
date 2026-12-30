package com.frederikberg.mailverdict.kit.compose

import com.frederikberg.mailverdict.kit.net.ApiError
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.ZoneOffset

/** A mail that was begun leaves the phone only by being sent, saved as a draft, or thrown away on purpose. */
@OptIn(ExperimentalCoroutinesApi::class)
class UnsentMailTest {
    @get:Rule
    val folder = TemporaryFolder()
    private val backend = FakeComposerBackend().apply { messages["m1"] = FakeComposerBackend.message("m1") }
    private val recovery by lazy { FileComposeRecovery(folder.root) }

    private suspend fun TestScope.open(
        kind: ComposeIntent.Kind,
        id: String = ComposeIntent(kind).id,
    ) = ComposerStore(ComposeIntent(kind, id), backend, backgroundScope, recovery, null, ZoneOffset.UTC)
        .also { it.load() }

    private fun ComposerStore.write(text: String) = setDocument(ComposeDocument.fromText(text))

    private val ComposerStore.text get() = ComposeTextSerializer.text(state.value.document)

    /** The app ends while [text] is being written. */
    private suspend fun TestScope.cutOff(
        kind: ComposeIntent.Kind,
        text: String,
    ) = open(kind).also {
        it.write(text)
        it.saveRecoverySnapshot()
    }

    private fun kept() = recovery.all().map { it.preview }

    @Test
    fun openingClosingOrWritingAnotherMailLeavesTheKeptOne() =
        runTest {
            cutOff(ComposeIntent.Kind.New("a1"), "A long letter")

            open(ComposeIntent.Kind.New("a1")).leave()
            open(ComposeIntent.Kind.Forward("m1")).leave()
            assertEquals(listOf("A long letter"), kept())

            val other = open(ComposeIntent.Kind.New("a1"))
            other.write("Something else")
            other.saveRecoverySnapshot()
            assertEquals(setOf("A long letter", "Something else"), kept().toSet())

            other.discard()
            assertEquals(listOf("A long letter"), kept())
        }

    @Test
    fun aReplyBegunEarlierIsThereAgainAndLookingAtTheMailInBetweenDoesNotDropIt() =
        runTest {
            cutOff(ComposeIntent.Kind.Reply("m1"), "Half a reply")

            val again = open(ComposeIntent.Kind.Reply("m1"))
            assertEquals("Half a reply", again.text)
            assertTrue(again.state.value.kept is KeptNotice.Back)
            assertTrue("it exists nowhere but here", again.state.value.isDirty)
            assertEquals("Reply to Ada", recovery.all().single().title)

            again.startAnew()
            assertEquals("", again.text)
            assertEquals(listOf("ada@example.com"), again.state.value.recipients(RecipientField.To))
            again.leave()
            assertEquals(listOf("Half a reply"), kept())
        }

    @Test
    fun anotherWayOfAnsweringTheSameMailOffersTheKeptOneAndKeepsBothTexts() =
        runTest {
            cutOff(ComposeIntent.Kind.Reply("m1"), "Half a reply")
            val toAll = open(ComposeIntent.Kind.ReplyAll("m1"))
            assertTrue(toAll.state.value.kept is KeptNotice.Offered)
            toAll.write("To everybody")
            toAll.restoreOffered()
            assertEquals("Half a reply", toAll.text)
            assertEquals(setOf("Half a reply", "To everybody"), kept().toSet())
        }

    @Test
    fun aKeptMailOpenedByNameIsSentOnceAndLeaves() =
        runTest {
            val first = cutOff(ComposeIntent.Kind.Reply("m1"), "Half a reply")
            backend.answer = { throw ApiError.Transport("lost") }
            assertTrue(first.submit(draft = false) is SubmitOutcome.Failed)

            backend.answer = { FakeComposerBackend.sent(it) }
            val opened = open(ComposeIntent.Kind.Unsent, recovery.all().single().id)
            assertEquals("Half a reply", opened.text)
            assertEquals(SubmitOutcome.Sent, opened.submit(draft = false))
            assertTrue(kept().isEmpty())
            val requests = backend.submitted.map { it.first }
            assertEquals("the first may have arrived after all", 1, requests.map { it.idempotencyKey }.distinct().size)
            assertEquals("<m1@example.com>", requests.last().inReplyTo)
        }

    @Test
    fun leavingWithoutAConnectionKeepsTheMailOnThePhone() =
        runTest {
            val store = open(ComposeIntent.Kind.New("a1"))
            store.write("Written on a train")
            store.setRecipientText(RecipientField.To, "jonas")
            backend.offline = true
            assertEquals(LeaveOutcome.Close(ComposerStore.KEPT_ON_PHONE), store.leave())
            val mail = recovery.all().single()
            assertEquals("Message to jonas", mail.title)
            assertNull("the person chose it, so it is no news", UnsentMailStore(recovery).takeNews())
        }

    @Test
    fun aReplyWrittenWithoutAConnectionGoesOutWithItsQuoteAndFromItsOwnAddress() =
        runTest {
            open(ComposeIntent.Kind.New("a2")).leave()
            backend.offline = true
            val store = open(ComposeIntent.Kind.Reply("m1"))
            assertTrue(store.state.value.owesQuote)
            store.write("From the train")
            assertTrue(store.submit(draft = false) is SubmitOutcome.Failed)
            assertEquals("From the train", store.text)

            backend.offline = false
            assertEquals(SubmitOutcome.Sent, store.submit(draft = false))
            val request = backend.submitted.last().first
            assertEquals("i2", request.identityId)
            assertTrue(request.bodyHtml!!.contains("Which one?"))
        }

    /** Undo after Send, then straight out of the composer: what was pulled back is as safe as what is typed. */
    @Test
    fun aSendTakenBackIsOnThePhoneAtOnceAndKeptOnLeaving() =
        runTest {
            val row = FakeComposerBackend.pending(sendAfter = "2026-11-14T09:00:10Z")
            val intent = ComposeIntent(ComposeIntent.Kind.UndoRestore("p1"))
            val restored = UndoRestoration(row.copy(bodyHtml = "<p>Taken back</p>"), emptyList(), emptyList())
            val store = ComposerStore(intent, backend, backgroundScope, recovery, restored, ZoneOffset.UTC)
            store.load()
            assertEquals(listOf("Taken back"), kept())
            backend.offline = true
            assertEquals(LeaveOutcome.Close(ComposerStore.KEPT_ON_PHONE), store.leave())
            assertEquals(listOf("Taken back"), kept())
        }

    /** The answer to the first save was lost, so the server may already hold that text under the same key. */
    @Test
    fun aDraftChangedAfterAFailedSaveIsNotAnsweredWithTheOldText() =
        runTest {
            val store = open(ComposeIntent.Kind.New("a1"))
            store.setSubject("One")
            backend.answer = { throw ApiError.Detail("busy", 500) }
            store.submit(draft = true)
            store.setSubject("Two")
            store.submit(draft = true)
            assertEquals(
                2,
                backend.submitted
                    .map { it.first.idempotencyKey }
                    .distinct()
                    .size,
            )
        }

    @Test
    fun whatWasCutOffIsSaidOnceAndStaysListed() =
        runTest {
            cutOff(ComposeIntent.Kind.Reply("m1"), "Half a reply")
            val unsent = UnsentMailStore(recovery)
            assertEquals("Not sent: Reply to Ada", unsent.takeNews()?.message)
            assertNull(unsent.takeNews())
            assertEquals(1, unsent.mails.value.size)
        }

    @Test
    fun aMailBelongsToThePersonWhoWroteItAcrossAMailboxStartedOver() {
        val folders = UnsentMailFolders(folder.root)

        fun write(
            userId: String,
            subject: String,
        ) = folders
            .store(userId)
            .write(
                "mail-$subject",
                RecoveryContent(to = emptyList(), subject = subject, document = ComposeDocument.EMPTY),
            )

        folders.recognise("bob", "bob@example.com")
        write("bob", "Bob's")
        folders.recognise("ann", "ann@example.com")
        assertTrue(folders.store("ann").all().isEmpty())

        folders.recognise("bob-2", "Bob@example.com")
        assertEquals(listOf("Bob's"), folders.store("bob-2").all().map { it.subject })
        assertEquals(listOf("Bob's"), folders.store(null).all().map { it.subject })
        assertTrue(folders.store("ann").all().isEmpty())
    }
}
