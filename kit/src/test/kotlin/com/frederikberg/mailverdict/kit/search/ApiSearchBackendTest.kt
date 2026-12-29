package com.frederikberg.mailverdict.kit.search

import com.frederikberg.mailverdict.contract.ContractJson
import com.frederikberg.mailverdict.contract.SearchRequest
import com.frederikberg.mailverdict.kit.OidcFixtures
import com.frederikberg.mailverdict.kit.TestServer
import com.frederikberg.mailverdict.kit.auth.AuthMode
import com.frederikberg.mailverdict.kit.net.ApiClient
import com.frederikberg.mailverdict.kit.net.RequestFactory
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class ApiSearchBackendTest {
    private val server = TestServer()

    @After
    fun stop() = server.close()

    private val backend =
        ApiSearchBackend(
            ApiClient(RequestFactory(server.baseUrl, "Test phone") { AuthMode.None }, OkHttpClient()),
            now = { Instant.parse("2026-11-14T10:30:00Z") },
            zone = { ZoneId.of("UTC") },
        )

    private fun result(
        id: String,
        extra: String = "",
    ) = """{"id":"$id","account_id":"a","folder_id":"f","thread_id":"t","mirrored_at":"2026-11-01T00:00:00Z",
        |"has_attachments":false$extra}
        """.trimMargin()

    @Test
    fun aTextSearchSendsFieldsFoldersAndTheResolvedWindow() {
        server.script(
            "/api/search",
            TestServer.json(
                """{"query":"x","results":[${result("1")}],"total":1,"has_more":true,"next_cursor":"c9"}""",
            ),
        )
        val outcome =
            runBlocking {
                backend.search(
                    SearchContext(
                        query = " invoice ",
                        accountId = "acc",
                        folderIds = listOf("f1", "f2"),
                        fields = listOf(SearchField.Subject, SearchField.From),
                        timeWindow = TimeWindow.Last7Days,
                    ),
                    before = "c8",
                )
            }
        val request = server.requestsTo("/api/search").single()
        assertEquals(null, request.url.query)
        assertEquals(
            SearchRequest(
                q = "invoice",
                accountId = "acc",
                folderIds = listOf("f1", "f2"),
                fields = listOf("subject", "from"),
                receivedAfter = "2026-11-07T10:30:00Z",
                receivedBefore = "2026-11-14T10:30:00Z",
                before = "c8",
            ),
            ContractJson.decodeFromString(SearchRequest.serializer(), OidcFixtures.bodyOf(request)),
        )
        outcome as SearchOutcome.Page
        assertEquals("c9", outcome.nextCursor)
        assertTrue(outcome.hasMore)
        assertEquals(null, outcome.hits.single().tier)
    }

    @Test
    fun aSemanticSearchKeepsTheTierOfEachHitAndNeverPages() {
        server.script(
            "/api/embeddings/search",
            TestServer.json(
                """{"query":"x","model":"m","results":[${result(
                    "1",
                    ""","tier":1""",
                )},${result("2", ""","tier":2""")}]}""",
            ),
        )
        val outcome =
            runBlocking { backend.search(SearchContext(mode = SearchMode.Semantic, query = "contract"), null) }
        outcome as SearchOutcome.Page
        assertEquals(listOf(1, 2), outcome.hits.map { it.tier })
        assertEquals(false, outcome.hasMore)
        // The server refuses a field it does not know, and a search by meaning has none to name.
        val body = OidcFixtures.bodyOf(server.requestsTo("/api/embeddings/search").single())
        assertEquals("""{"q":"contract"}""", body)
    }

    @Test
    fun aServerWithoutAnEmbeddingProviderIsTheSemanticFallbackCase() {
        server.script("/api/embeddings/search", TestServer.jsonError(503, "semantic_unavailable"))
        val outcome =
            runBlocking { backend.search(SearchContext(mode = SearchMode.Semantic, query = "contract"), null) }
        outcome as SearchOutcome.Failure
        assertTrue(outcome.semanticUnavailable)
    }

    @Test
    fun aSearchThatDoesNotAnswerIsAnOrdinaryFailureInPlainWords() {
        server.script("/api/search", TestServer.jsonError(503, "search_unavailable"))
        server.script("/api/embeddings/search", TestServer.jsonError(503, "search_unavailable"))
        for (mode in SearchMode.entries) {
            val outcome = runBlocking { backend.search(SearchContext(mode = mode, query = "invoice"), null) }
            outcome as SearchOutcome.Failure
            assertEquals(false, outcome.semanticUnavailable)
            assertEquals("The search does not answer right now. Try again in a moment.", outcome.message)
        }
    }
}
