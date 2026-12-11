package com.frederikberg.mailverdict.kit.orders

import com.frederikberg.mailverdict.contract.OrderListItem
import com.frederikberg.mailverdict.contract.OrderListResponse
import com.frederikberg.mailverdict.kit.api.deleteOrder
import com.frederikberg.mailverdict.kit.api.listOrders
import com.frederikberg.mailverdict.kit.api.rewriteOrder
import com.frederikberg.mailverdict.kit.api.updateOrder
import com.frederikberg.mailverdict.kit.cache.OrderOfflineCache
import com.frederikberg.mailverdict.kit.live.LiveEvent
import com.frederikberg.mailverdict.kit.live.LiveInvalidation
import com.frederikberg.mailverdict.kit.net.ApiClient
import com.frederikberg.mailverdict.kit.net.ApiError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicInteger

data class OrderListState(
    val view: OrderViewState = OrderViewState(),
    /** The text the server filters by, as the store last asked with it. */
    val query: String = "",
    val rows: List<OrderListItem> = emptyList(),
    /** Orders new since the reader left the top, held back rather than inserted above them. */
    val held: List<OrderListItem> = emptyList(),
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val hasMore: Boolean = false,
    val hasLoaded: Boolean = false,
    val errorMessage: String? = null,
    /** When the rows on screen were saved, if they came from the offline copy rather than the server. */
    val savedAtMs: Long? = null,
    /**
     * The timeline owes the reader a jump to today: true for a new list and when asked for, false once
     * the screen acted on it. Kept here, so the list coming back from an order finds nothing owed and
     * stays where the reader left it.
     */
    val owesTodayJump: Boolean = true,
    /** The day the timeline splits at, read when the rows were. */
    val today: String = "",
)

/**
 * Every order and ticket across the accounts that collect them. Tickets read as a timeline by the day
 * they are for, everything else newest activity first. A first page of each unfiltered view and the
 * upcoming tickets are kept for offline use; a view read while the server cannot be reached shows that
 * copy.
 */
