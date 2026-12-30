package com.frederikberg.mailverdict.kit.spamreview

import com.frederikberg.mailverdict.kit.TestServer
import com.frederikberg.mailverdict.kit.auth.AuthMode
import com.frederikberg.mailverdict.kit.net.ApiClient
import com.frederikberg.mailverdict.kit.net.RequestFactory
import com.frederikberg.mailverdict.kit.net.WriteOutcome
import com.frederikberg.mailverdict.kit.reader.PageDirection
import com.frederikberg.mailverdict.kit.reader.ReaderPagingStore
import com.frederikberg.mailverdict.kit.reader.ReaderRemoval
import com.frederikberg.mailverdict.kit.reader.SpamReviewSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class SpamReviewStoreTest {
    private val server = TestServer()

    @After
    fun stop() = server.close()

    private val store =
        SpamReviewStore(
            ApiClient(RequestFactory(server.baseUrl, "Test phone") { AuthMode.None }, OkHttpClient()),
            CoroutineScope(Dispatchers.Unconfined),
        )

    private fun item(id: String) =
        """{"message_id":"$id","account_id":"a1","folder_id":"f1","is_junk":false,"subject":"Prize $id",
        |"from_addr":"win@example.org","verdict_id":"v-$id","verdict_created_at":"2026-11-19T07:40:00+00:00"}
        """.trimMargin()

    private fun serve(
        vararg ids: String,
        hasMore: Boolean = false,
    ) = server.script(
        "/api/verdicts/spam-review",
        TestServer.json(
            """{"items":[${ids.joinToString(",") { item(it) }}],"has_more":$hasMore,
            |"next_cursor":${if (hasMore) "\"v-${ids.last()}\"" else "null"}}
            """.trimMargin(),
        ),
    )

    private fun accept(id: String) =
        server.script(
            "/api/mails/$id/feedback",
            TestServer.json("""{"success":true,"message_id":"$id","is_spam":true}"""),
        )

    private val ids get() =
        store.state.value.items
            .map { it.messageId }

    @Test
    fun aRefusedRulingKeepsTheRowAndSaysWhy() =
        runBlocking {
            serve("m1", "m2")
            store.load()
            server.script("/api/mails/m1/feedback", TestServer.jsonError(400, "No inbox folder found for this account"))

            val outcome = store.decide(store.state.value.items[0], isSpam = false)

            assertEquals(WriteOutcome.Failed("No inbox folder found for this account", 400), outcome)
            assertEquals(listOf("m1", "m2"), ids)
        }

    @Test
    fun rulingEveryRowLeavesOnlyTheRefusedOnesListed() =
        runBlocking {
            serve("m1", "m2", "m3", "m4", "m5")
            store.load()
            listOf("m1", "m2", "m4", "m5").forEach(::accept)
            server.script("/api/mails/m3/feedback", TestServer.jsonError(500, "boom"))

            val result = store.decideAll(isSpam = true)

            assertEquals(SpamReviewBulkResult(succeeded = 4, failed = 1), result)
            assertEquals(listOf("m3"), ids)
            assertEquals(5, server.requests.count { it.url.encodedPath.endsWith("/feedback") })
        }

    /** Reading the queue again after a second page must not cut it back to the first page under the reader. */
    @Test
    fun readingAgainAfterASecondPageAsksForEverythingLoaded() =
        runBlocking {
            serve(*(1..50).map { "m$it" }.toTypedArray(), hasMore = true)
            store.load()
            serve(*(51..70).map { "m$it" }.toTypedArray())
            store.loadMore()
            assertEquals(70, ids.size)

            store.load()

            assertEquals(
                "70",
                server
                    .requestsTo("/api/verdicts/spam-review")
                    .last()
                    .url
                    .queryParameter("limit"),
            )
        }

    /** A ruling made in the reader takes the row out of the queue at once, and the reader moves on to the next one. */
    @Test
    fun aRulingInTheReaderMovesItOnToTheNextRow() =
        runBlocking {
            serve("m1", "m2", "m3")
            store.load()
            val source = SpamReviewSource(store)
            val paging = ReaderPagingStore("m2", source)

            source.didRule("m2")

            paging.refresh()
            assertFalse("m2" in source.rowIds)
            assertEquals(ReaderRemoval.Advance("m3", PageDirection.Older), paging.remove("m2"))
            assertEquals(listOf("m1", "m3"), ids)
        }
}
