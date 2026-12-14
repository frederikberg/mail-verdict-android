package com.frederikberg.mailverdict.kit.accounts

import com.frederikberg.mailverdict.kit.TestServer
import com.frederikberg.mailverdict.kit.auth.AuthMode
import com.frederikberg.mailverdict.kit.net.ApiClient
import com.frederikberg.mailverdict.kit.net.RequestFactory
import com.frederikberg.mailverdict.kit.net.WriteOutcome
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

class ImageExceptionsStoreTest {
    private val server = TestServer()

    @After
    fun stop() = server.close()

    private val store =
        ImageExceptionsStore(
            ApiClient(RequestFactory(server.baseUrl, "Test phone") { AuthMode.None }, OkHttpClient()),
            "a1",
        )

    private fun exception(
        id: String,
        type: String,
        value: String,
    ) = """{"id":"$id","type":"$type","value":"$value","created_at":"2026-11-02T08:00:00+00:00"}"""

    private val ids get() =
        store.state.value.exceptions
            .map { it.id }

    private fun serve() =
        server.script(
            "/api/accounts/a1/image-exceptions",
            TestServer.json(
                "[${exception("x1", "domain", "news.example")},${exception("x2", "sender", "a@shop.example")}]",
            ),
        )

    @Test
    fun deletingOneRemovesThatRowOnceTheServerAgreedAndLeavesTheOthers() =
        runBlocking {
            serve()
            store.load()
            server.script("/api/accounts/a1/image-exceptions/x1", MockResponse.Builder().code(204).build())
            val outcome =
                store.delete(
                    store.state.value.exceptions
                        .first(),
                )

            assertEquals(WriteOutcome.Done, outcome)
            assertEquals("DELETE", server.requestsTo("/api/accounts/a1/image-exceptions/x1").single().method)
            assertEquals(listOf("x2"), ids)
        }

    @Test
    fun aRefusedDeletionKeepsTheRowAndSaysWhy() =
        runBlocking {
            serve()
            store.load()
            server.script("/api/accounts/a1/image-exceptions/x2", TestServer.jsonError(404, "already gone"))
            val outcome =
                store.delete(
                    store.state.value.exceptions
                        .last(),
                )

            assertEquals(WriteOutcome.Failed("already gone", 404), outcome)
            assertEquals(listOf("x1", "x2"), ids)
        }
}
