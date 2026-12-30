package com.frederikberg.mailverdict.kit.compose

import com.frederikberg.mailverdict.contract.OutboxResponse
import com.frederikberg.mailverdict.contract.RepeatedSend
import com.frederikberg.mailverdict.kit.api.OutboxCreateResult
import com.frederikberg.mailverdict.kit.net.ApiError
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.ZoneOffset

/** An answer that never arrived, and what the server says when the request is made again. */
class RepeatedSendTest {
    private val backend = FakeComposerBackend()

    @get:Rule
    val folder = TemporaryFolder()
    private val recovery by lazy { FileComposeRecovery(folder.root) }

    private fun TestScope.store(
        kind: ComposeIntent.Kind = ComposeIntent.Kind.New("a1"),
        id: String = "c1",
    ) = ComposerStore(ComposeIntent(kind, id), backend, backgroundScope, recovery, zone = ZoneOffset.UTC)

    private fun ComposerStore.write(text: String) {
        setRecipientText(RecipientField.To, "ada@example.com,")
        setSubject("Train")
        setDocument(ComposeDocument.fromText(text))
    }

    private val body get() =
        backend.submitted
            .last()
            .first.bodyText

    private fun keys() = backend.submitted.map { it.first.idempotencyKey }

    private fun answerWith(change: (OutboxResponse) -> OutboxResponse) {
        backend.answer = {
            OutboxCreateResult.Sent(change((FakeComposerBackend.sent(it) as OutboxCreateResult.Sent).row))
        }
    }

    /** Written, sent, the answer lost, changed, sent again. */
    private suspend fun TestScope.changedAfterALostAnswer(store: ComposerStore = store()): ComposerStore {
        store.load()
        store.write("At nine")
        backend.answer = { throw ApiError.Transport("lost") }
        store.submit(draft = false)
        store.write("At ten")
        return store
    }

    @Test
    fun anEarlierVersionThatWentOutIsNoSuccessAndASecondOneIsAskedAbout() =
        runTest {
            val store = changedAfterALostAnswer()
            answerWith { it.copy(status = "sent", repeated = RepeatedSend.Different) }

            val outcome = store.submit(draft = false)

            assertEquals(
                SubmitOutcome.Failed(
                    "An earlier version of this message was sent, without your latest changes. Your text is kept.",
                ),
                outcome,
            )
            val kept = recovery.read("c1")!!
            assertEquals("At ten", ComposeTextSerializer.text(kept.document).trim())
            assertNotEquals("the next send is a request of its own", keys().last(), kept.sendKey)
            assertNull("no notice of the server's stands for it", kept.outboxId)

            // Gone and opened again, the question is still there, and nothing goes out without it.
            val again = store(ComposeIntent.Kind.Unsent, "c1")
            again.load()
            val before = backend.submitted.size
            assertEquals(SubmitOutcome.Confirm(SubmitOutcome.Question.SecondMessage), again.submit(draft = false))
            assertEquals(before, backend.submitted.size)
            backend.answer = FakeComposerBackend::sent
            assertEquals(SubmitOutcome.Sent, again.submit(draft = false, confirmed = true))
            assertNotEquals(keys()[keys().size - 2], keys().last())
        }

    @Test
    fun aVersionStillOnItsWayIsSaidSo() =
        runTest {
            val store = changedAfterALostAnswer()
            backend.answer = {
                OutboxCreateResult.Pending(
                    FakeComposerBackend
                        .pending(
                            sendAfter = FakeComposerBackend.T,
                        ).copy(repeated = RepeatedSend.Different),
                )
            }

            assertEquals(
                SubmitOutcome.Failed(
                    "An earlier version of this message is on its way, without your latest changes. Your text is kept.",
                ),
                store.submit(draft = false),
            )
        }

