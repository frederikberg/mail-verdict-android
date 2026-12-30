package com.frederikberg.mailverdict.kit.share

import com.frederikberg.mailverdict.contract.AccountResponse
import com.frederikberg.mailverdict.contract.OutboxCreateRequest
import com.frederikberg.mailverdict.contract.OutboxResponse
import com.frederikberg.mailverdict.contract.RepeatedSend
import com.frederikberg.mailverdict.kit.api.OutboxCreateResult
import com.frederikberg.mailverdict.kit.api.OutboxUpload
import com.frederikberg.mailverdict.kit.compose.FakeComposerBackend
import com.frederikberg.mailverdict.kit.net.ApiError
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Scripted server for the share screen: records what reached it and fails on demand. */
private class StubShareBackend : ShareBackend {
    var accounts: List<AccountResponse> = emptyList()
    val orderErrors = mutableMapOf<String, Exception>()
    var draftError: Exception? = null
    var draftAnswer: (OutboxCreateRequest) -> OutboxCreateResult = FakeComposerBackend::sent
    val orderUploads = mutableListOf<String>()
    val drafts = mutableListOf<Pair<OutboxCreateRequest, List<OutboxUpload>>>()

    /** The idempotency key of every draft attempt, failed ones included. */
    val draftKeys = mutableListOf<String?>()

    override suspend fun accounts() = accounts

    override suspend fun addToOrders(file: ShareFile) {
        orderErrors[file.filename]?.let { throw it }
        orderUploads += file.filename
    }

    override suspend fun saveDraft(
        request: OutboxCreateRequest,
        uploads: List<OutboxUpload>,
    ): OutboxCreateResult {
        draftKeys += request.idempotencyKey
        draftError?.let { throw it }
        drafts += request to uploads
        return draftAnswer(request)
    }
}

private class Prefs(
    var mark: Boolean = false,
    var last: String? = null,
) : ShareAttemptMark,
    ShareAccountMemory {
    val markHistory = mutableListOf<Boolean>()

    override fun isShareAttemptSet() = mark

    override fun setShareAttempt(inProgress: Boolean) {
        mark = inProgress
        markHistory += inProgress
    }

    override fun lastDraftAccount() = last

    override fun rememberDraftAccount(accountId: String) {
        last = accountId
    }
}

class ShareStoreTest {
    private val backend = StubShareBackend()
    private val prefs = Prefs()
    private val notices = mutableListOf<ShareFailureNotice>()

    private fun file(
        name: String,
        size: Int = 10,
        type: String = "application/pdf",
    ) = ShareItem(name, size.toLong()) { ShareFile(name, type, ByteArray(size)) }

    private suspend fun TestScope.store(
        vararg items: ShareItem,
        preferences: Prefs = prefs,
    ): ShareStore =
        ShareStore(
            backend,
            preferences,
            preferences,
            this,
            { notices += it },
            StandardTestDispatcher(testScheduler),
        ).also {
            it.start { SharedFiles(items.toList(), null) }!!.join()
        }

    private fun account(
        name: String,
        active: Boolean = true,
    ) = FakeComposerBackend.account(name, "$name@test").copy(isActive = active)

    private fun ShareStore.failure(): String = (state.value.phase as SharePhase.Failed).message

    /** A draft whose answer was lost, and which the server has given up or holds in an older form, is not called saved. */
    @Test
    fun aRepeatThatIsNoSuccessIsNotCalledSaved() =
        runTest {
            val destination = ShareDestination.Draft("acc-1", "Home")
            val answers =
                listOf<(OutboxResponse) -> OutboxResponse>(
                    { it.copy(status = "dead", errorClass = "host_unreachable") },
                    { it.copy(repeated = RepeatedSend.Different) },
                )
            for (change in answers) {
                val store = store(file("a.pdf"))
                backend.draftAnswer = {
                    val row = (FakeComposerBackend.sent(it) as OutboxCreateResult.Sent).row
                    OutboxCreateResult.Sent(change(row))
                }
                store.send(destination).join()
                assertTrue(store.state.value.phase is SharePhase.Failed)

                backend.draftAnswer = FakeComposerBackend::sent
                store.send(destination).join()
                assertNotEquals(
                    "a new request of its own",
                    backend.draftKeys[backend.draftKeys.size - 2],
                    backend.draftKeys.last(),
                )
                assertEquals(SharePhase.Sent(destination), store.state.value.phase)
            }
        }

