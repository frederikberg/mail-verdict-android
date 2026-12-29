package com.frederikberg.mailverdict.kit.ai

import com.frederikberg.mailverdict.contract.AiProvider
import com.frederikberg.mailverdict.contract.AiPurpose
import com.frederikberg.mailverdict.kit.OidcFixtures
import com.frederikberg.mailverdict.kit.TestServer
import com.frederikberg.mailverdict.kit.net.ApiClient
import com.frederikberg.mailverdict.kit.net.RequestFactory
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class AiProvidersStoreTest {
    private val server = TestServer()
    private val store =
        AiProvidersStore(
            ApiClient(RequestFactory(server.baseUrl, "Test phone") { OidcFixtures.mode("t") }, OkHttpClient()),
        )
    private val path = "/api/me/ai-providers"

    @After
    fun stop() = server.close()

    private fun list(
        address: String,
        agreed: String,
    ) = TestServer.json("""[{"address":"$address","name":null,"purposes":["search"],"agreed":$agreed}]""")

    /** The operator moved the provider while the question stood: the answer is refused and the new one is asked. */
    @Test
    fun anAnswerTheServerRefusesReadsTheProvidersAgain(): Unit =
        runBlocking {
            server.script(path, list("old.example.org", "null"))
            store.load()
            server.script(path, TestServer.jsonError(409, "provider_changed"), list("new.example.org", "null"))

            assertFalse(store.answer(store.state.value.open, agreed = true))

            assertEquals(
                listOf("new.example.org"),
                store.state.value.open
                    .map(AiProvider::address),
            )
            assertEquals(AiProvidersStore.NOT_SAVED, store.state.value.problem)
        }

    @Test
    fun aNoLeavesNothingOpenAndTheFeatureWithoutAgreement(): Unit =
        runBlocking {
            server.script(path, list("ai.example.org", "null"), list("ai.example.org", "false"))
            store.load()

            store.answer(store.state.value.open, agreed = false)

            assertEquals(emptyList<AiProvider>(), store.state.value.open)
            assertEquals(
                1,
                store.state.value
                    .withoutAgreement(AiPurpose.Search)
                    .size,
            )
            assertEquals(
                """{"answers":{"ai.example.org":false}}""",
                server
                    .requestsTo(path)
                    .last()
                    .body
                    ?.utf8(),
            )
        }
}
