package com.frederikberg.mailverdict.kit.contacts

import com.frederikberg.mailverdict.kit.TestServer
import com.frederikberg.mailverdict.kit.auth.AuthMode
import com.frederikberg.mailverdict.kit.net.ApiClient
import com.frederikberg.mailverdict.kit.net.ApiError
import com.frederikberg.mailverdict.kit.net.RequestFactory
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ApiContactBookSourceTest {
    private val server = TestServer()
    private val source =
        ApiContactBookSource(ApiClient(RequestFactory(server.baseUrl, "Test phone") { AuthMode.None }, OkHttpClient()))

    @After
    fun stop() = server.close()

    @Test
    fun theFirstPageCarriesTheTotalAndTheTokenTheChangesAreAskedWith() =
        runBlocking {
            server.script(
                "/api/contacts/list",
                TestServer.json(
                    """{"contacts":[],"has_more":true,"next_cursor":"k1","total":1180,"sync_token":"t1"}""",
                ),
            )
            server.script(
                "/api/contacts/changes",
                TestServer.json("""{"changed":[],"removed":["c9"],"sync_token":"t2"}"""),
            )

            val page = source.page(null)
            val changes = source.changes(page.syncToken!!)

            assertEquals(1180, page.total)
            assertEquals(
                "t1",
                server
                    .requestsTo("/api/contacts/changes")
                    .single()
                    .url
                    .queryParameter("since"),
            )
            assertEquals(listOf("c9"), changes?.removed)
            assertEquals("t2", changes?.syncToken)
        }

    /** 410 and 400 both mean "read everything again"; a refusal of another kind is a failed refresh. */
    @Test
    fun aGoneOrUnknownTokenAsksForTheWholeBookAndOtherRefusalsFail() =
        runBlocking {
            server.script("/api/contacts/changes", TestServer.jsonError(410, "Read the whole list again"))
            assertNull(source.changes("old"))

            server.script("/api/contacts/changes", TestServer.jsonError(400, "Unknown token"))
            assertNull(source.changes("forged"))

            server.script("/api/contacts/changes", TestServer.jsonError(403, "Not allowed"))
            val refused = runCatching { source.changes("t") }.exceptionOrNull()
            assertTrue("$refused", refused is ApiError)
        }
}
