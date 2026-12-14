package com.frederikberg.mailverdict.kit.reader

import com.frederikberg.mailverdict.kit.search.SearchContext
import com.frederikberg.mailverdict.kit.search.SearchHit
import com.frederikberg.mailverdict.kit.search.SearchOutcome
import com.frederikberg.mailverdict.kit.search.SearchStore
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SearchSourceTest {
    private fun hit(id: String) =
        SearchHit(id, "a", "f-$id", "t-$id", "Subject $id", null, null, false, false, false, false, null, null, null)

    /** Search is asked again on every mail event; one that fails under the reader must not move it off its message. */
    @Test
    fun aSearchAskedAgainThatFailsLeavesTheReaderWhereItWas() =
        runTest {
            var failing = false
            val store =
                SearchStore({ _, _ ->
                    if (failing) {
                        SearchOutcome.Failure("The server could not be reached.", semanticUnavailable = false)
                    } else {
                        SearchOutcome.Page(listOf(hit("a"), hit("b"), hit("c")), false, null, 3)
                    }
                }, this)
            store.updateContext(SearchContext(query = "invoice"))
            advanceUntilIdle()
            val paging = ReaderPagingStore("b", SearchSource(store))

            failing = true
            store.runSearch()
            advanceUntilIdle()
            assertTrue(
                "the failed run emptied the results",
                store.state.value.results
                    .isEmpty(),
            )

            assertNull(paging.refresh())
            assertEquals("b", paging.currentId)
            assertEquals("c", paging.state.value.olderId)
            assertEquals("a", paging.state.value.newerId)
        }
}
