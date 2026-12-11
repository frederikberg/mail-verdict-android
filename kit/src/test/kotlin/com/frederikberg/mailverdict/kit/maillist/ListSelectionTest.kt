package com.frederikberg.mailverdict.kit.maillist

import com.frederikberg.mailverdict.contract.BulkActionKind
import com.frederikberg.mailverdict.contract.BulkScopeFilter
import com.frederikberg.mailverdict.contract.MessageSummary
import com.frederikberg.mailverdict.kit.actions.TriageAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ListSelectionTest {
    private val snapshotAt = "2026-11-01T12:00:00+00:00"

    private fun predicate(
        count: Int = 1000,
        filter: BulkScopeFilter = BulkScopeFilter.All,
    ) = SelectionPredicate("a1", "f1", filter, snapshotAt, count)

    private fun arrivedAfter(n: Int): MessageSummary = message(n).copy(mirroredAt = "2026-11-01T12:00:01+00:00")

    @Test
    fun everythingTheServerCountedIsSelectedWhetherLoadedOrNot() {
        val selection = ListSelection.all(predicate(count = 1000))
        assertEquals(1000, selection.count)
        assertTrue(selection.isSelected(message(1)))
        assertTrue(selection.isSelected(message(2, seen = false)))
    }

    @Test
    fun aRowTheSnapshotDidNotCountOrFromAnotherFolderIsNotSelected() {
        val selection = ListSelection.all(predicate())
        assertFalse("mirrored after the snapshot", selection.isSelected(arrivedAfter(1)))
        assertFalse("another folder", selection.isSelected(message(1, folder = "f2")))
        val unread = ListSelection.all(predicate(filter = BulkScopeFilter.Unread))
        assertFalse("read, in a selection of unread", unread.isSelected(message(1)))
    }

    @Test
    fun untickingAMatchedRowAndTickingOneOutsideChangeTheCountBothWays() {
        var selection = ListSelection.all(predicate(count = 10))
        selection = selection.toggled(message(1))
        assertFalse(selection.isSelected(message(1)))
        assertEquals(9, selection.count)
        selection = selection.toggled(arrivedAfter(2))
        assertTrue(selection.isSelected(arrivedAfter(2)))
        assertEquals(10, selection.count)
        selection = selection.toggled(message(1)).toggled(arrivedAfter(2))
        assertEquals(10, selection.count)
        assertTrue(selection.isSelected(message(1)))
        assertFalse(selection.isSelected(arrivedAfter(2)))
    }

    @Test
    fun anExplicitSelectionIsExactlyTheTickedRows() {
        val ticked = ListSelection.explicit(setOf(id(1), id(2)))
        val selection = ticked.toggled(message(2)).toggled(message(3))
        assertEquals(setOf(id(1), id(3)), selection.selectedAmong(rows(3 downTo 1)))
        assertEquals(2, selection.count)
        assertNull(selection.bulkRequest(TriageAction.Trash, null, true, false))
    }

    @Test
    fun theLoadedSelectedRowsOfAWholeFolderAreTheMatchedOnesNotUnticked() {
        val selection = ListSelection.all(predicate()).toggled(message(2))
        assertEquals(setOf(id(3), id(1)), selection.selectedAmong(rows(3 downTo 1)))
    }

    @Test
    fun theRequestNamesTheSnapshotTheUntickedAndTheTickedOutside() {
        val selection =
            ListSelection
                .all(predicate(count = 10))
                .toggled(message(9))
                .toggled(message(3))
                .toggled(arrivedAfter(5))
        val request = selection.bulkRequest(TriageAction.Move, "f9", confirmCount = true, confirmGlacier = false)!!
        assertEquals(BulkActionKind.Move, request.action)
        assertEquals("f9", request.targetFolderId)
        assertEquals(listOf(id(5)), request.ids)
        assertEquals(listOf(id(3), id(9)).sorted(), request.scope!!.excludeIds)
        assertEquals(snapshotAt, request.scope!!.snapshotAt)
        assertEquals("f1", request.scope!!.folderId)
        assertEquals(9, request.confirmMessageCount)
        val unchecked = selection.bulkRequest(TriageAction.MarkRead, null, confirmCount = false, confirmGlacier = false)
        assertNull(unchecked!!.confirmMessageCount)
    }

    @Test
    fun untickingAConversationRowLeavesOutTheWholeConversationNotOnlyTheMessageItShows() {
        val conversation = message(4, thread = "t-long").copy(threadCount = 3)
        val selection = ListSelection.all(predicate(count = 10).copy(threaded = true)).toggled(conversation)

        assertFalse(selection.isSelected(conversation))
        assertEquals(7, selection.count)
        val request = selection.bulkRequest(TriageAction.Move, "f9", confirmCount = true, confirmGlacier = false)!!
        assertEquals(listOf("t-long"), request.scope!!.excludeThreadIds)
        assertEquals("the unticked row's id goes beside its conversation", listOf(id(4)), request.scope!!.excludeIds)
        assertEquals(7, request.confirmMessageCount)
        assertEquals(10, selection.toggled(conversation).count)
    }

    @Test
    fun everyActionTheMenusOfferIsAKindTheServerKnows() {
        for (action in TriageAction.entries) assertTrue(action.raw, BulkActionKind(action.raw).isKnown)
    }
}
