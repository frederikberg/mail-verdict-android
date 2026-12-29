package com.frederikberg.mailverdict.kit.orders

import com.frederikberg.mailverdict.contract.ContractJson
import com.frederikberg.mailverdict.contract.OrderKind
import com.frederikberg.mailverdict.contract.OrderListResponse
import com.frederikberg.mailverdict.kit.OidcFixtures
import com.frederikberg.mailverdict.kit.TestServer
import com.frederikberg.mailverdict.kit.cache.FileOrderOfflineCache
import com.frederikberg.mailverdict.kit.live.LiveEvent
import com.frederikberg.mailverdict.kit.live.LiveInvalidation
import com.frederikberg.mailverdict.kit.net.ApiClient
import com.frederikberg.mailverdict.kit.orders.OrderStoreFixtures.detail
import com.frederikberg.mailverdict.kit.orders.OrderStoreFixtures.eventually
import com.frederikberg.mailverdict.kit.orders.OrderStoreFixtures.item
import com.frederikberg.mailverdict.kit.orders.OrderStoreFixtures.json
import com.frederikberg.mailverdict.kit.orders.OrderStoreFixtures.page
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class OrderListStoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val server = TestServer()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val cache by lazy { FileOrderOfflineCache(folder.newFolder()) }

    private class MemoryPersistence(
        var saved: String? = null,
    ) : OrderViewPersistence {
        override fun load() = saved

        override fun save(encoded: String) {
            saved = encoded
        }
    }

    @After
    fun stop() {
        // Joined, not just cancelled: an offline write already running cannot be interrupted, and left to
        // finish after the temporary folder is gone its failure reaches whichever test runs next.
        runBlocking { scope.coroutineContext.job.cancelAndJoin() }
        server.close()
    }

    private fun store(
        persistence: OrderViewPersistence? = null,
        api: ApiClient = OrderStoreFixtures.api(server.baseUrl),
    ) = OrderListStore(api, scope, cache, persistence, today = { "2026-05-10" }, queryDebounceMs = 20)

    private fun lastListQuery(name: String) =
        ContractJson
            .parseToJsonElement(OidcFixtures.bodyOf(server.requestsTo("/api/orders/list").last()))
            .jsonObject[name]
            ?.jsonPrimitive
            ?.content

    @Test
    fun theFirstLoadShowsTheServersRowsAndAsksForTheChosenView() =
        runBlocking {
            server.script("/api/orders/list", page(listOf(item("a"), item("b")), hasMore = true, cursor = "b"))
            val list = store()

            list.load()

            assertEquals(
                listOf("a", "b"),
                list.state.value.rows
                    .map { it.id },
            )
            assertTrue(list.state.value.hasMore)
            assertEquals("all", lastListQuery("state"))
            assertEquals("all", lastListQuery("kind"))
            assertEquals("activity", lastListQuery("sort"))
            assertEquals("50", lastListQuery("limit"))
            assertNull("no favorites filter unless asked", lastListQuery("favorites"))
        }

    @Test
    fun theNextPageAsksAfterTheCursorAndAppends() =
        runBlocking {
            server.script(
                "/api/orders/list",
                page(listOf(item("a"), item("b")), hasMore = true, cursor = "b"),
                page(listOf(item("c")), hasMore = false),
            )
            val list = store()
            list.load()

            list.loadMore()

            assertEquals(
                listOf("a", "b", "c"),
                list.state.value.rows
                    .map { it.id },
            )
            assertFalse(list.state.value.hasMore)
            assertEquals("b", lastListQuery("before"))
        }

    @Test
    fun ticketsAreATimelineAskedByEventInOnePageAndTheChoiceIsKept() =
        runBlocking {
            server.script("/api/orders/list", page(listOf(item("t", OrderKind.Ticket, "2026-05-12"))))
            val saved = MemoryPersistence()
            val list = store(saved)
            list.load()
            list.todayJumpTaken()

            list.setKind(OrderKindFilter.Tickets)
            list.toggleOpen()

            assertEquals("ticket", lastListQuery("kind"))
            assertEquals("event", lastListQuery("sort"))
            assertEquals("open", lastListQuery("state"))
            assertEquals("500", lastListQuery("limit"))
            assertTrue("a new list owes the jump to today", list.state.value.owesTodayJump)
            assertEquals(OrderViewState(OrderKindFilter.Tickets, open = true), OrderViewState.decode(saved.saved))
            assertEquals(OrderViewState(OrderKindFilter.Tickets, open = true), store(saved).state.value.view)
        }

    @Test
    fun typingFiltersOnceItPausesAndTheFilterIsSent() {
        server.script("/api/orders/list", page(listOf(item("a"))))
        val list = store()
        list.setQuery("ra")
        list.setQuery("rail ")

        eventually { list.state.value.takeIf { it.hasLoaded } }
        assertEquals(1, server.requestsTo("/api/orders/list").size)
        assertEquals("rail", lastListQuery("q"))
    }

    @Test
    fun withoutReceptionTheSavedViewStandsInAndSaysWhenItWasSaved() {
        server.script("/api/orders/list", page(listOf(item("a"), item("b"))))
        runBlocking { store().load() }
        eventually { runBlocking { cache.orderList(OrderViewState().identity) } }

        val offline = store(api = OrderStoreFixtures.unreachable())
        runBlocking { offline.load() }

        assertEquals(
            listOf("a", "b"),
            offline.state.value.rows
                .map { it.id },
        )
        assertTrue(offline.state.value.savedAtMs != null)
        assertNull(offline.state.value.errorMessage)
    }

    @Test
    fun withoutReceptionAndNothingSavedTheListSaysSo() =
        runBlocking {
            val offline = store(api = OrderStoreFixtures.unreachable())
            offline.load()
            assertTrue(
                offline.state.value.errorMessage!!
                    .isNotBlank(),
            )
            assertTrue(
                offline.state.value.rows
                    .isEmpty(),
            )
        }

    @Test
    fun upcomingTicketsAreReadAheadWithTheirCodes() {
        val ticket = item("t1", OrderKind.Ticket, "2026-05-12")
        server.script("/api/orders/list", page(listOf(ticket, item("t0", OrderKind.Ticket, "2026-05-01"))))
        server.script(
            "/api/orders/t1",
            json(detail("t1", OrderKind.Ticket, facts = listOf(OrderStoreFixtures.codeFact("t1", "c1")))),
        )
        server.script("/api/orders/t1/codes/c1.png", OrderStoreFixtures.png())

        runBlocking { store().load() }

        eventually { runBlocking { cache.code("c1") } }
        assertTrue(runBlocking { cache.order("t1") } != null)
        assertTrue("a past ticket is not read ahead", server.requestsTo("/api/orders/t0").isEmpty())
    }

    @Test
    fun aFlagFlipReplacesTheRowInPlaceAndDeleteRemovesIt() =
        runBlocking {
            server.script("/api/orders/list", page(listOf(item("a"), item("b"))))
            server.script("/api/orders/a", json(detail("a", favorite = true)))
            server.script("/api/orders/b", TestServer.status(204))
            val list = store()
            list.load()

            assertEquals("Added to favorites", list.perform(OrderAction.Favorite, list.state.value.rows[0]))
            assertEquals("PATCH", server.requestsTo("/api/orders/a").single().method)
            assertTrue(
                list.state.value.rows[0]
                    .isFavorite,
            )
            assertEquals(
                listOf("a", "b"),
                list.state.value.rows
                    .map { it.id },
            )

            list.perform(OrderAction.Delete, list.state.value.rows[1])
            assertEquals("DELETE", server.requestsTo("/api/orders/b").single().method)
            assertEquals(
                listOf("a"),
                list.state.value.rows
                    .map { it.id },
            )
        }

    @Test
    fun aChangeWhileScrolledDownHoldsNewOrdersBackUntilTakenOver() {
        server.script(
            "/api/orders/list",
            page(listOf(item("a"), item("b"))),
            page(listOf(item("new"), item("b"), item("a"))),
        )
        val events = MutableSharedFlow<List<LiveEvent>>(extraBufferCapacity = 4)
        val list = store()
        runBlocking { list.load() }
        list.follow(events)
        list.isAtTop = false

        eventually {
            events.tryEmit(listOf(LiveEvent(LiveInvalidation.OrderChanged("new", "created"), 0)))
            list.state.value.held
                .takeIf { it.isNotEmpty() }
        }
        assertEquals(
            listOf("a", "b"),
            list.state.value.rows
                .map { it.id },
        )
        assertEquals(
            listOf("new"),
            list.state.value.held
                .map { it.id },
        )

        list.takeOverHeld()
        assertEquals(
            listOf("new", "b", "a"),
            list.state.value.rows
                .map { it.id },
        )
        assertTrue(
            list.state.value.held
                .isEmpty(),
        )
    }

    @Test
    fun anAnswerForAViewNoLongerOnScreenNeverLands() =
        runBlocking {
            server.script(
                "/api/orders/list",
                TestServer.json(
                    ContractJson.encodeToString(
                        OrderListResponse.serializer(),
                        OrderListResponse(listOf(item("slow")), false),
                    ),
                    delayMs = 300,
                ),
                page(listOf(item("tickets"))),
            )
            val list = store()
            val first = scope.launch { list.load() }
            delay(50)
            list.setKind(OrderKindFilter.Tickets)
            first.join()

            assertEquals(
                listOf("tickets"),
                list.state.value.rows
                    .map { it.id },
            )
        }
}
