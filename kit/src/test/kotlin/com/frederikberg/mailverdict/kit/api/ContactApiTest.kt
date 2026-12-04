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
            val api = ApiClient(RequestFactory(server.baseUrl, "Test phone") { AuthMode.None }, OkHttpClient())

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
}
