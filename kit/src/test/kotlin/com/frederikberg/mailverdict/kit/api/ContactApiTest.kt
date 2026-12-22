package com.frederikberg.mailverdict.kit.api

import com.frederikberg.mailverdict.contract.ContactSource
import com.frederikberg.mailverdict.kit.TestServer
import com.frederikberg.mailverdict.kit.auth.AuthMode
import com.frederikberg.mailverdict.kit.net.ApiClient
import com.frederikberg.mailverdict.kit.net.RequestFactory
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ContactApiTest {
    private val server = TestServer()
    private val api = ApiClient(RequestFactory(server.baseUrl, "Test phone") { AuthMode.None }, OkHttpClient())

    @After
    fun stop() = server.close()

    @Test
    fun theSearchAsksForRecentContactsAndReadsOneWithoutAContactId() =
        runBlocking {
            server.script(
                "/api/contacts/search",
                TestServer.json(
                    """[{"contact_id":null,"name":"","email":"bob@example.com","source":"recent","last_exchanged_at":"2026-12-01T09:00:00+00:00"}]""",
                ),
            )

            val hits = api.searchContacts("bo")

            assertEquals(
                "true",
                server
                    .requestsTo("/api/contacts/search")
                    .single()
                    .url
                    .queryParameter("recent"),
            )
            assertNull(hits.single().contactId)
            assertEquals(ContactSource.Recent, hits.single().source)
        }

    /** A server answers JSON `null` for an address no contact carries: that is "none", not a failure. */
    @Test
    fun resolvingAnAddressNoContactCarriesAnswersNull() =
        runBlocking {
            server.script("/api/contacts/resolve", TestServer.json("null"))

            assertNull(api.resolveContact("nobody@example.com"))
            assertEquals(
                "nobody@example.com",
                server
                    .requestsTo("/api/contacts/resolve")
                    .single()
                    .url
                    .queryParameter("email"),
            )
        }

    @Test
    fun aBlankContactSearchIsNotSent() =
        runBlocking {
            server.script("/api/contacts", TestServer.json("""{"contacts":[],"has_more":false}"""))

            api.listContacts(query = "  ")

            assertNull(
                server
                    .requestsTo("/api/contacts")
                    .single()
                    .url
                    .queryParameter("q"),
            )
        }
}