    @Test
    fun theSameMailAnsweredAgainIsSent() =
        runTest {
            val store = changedAfterALostAnswer()
            answerWith { it.copy(status = "sent", repeated = RepeatedSend.Same) }

            assertEquals(SubmitOutcome.Sent, store.submit(draft = false))
            assertTrue(recovery.all().isEmpty())
        }

    @Test
    fun aMailTakenBackElsewhereIsKeptAndSentAsANewOneWithoutAQuestion() =
        runTest {
            val takenBack =
                "Not sent: this message was taken back before it went out. Your text is kept."
            val answers =
                listOf<() -> Unit>(
                    {
                        backend.answer = {
                            OutboxCreateResult.Pending(
                                FakeComposerBackend
                                    .pending(sendAfter = FakeComposerBackend.T)
                                    .copy(cancelledAt = FakeComposerBackend.T, repeated = RepeatedSend.Different),
                            )
                        }
                    },
                    // The same, once the server has emptied the row.
                    {
                        backend.answer = {
                            throw ApiError.Detail("This message was taken back and its content is gone.", 409)
                        }
                    },
                )
            for ((index, answer) in answers.withIndex()) {
                val store = changedAfterALostAnswer(store(id = "t$index"))
                answer()

                assertEquals(SubmitOutcome.Failed(takenBack), store.submit(draft = false))
                assertEquals("At ten", ComposeTextSerializer.text(recovery.read("t$index")!!.document).trim())

                backend.answer = FakeComposerBackend::sent
                assertEquals(SubmitOutcome.Sent, store.submit(draft = false))
                assertNotEquals(keys()[keys().size - 2], keys().last())
            }
        }

    @Test
    fun anEarlierDraftIsNoSuccessAndLeavingStaysWithTheText() =
        runTest {
            val store = store()
            store.load()
            store.write("At ten")
            answerWith { it.copy(repeated = RepeatedSend.Different) }

            val outcome = store.leave()

            assertEquals(
                LeaveOutcome.Stay(
                    "An earlier version was saved as a draft, without your latest changes. " +
                        "Your text is kept. Save it once more.",
                ),
                outcome,
            )
            backend.answer = FakeComposerBackend::sent
            assertEquals(SubmitOutcome.DraftSaved, store.submit(draft = true))
            assertNotEquals(keys()[0], keys()[1])
        }

    /** The earlier version went out and took the draft with it. */
    @Test
    fun aDraftThatIsGoneIsNotInTheWay() =
        runTest {
            backend.messages["d1"] = FakeComposerBackend.message("d1", draft = true)
            val store = store(ComposeIntent.Kind.Draft("d1"))
            store.load()
            backend.answer = {
                if (it.replacesMessageId != null) throw ApiError.Detail("Message not found", 404)
                FakeComposerBackend.sent(it)
            }

            assertEquals(SubmitOutcome.Sent, store.submit(draft = false))
            assertEquals(listOf("d1", null), backend.submitted.map { it.first.replacesMessageId })
        }

    /** A draft would lose the key, and with it the server's word that this went out already. */
    @Test
    fun leavingAMailWhoseAnswerWasLostKeepsItOnThePhone() =
        runTest {
            val store = changedAfterALostAnswer()
            val before = backend.submitted.size

            assertEquals(LeaveOutcome.Close(ComposerStore.KEPT_ON_PHONE), store.leave())
            assertEquals(before, backend.submitted.size)
            assertEquals(keys().last(), recovery.read("c1")!!.sendKey)
        }

    @Test
    fun leavingAMailWhoseEarlierVersionWentOutKeepsItOnThePhone() =
        runTest {
            val store = changedAfterALostAnswer()
            answerWith { it.copy(repeated = RepeatedSend.Different) }
            store.submit(draft = false)
            val before = backend.submitted.size

            assertEquals(LeaveOutcome.Close(ComposerStore.KEPT_ON_PHONE), store.leave())
            assertEquals(before, backend.submitted.size)
            assertEquals(true, body?.contains("At ten"))
        }
}
