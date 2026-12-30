package com.frederikberg.mailverdict.kit.reader

import com.frederikberg.mailverdict.kit.orders.OrderDetailStore
import com.frederikberg.mailverdict.kit.orders.isOpenable
import com.frederikberg.mailverdict.kit.search.SearchMode
import com.frederikberg.mailverdict.kit.search.SearchStore
import com.frederikberg.mailverdict.kit.spamreview.SpamReviewStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

/** Search results as a paging source, in result order; a text list loads its next page at the end. */
class SearchSource(
    private val store: SearchStore,
) : ReaderListSource {
    /**
     * A search asked again that fails empties its results; the reader keeps the rows of the last answer
     * instead, so a refresh that failed under it does not move it off the message it shows.
     */
    @Volatile
    private var answered: List<String> = emptyList()

    override val rowIds: List<String>
        get() {
            val state = store.state.value
            if (state.errorMessage == null) answered = state.results.map { it.id }.distinct()
            return answered
        }

    /** Only a text list has further pages; a semantic answer is one page. */
    override val hasOlder: Boolean
        get() = store.state.value.let { it.hasMore && it.context.mode == SearchMode.Text }
    override val hasNewer: Boolean get() = false
    override val changes: Flow<*> get() = store.state

    override fun didOpen(messageId: String) = store.didOpen(messageId)

    override suspend fun loadOlder() {
        store.loadMore()
        store.state.first { !it.isLoadingMore }
    }

    override suspend fun loadNewer() = Unit

    override fun folderIds(messageId: String): Set<String> =
        setOfNotNull(
            store.state.value.results
                .firstOrNull { it.id == messageId }
                ?.folderId,
        )
}

/** The spam review queue as a paging source; a row ruled in the reader leaves the queue at once. */
class SpamReviewSource(
    private val store: SpamReviewStore,
) : ReaderListSource {
    override val rowIds: List<String> get() =
        store.state.value.items
            .map { it.messageId }
            .distinct()
    override val hasOlder: Boolean get() = store.state.value.hasMore
    override val hasNewer: Boolean get() = false
    override val changes: Flow<*> get() = store.state

    override suspend fun loadOlder() = store.loadMore()

    override suspend fun loadNewer() = Unit

    override fun folderIds(messageId: String): Set<String> =
        setOfNotNull(
            store.state.value.items
                .firstOrNull { it.messageId == messageId }
                ?.folderId,
        )

    override fun didRule(messageId: String) = store.ruled(messageId)
}

/** An order's mails that can still be opened, in the order the order shows them. */
class OrderSource(
    private val store: OrderDetailStore,
) : ReaderListSource {
    override val rowIds: List<String>
        get() =
            store.state.value.order
                ?.mails
                .orEmpty()
                .filter { it.isOpenable }
                .mapNotNull { it.messageId }
                .distinct()
    override val hasOlder: Boolean get() = false
    override val hasNewer: Boolean get() = false
    override val changes: Flow<*> get() = store.state

    override suspend fun loadOlder() = Unit

    override suspend fun loadNewer() = Unit

    override fun folderIds(messageId: String): Set<String> =
        setOfNotNull(
            store.state.value.order
                ?.mails
                ?.firstOrNull { it.messageId == messageId }
                ?.folderId,
        )
}
