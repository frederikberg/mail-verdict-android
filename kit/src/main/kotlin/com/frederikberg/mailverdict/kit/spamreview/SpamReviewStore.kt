package com.frederikberg.mailverdict.kit.spamreview

import com.frederikberg.mailverdict.contract.SpamReviewItem
import com.frederikberg.mailverdict.kit.api.listSpamReview
import com.frederikberg.mailverdict.kit.api.sendSpamFeedback
import com.frederikberg.mailverdict.kit.live.LiveEvent
import com.frederikberg.mailverdict.kit.live.LiveInvalidation
import com.frederikberg.mailverdict.kit.net.ApiClient
import com.frederikberg.mailverdict.kit.net.ApiError
import com.frederikberg.mailverdict.kit.net.WriteOutcome
import com.frederikberg.mailverdict.kit.net.writeOutcome
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SpamReviewState(
    val items: List<SpamReviewItem> = emptyList(),
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val hasLoaded: Boolean = false,
    val hasMore: Boolean = false,
    val isBulkRunning: Boolean = false,
    val errorMessage: String? = null,
) {
    /** The loaded count, with a "+" once more is known to exist than what is loaded. */
    val countLabel: String get() = "${items.size}${if (hasMore) "+" else ""}"
}

/** How a run over every listed message ended. */
data class SpamReviewBulkResult(
    val succeeded: Int,
    val failed: Int,
) {
    val attempted: Int get() = succeeded + failed
}

/**
 * Every message the classifier currently calls spam that nobody has ruled on yet, across every account
 * and folder including Junk: a view over verdicts, not a folder. Ruling a message (one call records the
 * ruling and files the message, wherever it sits) removes its row once the server has accepted it.
 */
class SpamReviewStore(
    private val api: ApiClient,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow(SpamReviewState())
    val state: StateFlow<SpamReviewState> = _state.asStateFlow()

    private var nextCursor: String? = null

    /** Reads again everything loaded so far, up to what one page may hold, so a list scrolled past its first page keeps its length. */
    suspend fun load() {
        _state.update { it.copy(isLoading = !it.hasLoaded, errorMessage = null) }
        try {
            val page =
                api.listSpamReview(
                    limit =
                        _state.value.items.size
                            .coerceIn(PAGE, MAX_PAGE),
                )
            nextCursor = page.nextCursor
            _state.update {
                it.copy(items = page.items, hasMore = page.hasMore, isLoading = false, hasLoaded = true)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiError) {
            _state.update { it.copy(isLoading = false, errorMessage = e.userMessage) }
        }
    }

    suspend fun loadMore() {
        val before = nextCursor ?: return
        if (!_state.value.hasMore || _state.value.isLoadingMore) return
        _state.update { it.copy(isLoadingMore = true) }
        try {
            val page = api.listSpamReview(before = before)
            nextCursor = page.nextCursor
            _state.update { s ->
                val known = s.items.mapTo(HashSet()) { it.messageId }
                s.copy(
                    items = s.items + page.items.filter { it.messageId !in known },
                    hasMore = page.hasMore,
                    isLoadingMore = false,
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: ApiError) {
            _state.update { it.copy(isLoadingMore = false) }
        }
    }

    /** Rules one message spam or not spam. The row leaves the queue only once the server accepted the ruling. */
    suspend fun decide(
        item: SpamReviewItem,
        isSpam: Boolean,
    ): WriteOutcome {
        val outcome = writeOutcome { api.sendSpamFeedback(item.accountId, item.messageId, isSpam) }
        if (outcome.isDone) remove(setOf(item.messageId))
        return outcome
    }

    /**
     * Rules every message currently listed, a few at a time. This is the loaded batch, not everything the
     * server could list: verdicts are ruled one message per call. A message whose ruling was refused stays listed.
     */
    suspend fun decideAll(isSpam: Boolean): SpamReviewBulkResult {
        val batch = _state.value.items
        _state.update { it.copy(isBulkRunning = true) }
        val done = mutableSetOf<String>()
        try {
            for (group in batch.chunked(CONCURRENCY)) {
                coroutineScope {
                    group
                        .map { item ->
                            async {
                                item to
                                    writeOutcome { api.sendSpamFeedback(item.accountId, item.messageId, isSpam) }
                            }
                        }.awaitAll()
                }.forEach { (item, outcome) -> if (outcome.isDone) done += item.messageId }
            }
        } finally {
            remove(done)
            _state.update { it.copy(isBulkRunning = false) }
        }
        return SpamReviewBulkResult(succeeded = done.size, failed = batch.size - done.size)
    }

    /** A ruling made outside this queue (in the reader) was accepted: the row leaves now, ahead of the verdict event that reloads the queue. */
    fun ruled(messageId: String) = remove(setOf(messageId))

    /** A new verdict is what fills or empties this queue; a resync re-reads everything. */
    fun follow(events: Flow<List<LiveEvent>>) {
        scope.launch {
            events.collect { batch ->
                val stale =
                    batch.any {
                        it.invalidation is LiveInvalidation.VerdictIssued || it.invalidation is LiveInvalidation.Resync
                    }
                if (stale && _state.value.hasLoaded) load()
            }
        }
    }

    private fun remove(messageIds: Set<String>) {
        _state.update { s -> s.copy(items = s.items.filterNot { it.messageId in messageIds }) }
    }

    private companion object {
        const val PAGE = 50
        const val MAX_PAGE = 200
        const val CONCURRENCY = 4
    }
}
