package com.frederikberg.mailverdict.kit.reader

import com.frederikberg.mailverdict.kit.maillist.ListScope
import com.frederikberg.mailverdict.kit.maillist.MailListStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** What the reader needs from the list it pages through. Rows are in list order: the next one down is older. */
interface ReaderListSource {
    /** Every row loaded now, with the outstanding actions already applied: an archived row is not among them. */
    val rowIds: List<String>
    val hasOlder: Boolean
    val hasNewer: Boolean

    suspend fun loadOlder()

    suspend fun loadNewer()

    /** Whether a row stands for its whole conversation; otherwise the other mails have rows of their own. */
    val groupsConversations: Boolean get() = false

    /** The folders a row's conversation is read within when the reader settles on it. */
    fun folderIds(messageId: String): Set<String>

    /** Emits whenever [rowIds], [hasOlder] or [hasNewer] may have changed: the reader reads them again then. */
    val changes: Flow<*>

    /** A row was settled on in the reader, the way opening it from the list would record it. */
    fun didOpen(messageId: String) {}

    /** The server accepted a spam ruling on [messageId] made in the reader. */
    fun didRule(messageId: String) {}
}

/** The mail list a reader was opened from, as a paging source. */
class MailListSource(
    private val store: MailListStore,
) : ReaderListSource {
    override val rowIds: List<String> get() =
        store.state.value.rows
            .map { it.id }
    override val hasOlder: Boolean get() = store.state.value.hasOlder
    override val hasNewer: Boolean get() = store.state.value.hasNewer
    override val groupsConversations: Boolean get() = store.state.value.identity.threaded
    override val changes: Flow<*> get() = store.state

    override suspend fun loadOlder() = store.loadOlder()

    override suspend fun loadNewer() = store.loadNewer()

    /** The same folders the list hands the reader when a row is tapped. */
    override fun folderIds(messageId: String): Set<String> {
        val state = store.state.value
        val row = state.rows.firstOrNull { it.id == messageId }
        return when (val scope = state.identity.scope) {
            is ListScope.Folder -> setOf(scope.folderId)
            is ListScope.Unified -> state.context.memberFolderIds.ifEmpty { setOfNotNull(row?.folderId) }
        }
    }

    override fun didOpen(messageId: String) = store.didOpen(messageId)
}

enum class PageDirection { Older, Newer }

/** What sits beside the current message in the pager. */
sealed interface ReaderSlot {
    data class Message(
        val id: String,
    ) : ReaderSlot

    /** The loaded rows end here but the list has more: a waiting page while the next page loads. */
    data object LoadingMore : ReaderSlot
}

/** Where the reader goes after the current message leaves the list. */
sealed interface ReaderRemoval {
    data class Advance(
        val to: String,
        val direction: PageDirection,
    ) : ReaderRemoval

    /** Nothing is left on either side: back to the list. */
    data object Exhausted : ReaderRemoval
}

data class PagingState(
    val currentId: String,
    val older: ReaderSlot? = null,
    val newer: ReaderSlot? = null,
    val lastDirection: PageDirection = PageDirection.Older,
) {
    val olderId: String? get() = (older as? ReaderSlot.Message)?.id
    val newerId: String? get() = (newer as? ReaderSlot.Message)?.id

    /** The pages in screen order, newer on the left: what the pager lays out. */
    val pages: List<ReaderSlot>
        get() = listOfNotNull(newer, ReaderSlot.Message(currentId), older)
}

object ReaderNeighbours {
    /**
     * Rows the reader removed itself are skipped before the list has caught up. When [current] has left
     * the list entirely (deleted elsewhere), its place is found in [previousRows] and its nearest
     * surviving rows become the neighbours.
     */
    fun of(
        current: String,
        rows: List<String>,
        previousRows: List<String>,
        removed: Set<String>,
    ): Pair<String?, String?> {
        val present = rows.toHashSet()
        val usable = { id: String -> id in present && id !in removed && id != current }
        val ordered =
            when {
                current in present -> rows
                current in previousRows -> previousRows
                else -> return null to null
            }
        val index = ordered.indexOf(current)
        val newer = ordered.subList(0, index).lastOrNull(usable)
        val older = ordered.subList(index + 1, ordered.size).firstOrNull(usable)
        return older to newer
    }
}

/**
 * The pager's place in the list it pages through: the current row, what sits either side of it, and
 * the direction last paged in. Only identities, never indices: a row arriving or leaving above the
 * current one re-derives the neighbours without moving the pager.
 */
