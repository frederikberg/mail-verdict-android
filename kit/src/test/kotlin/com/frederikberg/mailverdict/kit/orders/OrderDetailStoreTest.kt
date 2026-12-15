package com.frederikberg.mailverdict.kit.orders

import com.frederikberg.mailverdict.contract.OrderKind
import com.frederikberg.mailverdict.kit.TestServer
import com.frederikberg.mailverdict.kit.cache.FileOrderOfflineCache
import com.frederikberg.mailverdict.kit.live.LiveEvent
import com.frederikberg.mailverdict.kit.live.LiveInvalidation
import com.frederikberg.mailverdict.kit.net.ApiClient
import com.frederikberg.mailverdict.kit.orders.OrderStoreFixtures.codeFact
import com.frederikberg.mailverdict.kit.orders.OrderStoreFixtures.detail
import com.frederikberg.mailverdict.kit.orders.OrderStoreFixtures.eventually
import com.frederikberg.mailverdict.kit.orders.OrderStoreFixtures.json
import com.frederikberg.mailverdict.kit.orders.OrderStoreFixtures.mail
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class OrderDetailStoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val server = TestServer()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val cache by lazy { FileOrderOfflineCache(folder.newFolder()) }

    @After
    fun stop() {
        // Joined, not just cancelled: an offline write already running cannot be interrupted, and left to
        // finish after the temporary folder is gone its failure reaches whichever test runs next.
        runBlocking { scope.coroutineContext.job.cancelAndJoin() }
        server.close()
    }

    private fun store(api: ApiClient = OrderStoreFixtures.api(server.baseUrl)) =
        OrderDetailStore("o1", api, scope, cache, OrderUpload(api, pollIntervalMs = 1, maxPolls = 3))

    private val ticket =
        detail("o1", OrderKind.Ticket, facts = listOf(codeFact("o1", "c1")), mails = listOf(mail("k1")))

    @Test
    fun aReadOrderIsKeptWithItsCodeAndOpensWithoutReception() {
        server.script("/api/orders/o1", json(ticket))
        server.script("/api/orders/o1/codes/c1.png", OrderStoreFixtures.png())
        runBlocking { store().load() }
        eventually { runBlocking { cache.code("c1") } }

        val offline = store(OrderStoreFixtures.unreachable())
        runBlocking { offline.load() }

        assertEquals(ticket, offline.state.value.order)
        assertNotNull(offline.state.value.savedAtMs)
        assertEquals("PNG", runBlocking { offline.codeImage(ticket.facts.single()) }?.decodeToString())
    }

    @Test
    fun aCodeIsDrawnByTheServerOnceAndThenComesFromTheCopy() =
        runBlocking {
            server.script("/api/orders/o1/codes/c1.png", OrderStoreFixtures.png())
            val detail = store()

            assertEquals("PNG", detail.codeImage(ticket.facts.single())?.decodeToString())
            assertEquals("PNG", detail.codeImage(ticket.facts.single())?.decodeToString())
            assertEquals(1, server.requestsTo("/api/orders/o1/codes/c1.png").size)
            assertEquals(
                "8",
                server
                    .requestsTo("/api/orders/o1/codes/c1.png")
                    .single()
                    .url
                    .queryParameter("scale"),
            )
        }

    @Test
    fun aRefreshThatFailsLeavesTheOrderOnScreen() =
        runBlocking {
            server.script("/api/orders/o1", json(ticket), TestServer.jsonError(500, "boom"))
            val detail = store()
            detail.load()
            detail.load()

            assertEquals(ticket, detail.state.value.order)
            assertNull(detail.state.value.errorMessage)
        }

    @Test
    fun anOrderTheServerNoLongerHasIsGone() =
        runBlocking {
            server.script("/api/orders/o1", TestServer.jsonError(404, "Order not found"))
            val detail = store()
            detail.load()
            assertTrue(detail.state.value.wasDeleted)
        }

    @Test
    fun withoutReceptionAndNoCopyTheScreenSaysWhy() =
        runBlocking {
            val detail = store(OrderStoreFixtures.unreachable())
            detail.load()
            assertTrue(
                detail.state.value.errorMessage!!
                    .isNotBlank(),
            )
            assertFalse(detail.state.value.wasDeleted)
        }

    @Test
    fun removingTheLastMailEndsTheOrder() =
        runBlocking {
            server.script("/api/orders/o1", json(ticket), TestServer.jsonError(404, "Order not found"))
            server.script("/api/orders/o1/mails/k1/detach", TestServer.status(204))
            val detail = store()
            detail.load()

            detail.detachMail(ticket.mails.single())

            val detach = server.requestsTo("/api/orders/o1/mails/k1/detach").single()
            assertEquals("POST", detach.method)
            assertEquals("{}", detach.body!!.utf8())
            assertTrue(detail.state.value.wasDeleted)
        }

    @Test
    fun aFlagFlipAndAKindChangeAdoptWhatTheServerAnswers() =
        runBlocking {
            server.script(
                "/api/orders/o1",
                json(ticket),
                json(ticket.copy(isFavorite = true)),
                json(ticket.copy(isFavorite = true, kind = OrderKind.Other)),
            )
            val detail = store()
            detail.load()

            assertEquals("Added to favorites", detail.perform(OrderAction.Favorite))
            assertTrue(
                detail.state.value.order!!
                    .isFavorite,
            )
            detail.setKind(OrderKind.Other)
            assertEquals(
                OrderKind.Other,
                detail.state.value.order!!
                    .kind,
            )
            val bodies = server.requestsTo("/api/orders/o1").drop(1).map { it.method to it.body!!.utf8() }
            assertEquals(listOf("PATCH" to """{"is_favorite":true}""", "PATCH" to """{"kind":"other"}"""), bodies)
        }

    @Test
    fun anAddedFileShowsWhileItIsReadAndTheOrderIsReadAgainOnceItIsIn() {
        server.script("/api/orders/o1", json(ticket), json(ticket.copy(fileCount = 1)))
        server.script(
            "/api/orders/files",
            TestServer.json("""{"file_id":"f1","order_id":"o1","status":"pending"}""", 202),
        )
        server.script(
            "/api/orders/files/f1",
            TestServer.json("""{"file_id":"f1","order_id":"o1","status":"attached"}"""),
        )
        val detail = store()
        runBlocking { detail.load() }

        detail.addFile(OrderUploadFile("scan.pdf", "application/pdf", byteArrayOf(1)))
        assertEquals(
            "scan.pdf",
            detail.state.value.uploads
                .single()
                .filename,
        )

        eventually { detail.state.value.takeIf { it.uploads.isEmpty() && it.order?.fileCount == 1 } }
    }

    @Test
    fun aFileTheServerRefusedStaysListedWithTheReasonUntilDismissed() {
        server.script("/api/orders/files", TestServer.jsonError(413, "The file is too large."))
        val detail = store()

        detail.addFile(OrderUploadFile("huge.pdf", "application/pdf", byteArrayOf(1)))

        val failed =
            eventually {
                detail.state.value.uploads
                    .singleOrNull()
                    ?.takeIf { it.phase is OrderUploadRow.Phase.Failed }
            }
        assertEquals(OrderUploadRow.Phase.Failed("The file is too large."), failed.phase)
        detail.dismissUpload(failed.id)
        assertTrue(
            detail.state.value.uploads
                .isEmpty(),
        )
    }

    @Test
    fun aDeletionElsewhereEndsTheScreenAndAnotherOrdersChangeIsIgnored() {
        server.script("/api/orders/o1", json(ticket))
        val events = MutableSharedFlow<List<LiveEvent>>(extraBufferCapacity = 4)
        val detail = store()
        runBlocking { detail.load() }
        detail.follow(events)

        eventually {
            events.tryEmit(listOf(LiveEvent(LiveInvalidation.OrderChanged("o2", "deleted"), 0)))
            events.tryEmit(listOf(LiveEvent(LiveInvalidation.OrderChanged("o1", "deleted"), 0)))
            detail.state.value.takeIf { it.wasDeleted }
        }
        assertEquals("another order's change reads nothing", 1, server.requestsTo("/api/orders/o1").size)
    }
}
