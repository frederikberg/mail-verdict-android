package com.frederikberg.mailverdict.kit.reader

import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderPagingTest {
    private class Source(
        override var rowIds: List<String>,
        var olderPages: MutableList<List<String>> = mutableListOf(),
    ) : ReaderListSource {
        override val hasOlder: Boolean get() = olderPages.isNotEmpty()
        override val hasNewer = false
        override val changes = emptyFlow<Unit>()

        override suspend fun loadOlder() {
            if (olderPages.isNotEmpty()) rowIds = rowIds + olderPages.removeAt(0)
        }

        override suspend fun loadNewer() = Unit

        override fun folderIds(messageId: String) = setOf("f")
    }

    @Test
    fun olderIsTheNextRowDownAndNewerTheOneAbove() {
        val (older, newer) = ReaderNeighbours.of("c", listOf("a", "b", "c", "d", "e"), emptyList(), emptySet())
        assertEquals("d", older)
        assertEquals("b", newer)
    }

    @Test
    fun aCurrentRowThatLeftTheListFindsItsNearestSurvivors() {
        val (older, newer) =
            ReaderNeighbours.of("c", listOf("a", "d", "e"), listOf("a", "b", "c", "d", "e"), emptySet())
        assertEquals("d", older)
        assertEquals("a", newer)
    }

    @Test
    fun removingTheCurrentMessageMovesOnInTheDirectionLastPaged() {
        val store = ReaderPagingStore("c", Source(listOf("a", "b", "c")))
        assertTrue(store.move(PageDirection.Newer))
        assertEquals(ReaderRemoval.Advance("a", PageDirection.Newer), store.remove("b"))
        assertEquals("a", store.currentId)
    }

    @Test
    fun atTheEndOfTheListItFallsBackToTheOtherSide() {
        val store = ReaderPagingStore("c", Source(listOf("a", "b", "c")))
        assertEquals(ReaderRemoval.Advance("b", PageDirection.Newer), store.remove("c"))
    }

    @Test
    fun removingTheOnlyMessageCloses() {
        assertEquals(ReaderRemoval.Exhausted, ReaderPagingStore("a", Source(listOf("a"))).remove("a"))
    }

    /** In search every mail has a row of its own: the mails of the conversation just archived are not gone through. */
    @Test
    fun aConversationTakenAsAWholeIsLeftBehindWithAllItsMails() {
        val store = ReaderPagingStore("b", Source(listOf("a", "b", "c", "d", "e")))
        assertEquals(ReaderRemoval.Advance("e", PageDirection.Older), store.remove("b", along = setOf("b", "c", "d")))
        val alone = ReaderPagingStore("b", Source(listOf("a", "b", "c")))
        assertEquals(ReaderRemoval.Exhausted, alone.remove("b", along = setOf("a", "b", "c")))
    }

    /** The list drops an archived row only once the queue's change reaches it; until then the pager must not page back to it. */
    @Test
    fun aRowTheReaderRemovedIsSkippedBeforeTheListCatchesUpAndBackAfterAnUndo() {
        val source = Source(listOf("a", "b", "c"))
        val store = ReaderPagingStore("a", source)
        store.move(PageDirection.Older)
        assertEquals(ReaderRemoval.Advance("c", PageDirection.Older), store.remove("b"))
        store.refresh()
        assertEquals("a", store.state.value.newerId)

        source.rowIds = listOf("a", "c")
        assertFalse(store.refresh())
        source.rowIds = listOf("a", "b", "c")
        store.refresh()
        assertEquals("b", store.state.value.newerId)
    }

    @Test
    fun theEndOfTheLoadedRowsWaitsForTheNextPage() =
        runBlocking {
            val store = ReaderPagingStore("b", Source(listOf("a", "b"), mutableListOf(listOf("c"))))
            assertEquals(ReaderSlot.LoadingMore, store.state.value.older)
            store.loadMoreIfNeeded()
            assertEquals(ReaderSlot.Message("c"), store.state.value.older)
        }

    /** Somebody is reading it: archived on another device, it stays open, with the neighbours it had. */
    @Test
    fun aMailThatLeftTheListElsewhereStaysOpenAndIsReportedOnce() {
        val source = Source(listOf("a", "b", "c"))
        val store = ReaderPagingStore("b", source)
        source.rowIds = listOf("a", "c")
        assertTrue(store.refresh())
        assertFalse(store.refresh())
        assertEquals("b", store.currentId)
        assertEquals(listOf("a", "c"), listOf(store.state.value.newerId, store.state.value.olderId))
    }

    @Test
    fun theListCatchingUpWithARemovalTheReaderClosedOnIsNotReportedAgain() {
        val source = Source(listOf("a"))
        val store = ReaderPagingStore("a", source)
        assertEquals(ReaderRemoval.Exhausted, store.remove("a"))
        source.rowIds = emptyList()
        assertFalse(store.refresh())
    }

    @Test
    fun withoutASourceThereIsNothingToPageTo() {
        val store = ReaderPagingStore("a", null)
        assertNull(store.state.value.older)
        assertNull(store.state.value.newer)
        assertFalse(store.move(PageDirection.Older))
        assertEquals(listOf<ReaderSlot>(ReaderSlot.Message("a")), store.state.value.pages)
    }
}