class ReaderPagingStore(
    openedId: String,
    private val source: ReaderListSource?,
) {
    private var knownRows: List<String> = source?.rowIds.orEmpty()

    /** Rows the reader took out itself and the list still shows: skipped until the list catches up. */
    private val removedByReader = HashSet<String>()

    /** Rows the reader took out that the list has dropped since: its catching up is not a second removal. */
    private val leftByReader = HashSet<String>()
    private var loadingOlder = false
    private var loadingNewer = false

    /** The last rows that held the current one: its place in the list after it has left it. */
    private var rowsAroundCurrent: List<String> = knownRows

    private val _state = MutableStateFlow(neighbours(PagingState(openedId)))
    val state: StateFlow<PagingState> = _state.asStateFlow()

    val currentId: String get() = _state.value.currentId

    /**
     * Reads the source again. True once when the current row has left it without the reader's doing: somebody is
     * reading that mail, so it stays open, between the neighbours it had.
     */
    @Synchronized
    fun refresh(): Boolean {
        val previous = knownRows
        knownRows = source?.rowIds.orEmpty()
        // Once the list no longer shows a removed row, an Undo that brings it back makes it a neighbour again.
        val caughtUp = removedByReader.filter { it !in knownRows }
        removedByReader -= caughtUp.toSet()
        leftByReader += caughtUp
        val current = _state.value.currentId
        val leftItself = current in removedByReader || current in leftByReader
        _state.value = neighbours(_state.value)
        return source != null && current !in knownRows && current in previous && !leftItself
    }

    /** The pager settled on the page beside the current one. Returns whether the current row changed. */
    @Synchronized
    fun move(direction: PageDirection): Boolean {
        val state = _state.value
        val target = (if (direction == PageDirection.Older) state.olderId else state.newerId) ?: return false
        _state.value = neighbours(PagingState(target, lastDirection = direction))
        return true
    }

    /**
     * The reader took [id] out of its folder (archive, delete, junk, move), and with it [along], the other mails of a
     * conversation taken as a whole. Removing the current row moves on in the direction last paged, falling back to
     * the other side.
     */
    @Synchronized
    fun remove(
        id: String,
        along: Set<String> = emptySet(),
    ): ReaderRemoval? {
        removedByReader += id
        if (along.isNotEmpty()) {
            removedByReader += along
            _state.value = neighbours(_state.value)
        }
        if (id != _state.value.currentId) {
            _state.value = neighbours(_state.value)
            return null
        }
        return advanceAway()
    }

    /** Fetches the next page of the list when a side page is waiting on one. */
    suspend fun loadMoreIfNeeded() {
        val source = source ?: return
        val state = _state.value
        if (state.older == ReaderSlot.LoadingMore && claim(older = true)) {
            try {
                source.loadOlder()
            } finally {
                synchronized(this) { loadingOlder = false }
            }
            refresh()
        }
        if (_state.value.newer == ReaderSlot.LoadingMore && claim(older = false)) {
            try {
                source.loadNewer()
            } finally {
                synchronized(this) { loadingNewer = false }
            }
            refresh()
        }
    }

    @Synchronized
    private fun claim(older: Boolean): Boolean {
        if (older) {
            if (loadingOlder) return false
            loadingOlder = true
        } else {
            if (loadingNewer) return false
            loadingNewer = true
        }
        return true
    }

    private fun advanceAway(): ReaderRemoval {
        val state = _state.value
        val preferred = if (state.lastDirection == PageDirection.Older) state.olderId else state.newerId
        val other = if (state.lastDirection == PageDirection.Older) state.newerId else state.olderId
        val target = preferred ?: other ?: return ReaderRemoval.Exhausted
        val direction = if (target == state.olderId) PageDirection.Older else PageDirection.Newer
        _state.value = neighbours(PagingState(target, lastDirection = state.lastDirection))
        return ReaderRemoval.Advance(target, direction)
    }

    private fun neighbours(state: PagingState): PagingState {
        val source = source ?: return state.copy(older = null, newer = null)
        if (state.currentId in knownRows) rowsAroundCurrent = knownRows
        val (older, newer) = ReaderNeighbours.of(state.currentId, knownRows, rowsAroundCurrent, removedByReader)
        return state.copy(
            older = older?.let { ReaderSlot.Message(it) } ?: ReaderSlot.LoadingMore.takeIf { source.hasOlder },
            newer = newer?.let { ReaderSlot.Message(it) } ?: ReaderSlot.LoadingMore.takeIf { source.hasNewer },
        )
    }
}
