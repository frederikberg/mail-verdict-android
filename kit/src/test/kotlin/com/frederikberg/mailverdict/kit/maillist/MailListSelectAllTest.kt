package com.frederikberg.mailverdict.kit.maillist

import com.frederikberg.mailverdict.contract.BulkActionKind
import com.frederikberg.mailverdict.contract.BulkActionResponse
import com.frederikberg.mailverdict.contract.BulkScopeFilter
import com.frederikberg.mailverdict.contract.SelectionSnapshotResponse
import com.frederikberg.mailverdict.kit.actions.UiAction
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MailListSelectAllTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val folder = ListScope.Folder("a1", "f1")

    @After
    fun stop() = scope.cancel()

    private fun <T> eventually(block: suspend CoroutineScope.() -> T): T =
        runBlocking { withTimeout(10_000) { block() } }

    /** A folder of 200 messages the store has loaded 50 of. */
    private fun backend(total: Int = 200) =
        FakeMailListBackend(rows(total downTo 1)).also {
            it.snapshot = SelectionSnapshotResponse(total, "2026-11-01T12:00:00+00:00")
        }

    private suspend fun opened(
        backend: FakeMailListBackend,
        listScope: ListScope = folder,
    ) = MailListStore(listScope, backend, scope).also { it.start() }

    @Test
    fun selectAllCountsTheWholeFolderOnTheServerNotTheLoadedRows() =
        eventually {
            val backend = backend(200)
            val store = opened(backend)
            assertEquals(MailListWindow.PAGE_SIZE, store.state.value.rows.size)
            store.startSelecting()
            store.selectAll()
            val state = store.state.value
            assertEquals(listOf(BulkScopeFilter.All), backend.mints)
            assertEquals(200, state.selectionCount)
            assertNotNull(state.wholeSelection)
            assertEquals(MailListWindow.PAGE_SIZE, state.selectedIds.size)
        }

    @Test
    fun underTheUnreadFilterSelectAllIsOfTheUnreadOnes() =
        eventually {
            val backend = backend(20)
            val store = opened(backend)
            store.setUnreadOnly(true)
            store.selectAll()
            assertEquals(listOf(BulkScopeFilter.Unread), backend.mints)
        }

    @Test
    fun aRowTickedOffAfterSelectAllLeavesTheCountOneLowerAndRowsStillLoadingJoinTheSelection() =
        eventually {
            val backend = backend(200)
            val store = opened(backend)
            store.selectAll()
            store.toggleSelection(id(200))
            assertEquals(199, store.state.value.selectionCount)
            assertFalse(id(200) in store.state.value.selectedIds)
            store.loadOlder()
            assertEquals(199, store.state.value.selectionCount)
            assertTrue("a row paged in after Select All is in it", id(120) in store.state.value.selectedIds)
        }

    @Test
    fun anActionOnTheWholeSelectionIsOneServerResolvedRequestAndTheListIsReadAgain() =
        eventually {
            val backend = backend(200)
            val store = opened(backend)
            store.selectAll()
            store.toggleSelection(id(200))
            val reads = backend.calls.size
            store.performOnWholeSelection(UiAction.Delete)
            val request = backend.bulkActions.single()
            assertEquals(BulkActionKind.Trash, request.action)
            // The list groups by conversation, so the unticked row leaves out its conversation.
            assertEquals(listOf("t200"), request.scope!!.excludeThreadIds)
            assertEquals(199, request.confirmMessageCount)
            assertNull("nothing is sent as ids when nothing was ticked outside", request.ids)
            assertTrue("the list is read from the newest edge again", backend.calls.size > reads)
            assertFalse(store.state.value.isSelecting)
        }

    @Test
    fun aRefusedActionSaysSoAndLeavesNothingSelected() =
        eventually {
            val backend = backend(200)
            backend.bulkResponse =
                BulkActionResponse("trash", success = false, affectedCount = 0, errors = listOf("too many"))
            val store = opened(backend)
            store.selectAll()
            store.performOnWholeSelection(UiAction.Delete)
            assertEquals("Could not delete: too many", store.state.value.notice)
            assertEquals(0, store.state.value.selectionCount)
        }

    @Test
    fun aCountThatCouldNotBeMintedSaysSoAndSelectsNothing() =
        eventually {
            val backend = backend(200)
            backend.snapshot = null
            val store = opened(backend)
            store.selectAll()
            val notice = store.state.value.notice
            assertTrue(notice, notice!!.startsWith("Could not select all"))
            assertNull(store.state.value.wholeSelection)
            assertEquals(0, store.state.value.selectionCount)
        }

    @Test
    fun aSelectAllThatLandsAfterTheListChangedSelectsNothing() =
        eventually {
            val backend = backend(200)
            val store = opened(backend)
            val gate = CompletableDeferred<Unit>()
            backend.beforeMint = { gate.await() }
            val pending = async { store.selectAll() }
            while (backend.mints.isEmpty()) delay(5)
            store.setUnreadOnly(true)
            gate.complete(Unit)
            pending.await()
            assertNull(store.state.value.wholeSelection)
            assertFalse(store.state.value.isSelecting)
        }

    @Test
    fun aUnifiedViewHasNoSingleFolderSoSelectAllTicksTheLoadedRows() =
        eventually {
            val backend = backend(200)
            val store = opened(backend, ListScope.Unified("v1", "Inboxes"))
            store.selectAll()
            assertTrue("no count is minted", backend.mints.isEmpty())
            assertNull(store.state.value.wholeSelection)
            assertEquals(MailListWindow.PAGE_SIZE, store.state.value.selectionCount)
        }
}