class OrderListStore(
    private val api: ApiClient,
    private val scope: CoroutineScope,
    private val cache: OrderOfflineCache,
    private val persistence: OrderViewPersistence? = null,
    private val today: () -> String = { OrderDay.today() },
    private val queryDebounceMs: Long = 150,
) {
    private val _state = MutableStateFlow(OrderListState(view = OrderViewState.decode(persistence?.load())))
    val state: StateFlow<OrderListState> = _state.asStateFlow()

    /** The screen's own "is the first row in view"; read when a live change arrives. */
    @Volatile
    var isAtTop: Boolean = true

    /** The server's own current order of the loaded window, whether shown yet or held. */
    @Volatile
    private var fresh: List<OrderListItem> = emptyList()

    @Volatile
    private var nextCursor: String? = null

    /** Bumped by every new list and every load, so an answer for a list no longer on screen never lands. */
    private val generation = AtomicInteger()
    private var pendingQuery: Job? = null
    private var prefetch: Job? = null

    private val pageLimit: Int get() = if (_state.value.view.isTimeline) TIMELINE_LIMIT else PAGE_LIMIT

    /** The first time a plain load; afterwards a re-read of the whole loaded window, which keeps the reader's place. */
    suspend fun loadOrRefresh() {
        if (_state.value.hasLoaded) refreshInPlace(isAtTop) else load()
    }

    suspend fun load() {
        val mine = generation.incrementAndGet()
        val requested = _state.value.view
        val query = _state.value.query
        _state.update { it.copy(isLoading = it.rows.isEmpty(), errorMessage = null, held = emptyList()) }
        try {
            val response = fetch(requested, query, null, pageLimit)
            if (mine != generation.get()) return
            adopt(response, requested, query, rows = response.items, held = emptyList())
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiError) {
            if (mine != generation.get()) return
            val saved = if (e.isUnreachable() && query.isEmpty()) cache.orderList(requested.identity) else null
            if (mine != generation.get()) return
            if (saved != null) {
                fresh = saved.items
                nextCursor = null
                _state.update {
                    it.copy(
                        rows = saved.items,
                        held = emptyList(),
                        hasMore = false,
                        hasLoaded = true,
                        isLoading = false,
                        savedAtMs = saved.savedAtMs,
                        today = today(),
                    )
                }
            } else {
                _state.update { it.copy(isLoading = false, errorMessage = e.userMessage) }
            }
        }
    }

    suspend fun loadMore() {
        val current = _state.value
        if (!current.hasMore || current.isLoadingMore) return
        val mine = generation.get()
        _state.update { it.copy(isLoadingMore = true) }
        try {
            val response = fetch(current.view, current.query, nextCursor, pageLimit)
            if (mine != generation.get()) return
            nextCursor = response.nextCursor
            fresh = fresh + response.items
            _state.update { it.copy(rows = it.rows + response.items, hasMore = response.hasMore) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: ApiError) {
            // The end of the list stays where it is; reaching it again asks again.
        } finally {
            if (mine == generation.get()) _state.update { it.copy(isLoadingMore = false) }
        }
    }

    /** Takes what the filter field shows; the list reloads once typing pauses. */
    fun setQuery(text: String) {
        val trimmed = text.trim()
        pendingQuery?.cancel()
        if (trimmed == _state.value.query) return
        pendingQuery =
            scope.launch {
                delay(queryDebounceMs)
                startNewList { it.copy(query = trimmed) }
                load()
            }
    }

    /** A different view is a different list: it starts empty, at its own start. */
    suspend fun setView(view: OrderViewState) {
        if (view == _state.value.view) return
        persistence?.save(view.encode())
        startNewList { it.copy(view = view) }
        load()
    }

    suspend fun setKind(kind: OrderKindFilter) = setView(_state.value.view.copy(kind = kind))

    suspend fun toggleOpen() = setView(_state.value.view.let { it.copy(open = !it.open) })

    suspend fun toggleFavorites() = setView(_state.value.view.let { it.copy(favorites = !it.favorites) })

    /** The Today button, and anything else that lands on the timeline already on screen. */
    fun requestTodayJump() = _state.update { it.copy(owesTodayJump = true) }

    fun todayJumpTaken() = _state.update { it.copy(owesTodayJump = false) }

    /** "New activity" tapped, or the reader back at the top: the server's current order, nothing held. */
    fun takeOverHeld() = _state.update { it.copy(rows = fresh, held = emptyList()) }

    /**
     * Runs [action] on one row and answers what to tell the person, or null when there is nothing to
     * say. A flag flip replaces the row with what the server reports; delete removes it. Throws the
     * server's refusal.
     */
    suspend fun perform(
        action: OrderAction,
        item: OrderListItem,
    ): String? {
        OrderActionSet.toggle(action, item.flags)?.let { toggle ->
            replace(api.updateOrder(item.id, toggle.update).listItem)
            return toggle.message
        }
        return when (action) {
            OrderAction.Rewrite -> {
                api.rewriteOrder(item.id)
                OrderActionSet.REWRITE_MESSAGE
            }
            OrderAction.Delete -> {
                api.deleteOrder(item.id)
                forget(item.id)
                OrderActionSet.DELETED_MESSAGE
            }
            else -> null
        }
    }

    /** Shows [item] as it now stands wherever the list has it, without moving it. */
    fun replace(item: OrderListItem) {
        fun List<OrderListItem>.swapped() = map { if (it.id == item.id) item else it }
        fresh = fresh.swapped()
        _state.update { it.copy(rows = it.rows.swapped(), held = it.held.swapped()) }
    }

    /** Drops an order that no longer exists. */
    fun forget(orderId: String) {
        fresh = fresh.filterNot { it.id == orderId }
        _state.update { s ->
            s.copy(
                rows = s.rows.filterNot { it.id == orderId },
                held =
                    s.held.filterNot {
                        it.id ==
                            orderId
                    },
            )
        }
    }

    /** `order.updated` and resyncs re-read the loaded window in place. */
    fun follow(events: Flow<List<LiveEvent>>) {
        scope.launch {
            events.collect { batch ->
                val stale =
                    batch.any {
                        it.invalidation is LiveInvalidation.OrderChanged || it.invalidation is LiveInvalidation.Resync
                    }
                if (stale && _state.value.hasLoaded) refreshInPlace(isAtTop)
            }
        }
    }

    /**
     * Re-reads the whole loaded window. At the top the fresh order shows at once; scrolled down, rows
     * keep their places and new ones are held ([StableOrder]). The timeline holds nothing back: its rows
     * sit by the day they are for, so an arrival lands at its day.
     */
    private suspend fun refreshInPlace(atTop: Boolean) {
        val mine = generation.get()
        val current = _state.value
        val limit =
            current.rows.size
                .coerceAtLeast(pageLimit)
                .coerceAtMost(TIMELINE_LIMIT)
        val response =
            try {
                fetch(current.view, current.query, null, limit)
            } catch (e: CancellationException) {
                throw e
            } catch (_: ApiError) {
                return
            }
        if (mine != generation.get()) return
        val shown = _state.value.rows
        val stable =
            if (current.view.isTimeline) {
                StableRows(response.items, emptyList())
            } else {
                StableOrder.apply(shown, response.items, atTop) { it.id }
            }
        adopt(response, current.view, current.query, stable.rows, stable.held)
    }

    private fun adopt(
        response: OrderListResponse,
        view: OrderViewState,
        query: String,
        rows: List<OrderListItem>,
        held: List<OrderListItem>,
    ) {
        fresh = response.items
        nextCursor = response.nextCursor
        val day = today()
        _state.update {
            it.copy(
                rows = rows,
                held = held,
                hasMore = response.hasMore,
                hasLoaded = true,
                isLoading = false,
                errorMessage = null,
                savedAtMs = null,
                today = day,
            )
        }
        if (query.isEmpty()) keepCopy(response.items, view, day)
    }

    /** Saves the first page of an unfiltered view and gets the upcoming tickets ready to show without reception. */
    private fun keepCopy(
        items: List<OrderListItem>,
        view: OrderViewState,
        day: String,
    ) {
        prefetch?.cancel()
        prefetch =
            scope.launch {
                cache.saveOrderList(view.identity, items.take(PAGE_LIMIT))
                OrderOfflineCopy.prepare(items, day, api, cache)
            }
    }

    private fun startNewList(change: (OrderListState) -> OrderListState) {
        generation.incrementAndGet()
        fresh = emptyList()
        nextCursor = null
        _state.update {
            change(it).copy(
                rows = emptyList(),
                held = emptyList(),
                hasMore = false,
                hasLoaded = false,
                savedAtMs = null,
                errorMessage = null,
                owesTodayJump = true,
            )
        }
    }

    private suspend fun fetch(
        view: OrderViewState,
        query: String,
        before: String?,
        limit: Int,
    ): OrderListResponse =
        api.listOrders(
            state = view.state,
            favorites = view.favorites,
            kind = view.kind.apiKind,
            sort = view.sort,
            query = query,
            before = before,
            limit = limit,
        )

    companion object {
        const val PAGE_LIMIT = 50

        /** Tickets are few; a page boundary inside the timeline would put a seam into a read. Also the server's ceiling. */
        const val TIMELINE_LIMIT = 500
    }
}

/** No answer at all, or a proxy answering for a backend that is down: the offline copy may stand in. */
internal fun ApiError.isUnreachable(): Boolean =
    this is ApiError.Transport || (this is ApiError.Http && statusCode in setOf(502, 503, 504))
