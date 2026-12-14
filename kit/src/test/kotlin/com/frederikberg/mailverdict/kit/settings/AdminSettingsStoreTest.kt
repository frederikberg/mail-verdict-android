package com.frederikberg.mailverdict.kit.settings

import com.frederikberg.mailverdict.kit.TestServer
import com.frederikberg.mailverdict.kit.auth.AuthMode
import com.frederikberg.mailverdict.kit.net.ApiClient
import com.frederikberg.mailverdict.kit.net.RequestFactory
import com.frederikberg.mailverdict.kit.net.WriteOutcome
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AdminSettingsStoreTest {
    private val server = TestServer()

    @After
    fun stop() = server.close()

    private fun store(category: AdminSettingsCategory) =
        AdminSettingsStore(
            ApiClient(RequestFactory(server.baseUrl, "Test phone") { AuthMode.None }, OkHttpClient()),
            category,
        )

    private val ai =
        """{"id":"x","category":"ai","zeta":1.0,"model":"gpt-6-luna","provider":"openai","reasoning_effort":"none",
        |"max_tokens":1024,"base_url":null,"openai_api_key_configured":true,"openai_api_key_hint":"ab12",
        |"anthropic_api_key_configured":false,"anthropic_api_key_hint":null,"custom_api_key_configured":false,
        |"custom_api_key_hint":null,"alpha":{"b":1}}
        """.trimMargin()

    private fun put(path: String): JsonObject =
        Json
            .parseToJsonElement(
                server
                    .requestsTo(path)
                    .last { it.method == "PUT" }
                    .body!!
                    .utf8(),
            ).jsonObject

    @Test
    fun theFormListsLabelledKeysInTheWebsOrderThenTheRestAlphabeticallyWithoutWhatTheServerComputes() =
        runBlocking {
            server.script("/api/settings/ai", TestServer.json(ai))
            val store = store(AdminSettingsCategory.Ai)
            store.load()

            val state = store.state.value
            val keys = state.fields.map { it.key }
            // Labelled keys keep the web's order, then every other key alphabetically; computed ones are not fields.
            assertEquals(listOf("alpha", "zeta"), keys.takeLast(2))
            assertEquals(
                setOf("provider", "model", "reasoning_effort", "max_tokens", "base_url"),
                keys.dropLast(2).toSet(),
            )
            assertTrue(
                keys.indexOf("provider") < keys.indexOf("model") && keys.indexOf("model") < keys.indexOf("max_tokens"),
            )
            assertEquals(ProviderKeyStatus(true, "ab12"), state.providers[SettingsProvider.OpenAi])
            assertEquals(ProviderKeyStatus(false, null), state.providers[SettingsProvider.Anthropic])
            assertTrue(state.hasLoaded)
        }

    @Test
    fun aValueIsTypedByItsLiteralSoOnePointZeroStaysAFraction() =
        runBlocking {
            server.script("/api/settings/ai", TestServer.json(ai))
            val store = store(AdminSettingsCategory.Ai)
            store.load()

            val byKey =
                store.state.value.fields
                    .associate { it.key to it.value }
            assertEquals(AdminValue.Fraction(1.0), byKey["zeta"])
            assertEquals(AdminValue.Whole(1024), byKey["max_tokens"])
            assertEquals(AdminValue.Unset, byKey["base_url"])
            assertTrue(byKey["alpha"] is AdminValue.Structure)
            assertEquals(JsonPrimitive(1.0), AdminValue.Fraction(1.0).toJson())
        }

    @Test
    fun semanticDropsTheFieldsTheBackfillManages() =
        runBlocking {
            server.script(
                "/api/settings/semantic",
                TestServer.json(
                    """{"provider":"openai","active_model":"m","active_provider":"openai","active_base_url":null}""",
                ),
            )
            val store = store(AdminSettingsCategory.Semantic)
            store.load()

            assertEquals(
                listOf("provider"),
                store.state.value.fields
                    .map { it.key },
            )
        }

    @Test
    fun aChangeIsSentAloneAndTheServersAnswerReplacesWhatShows() =
        runBlocking {
            server.script("/api/settings/ai", TestServer.json(ai))
            val store = store(AdminSettingsCategory.Ai)
            store.load()
            server.script("/api/settings/ai", TestServer.json(ai.replace("1024", "2048")))

            val outcome = store.update("max_tokens", AdminValue.Whole(2000))

            assertEquals(WriteOutcome.Done, outcome)
            assertEquals(
                """{"data":{"max_tokens":2000}}""",
                server.requests
                    .last { it.method == "PUT" }
                    .body!!
                    .utf8(),
            )
            assertEquals(
                AdminValue.Whole(2048),
                store.state.value.fields
                    .first { it.key == "max_tokens" }
                    .value,
            )
        }

    @Test
    fun aRefusedChangePutsTheOldValueBackAndSaysWhy() =
        runBlocking {
            server.script("/api/settings/ai", TestServer.json(ai))
            val store = store(AdminSettingsCategory.Ai)
            store.load()
            server.script("/api/settings/ai", TestServer.jsonError(400, "provider is custom but base_url is empty"))

            val outcome = store.update("provider", AdminValue.Text("custom"))

            assertEquals(WriteOutcome.Failed("provider is custom but base_url is empty", 400), outcome)
            assertEquals(
                AdminValue.Text("openai"),
                store.state.value.fields
                    .first { it.key == "provider" }
                    .value,
            )
        }

    @Test
    fun structureThatIsNotJsonIsRefusedBeforeAnythingIsSent() =
        runBlocking {
            server.script("/api/settings/ai", TestServer.json(ai))
            val store = store(AdminSettingsCategory.Ai)
            store.load()
            val sent = server.requests.size

            val outcome = store.update("alpha", AdminValue.Structure("{not json"))

            assertTrue(outcome is WriteOutcome.Failed)
            assertEquals(sent, server.requests.size)
        }

    @Test
    fun anotherProviderBringsAnEffortItAcceptsInTheSameWrite() =
        runBlocking {
            server.script("/api/settings/ai", TestServer.json(ai))
            val store = store(AdminSettingsCategory.Ai)
            store.load()
            server.script(
                "/api/settings/ai",
                TestServer.json(
                    ai.replace("openai\",\"reasoning_effort\":\"none", "anthropic\",\"reasoning_effort\":\"low"),
                ),
            )

            store.changeProvider("provider", "anthropic")

            assertEquals(
                JsonObject(mapOf("provider" to JsonPrimitive("anthropic"), "reasoning_effort" to JsonPrimitive("low"))),
                put("/api/settings/ai")["data"]!!.jsonObject,
            )
        }

    @Test
    fun anEffortTheNewProviderAcceptsIsLeftAlone() {
        assertEquals("medium", AdminProviders.effortAfterChange("medium", "anthropic"))
        assertEquals("low", AdminProviders.effortAfterChange("none", "anthropic"))
        assertEquals("none", AdminProviders.effortAfterChange("none", "custom"))
        assertNull(AdminProviders.effortAfterChange(null, "fake"))
        assertEquals("decide_reasoning_effort", AdminProviders.effortKey("decide_provider"))
        assertEquals("reasoning_effort", AdminProviders.effortKey("provider"))
    }

    @Test
    fun theAssistantOffersTheServersFourProvidersAndEmbeddingsNotAnthropic() {
        assertEquals(
            listOf("openai", "anthropic", "custom", "fake"),
            AdminProviders.options(AdminSettingsCategory.Assistant).map { it.value },
        )
        assertFalse(AdminProviders.options(AdminSettingsCategory.Semantic).any { it.value == "anthropic" })
    }

    @Test
    fun aProviderKeyIsSentAloneAndOnlyItsStatusComesBack() =
        runBlocking {
            server.script("/api/settings/ai", TestServer.json(ai))
            val store = store(AdminSettingsCategory.Ai)
            store.load()
            server.script(
                "/api/settings/ai",
                TestServer.json(
                    ai.replace(
                        "\"anthropic_api_key_configured\":false,\"anthropic_api_key_hint\":null",
                        "\"anthropic_api_key_configured\":true,\"anthropic_api_key_hint\":\"zz99\"",
                    ),
                ),
            )

            val outcome = store.setProviderKey(SettingsProvider.Anthropic, "k-1")

            assertEquals(WriteOutcome.Done, outcome)
            assertEquals(
                """{"data":{"anthropic_api_key":"k-1"}}""",
                server.requests
                    .last { it.method == "PUT" }
                    .body!!
                    .utf8(),
            )
            assertEquals(ProviderKeyStatus(true, "zz99"), store.state.value.providers[SettingsProvider.Anthropic])
            assertFalse(
                store.state.value.fields
                    .any { it.key.contains("api_key") },
            )
        }

    @Test
    fun aCategoryThatCannotBeReadSaysSoAndKeepsNothing() =
        runBlocking {
            server.script("/api/settings/ai", TestServer.jsonError(403, "admin_only"))
            val store = store(AdminSettingsCategory.Ai)
            store.load()

            assertFalse(store.state.value.hasLoaded)
            assertEquals("admin_only", store.state.value.errorMessage)
        }
}
