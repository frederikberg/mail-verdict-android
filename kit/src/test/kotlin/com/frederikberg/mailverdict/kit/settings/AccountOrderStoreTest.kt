package com.frederikberg.mailverdict.kit.settings

import com.frederikberg.mailverdict.kit.TestServer
import com.frederikberg.mailverdict.kit.auth.AuthMode
import com.frederikberg.mailverdict.kit.net.ApiClient
import com.frederikberg.mailverdict.kit.net.RequestFactory
import com.frederikberg.mailverdict.kit.net.WriteOutcome
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

class AccountOrderStoreTest {
    private val server = TestServer()
    private val store =
        AccountOrderStore(
            ApiClient(RequestFactory(server.baseUrl, "Test phone") { AuthMode.None }, okhttp3.OkHttpClient()),
        )

    @After
    fun stop() = server.close()

    private fun account(id: String) =
        """{"id":"$id","name":"Account $id","imap_host":"h","imap_port":993,"imap_user":"$id@example.com",
        |"created_at":"2026-01-01T00:00:00+00:00","updated_at":"2026-01-01T00:00:00+00:00"}
        """.trimMargin()

    private fun serve(vararg order: String) {
        server.script(
            "/api/accounts",
            TestServer.json("[${listOf("a1", "a2", "a3").joinToString(",") { account(it) }}]"),
        )
        server.script("/api/account-order", TestServer.json("""{"order":[${order.joinToString(",") { "\"$it\"" }}]}"""))
    }

    @Test
    fun theSavedOrderComesFirstAndAnAccountAddedSinceFollowsAsListed() =
        runBlocking {
            serve("a3", "gone", "a1")
            store.load()

            assertEquals(
                listOf("a3", "a1", "a2"),
                store.state.value.accounts
                    .map { it.id },
            )
        }

    @Test
    fun movingSavesEveryAccountInTheNewOrder() =
        runBlocking {
            serve("a1", "a2", "a3")
            store.load()

            val outcome = store.move("a3", 0)

            assertEquals(WriteOutcome.Done, outcome)
            assertEquals(
                listOf("a3", "a1", "a2"),
                store.state.value.accounts
                    .map { it.id },
            )
            val sent = server.requestsTo("/api/account-order").last { it.method == "PUT" }
            assertEquals(
                listOf("a3", "a1", "a2"),
                Json
                    .parseToJsonElement(
                        sent.body!!.utf8(),
                    ).jsonObject["order"]!!
                    .jsonArray
                    .map { (it as JsonPrimitive).content },
            )
        }

    @Test
    fun aRefusedMoveShowsTheSavedOrderAgain() =
        runBlocking {
            serve("a1", "a2", "a3")
            store.load()
            // The write is refused; the read that follows it answers the saved order.
            server.script(
                "/api/account-order",
                TestServer.jsonError(500, "database is down"),
                TestServer.json("""{"order":["a1","a2","a3"]}"""),
            )

            val outcome = store.move("a3", 0)

            assertEquals(WriteOutcome.Failed("database is down", 500), outcome)
            assertEquals(
                listOf("a1", "a2", "a3"),
                store.state.value.accounts
                    .map { it.id },
            )
        }
}