    @Test
    fun everyFileGoesToOrdersOnceAndARetryResendsOnlyTheMissing() =
        runTest {
            backend.orderErrors["b.pdf"] = ApiError.Transport("offline")
            val store = store(file("a.pdf"), file("b.pdf"), file("c.pdf"))

            store.send(ShareDestination.Orders).join()
            assertEquals("offline", store.failure())
            assertEquals(listOf("a.pdf"), backend.orderUploads)

            backend.orderErrors.clear()
            store.send(ShareDestination.Orders).join()
            assertEquals(SharePhase.Sent(ShareDestination.Orders), store.state.value.phase)
            assertEquals(listOf("a.pdf", "b.pdf", "c.pdf"), backend.orderUploads)
        }

    @Test
    fun aFailureAfterThePersonLeftTheScreenIsNotifiedWithTheFilesThatDidNotArrive() =
        runTest {
            backend.orderErrors["b.pdf"] = ApiError.Http(413, "Payload Too Large")
            val store = store(file("a.pdf"), file("b.pdf"), file("c.pdf"))

            store.send(ShareDestination.Orders).join()
            assertEquals("seen on the screen, so not notified", emptyList<ShareFailureNotice>(), notices)

            store.setAttended(false)
            store.send(ShareDestination.Orders).join()
            val notice = notices.single()
            assertEquals(ShareDestination.Orders, notice.destination)
            assertEquals(listOf("b.pdf"), notice.missing)

            backend.draftError = ApiError.Transport("offline")
            val draft = ShareDestination.Draft("acc-1", "Home")
            store(file("x.pdf"), file("y.pdf")).apply { setAttended(false) }.send(draft).join()
            assertEquals(ShareFailureNotice(draft, listOf("x.pdf", "y.pdf"), "offline"), notices.last())
        }

    @Test
    fun aFileTheServerRefusesDoesNotStopTheOthers() =
        runTest {
            backend.orderErrors["a.pdf"] = ApiError.Http(413, "Payload Too Large")
            val store = store(file("a.pdf"), file("b.pdf"))

            store.send(ShareDestination.Orders).join()

            assertEquals(listOf("b.pdf"), backend.orderUploads)
            assertEquals("a.pdf: This file is larger than the server takes.", store.failure())
        }

    @Test
    fun aRefusedCredentialStopsTheRunAndSaysToSignIn() =
        runTest {
            backend.orderErrors["a.pdf"] = ApiError.Detail("Not authenticated", 401)
            val store = store(file("a.pdf"), file("b.pdf"))

            store.send(ShareDestination.Orders).join()

            assertEquals(emptyList<String>(), backend.orderUploads)
            assertTrue(store.failure(), store.failure().contains("Open the app, sign in"))
        }

    @Test
    fun aFileOverTheLimitAfterPreparingIsReportedAndTheRestStillGo() =
        runTest {
            val big = ShareItem("big.png", 10) { ShareFile("big.png", "image/png", ByteArray(26_214_401)) }
            val store = store(big, file("b.pdf"))

            store.send(ShareDestination.Orders).join()

            assertEquals(listOf("b.pdf"), backend.orderUploads)
            assertEquals("big.png: This file is larger than the server takes.", store.failure())
        }

    @Test
    fun aDraftCarriesEveryFileInOneRequestWithNoRecipient() =
        runTest {
            val store = store(file("a.pdf", size = 5), file("b.png", size = 7, type = "image/png"))
            val destination = ShareDestination.Draft("acc-1", "Home")

            store.send(destination).join()

            assertEquals(SharePhase.Sent(destination), store.state.value.phase)
            val (request, uploads) = backend.drafts.single()
            assertEquals("draft", request.kind)
            assertEquals("acc-1", request.accountId)
            assertEquals(emptyList<String>(), request.to)
            assertEquals("a.pdf and 1 more", request.subject)
            assertEquals(listOf("a.pdf", "b.png"), uploads.map { it.filename })
            assertEquals(listOf(5, 7), uploads.map { it.data.size })
            assertEquals("acc-1", prefs.last)
        }

    @Test
    fun aRetriedDraftReusesItsKeySoALostAnswerIsTheSameRow() =
        runTest {
            backend.draftError = ApiError.Transport("offline")
            val store = store(file("a.pdf"))
            val destination = ShareDestination.Draft("acc-1", "Home")

            store.send(destination).join()
            assertEquals("offline", store.failure())

            backend.draftError = null
            store.send(destination).join()
            store.send(destination).join() // already sent: a second tap does nothing

            assertEquals(1, backend.drafts.size)
            assertEquals(2, backend.draftKeys.size)
            assertNotNull(backend.draftKeys[0])
            assertEquals(backend.draftKeys[0], backend.draftKeys[1])

            store(file("a.pdf")).send(destination).join()
            assertNotEquals("a new share gets its own key", backend.draftKeys[0], backend.draftKeys.last())
        }

    @Test
    fun aDraftTooLargeIsRefusedBeforeAnyUpload() =
        runTest {
            val store = store(file("a.pdf", size = 33_554_432), file("b.pdf", size = 1))

            assertNotNull(store.state.value.draftRefusal)
            store.send(ShareDestination.Draft("acc-1", "Home")).join()

            assertEquals(0, backend.draftKeys.size)
            assertTrue(store.failure(), store.failure().contains("Attach them in MailVerdict"))
        }

    @Test
    fun aDraftTakesTwentyFilesAndNoMore() =
        runTest {
            val twenty = (1..20).map { file("f$it.txt", size = 1) }
            assertNull(store(*twenty.toTypedArray()).state.value.draftRefusal)
            assertNotNull(store(*(twenty + file("f21.txt", size = 1)).toTypedArray()).state.value.draftRefusal)
        }

    @Test
    fun onlyActiveAccountsAreOfferedAndTheLastUsedComesFirst() =
        runTest {
            backend.accounts = listOf(account("one"), account("off", active = false), account("two"))
            prefs.last = "two"

            val store = store(file("a.pdf"))

            assertEquals(
                listOf("two", "one"),
                store.state.value.accounts
                    .map { it.id },
            )
            assertTrue(store.state.value.accountsLoaded)
        }

    @Test
    fun theAttemptMarkIsSetWhileSendingAndAMarkLeftBehindIsReportedOnce() =
        runTest {
            val store = store(file("a.pdf"))
            store.send(ShareDestination.Orders).join()
            assertEquals(listOf(false, true, false), prefs.markHistory)
            assertFalse(store.state.value.previousAttemptDied)

            val died = Prefs(mark = true)
            assertTrue(store(file("a.pdf"), preferences = died).state.value.previousAttemptDied)
            assertFalse(died.mark)
        }

    @Test
    fun ordersTakesJpegAndPngAsTheyAreUnlessLarge() {
        for (type in listOf("image/jpeg", "image/png")) {
            assertNull(ShareImagePlan.plan(type, "a", 2_000, 1_500, ShareFitPolicy.Orders))
        }
        assertEquals(
            ShareImagePlan.Plan(2_000),
            ShareImagePlan.plan("image/png", "a.png", 3_000, 4_000, ShareFitPolicy.Orders),
        )
        assertEquals(
            ShareImagePlan.Plan(null),
            ShareImagePlan.plan("image/heic", "IMG.HEIC", 1_200, 900, ShareFitPolicy.Orders),
        )
    }

    @Test
    fun aDraftKeepsImagesAsTheyAreExceptHeicWhichIsDecodedWithinTheMemoryBound() {
        assertNull(ShareImagePlan.plan("image/png", "a.png", 9_000, 9_000, ShareFitPolicy.Draft))
        assertEquals(
            ShareImagePlan.Plan(null),
            ShareImagePlan.plan("image/heic", "a.heic", 4_000, 3_000, ShareFitPolicy.Draft),
        )
        val huge = ShareImagePlan.plan("image/heic", "a.heic", 8_000, 6_000, ShareFitPolicy.Draft)!!
        val edge = huge.maxLongEdge!!
        assertTrue("$edge", edge.toLong() * (edge * 3 / 4) <= 16_000_000L && edge > 4_000)
    }

    @Test
    fun aFileThatIsNotAnImageNeedsNoPlan() {
        assertNull(ShareImagePlan.plan("application/pdf", "a.pdf", 9_000, 9_000, ShareFitPolicy.Orders))
    }
}
