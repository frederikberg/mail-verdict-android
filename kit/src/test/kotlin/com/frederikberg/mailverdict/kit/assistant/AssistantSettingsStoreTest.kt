package com.frederikberg.mailverdict.kit.assistant

import com.frederikberg.mailverdict.kit.TestServer
import com.frederikberg.mailverdict.kit.auth.AuthMode
import com.frederikberg.mailverdict.kit.live.LiveEvent
import com.frederikberg.mailverdict.kit.live.LiveInvalidation
import com.frederikberg.mailverdict.kit.net.ApiClient
import com.frederikberg.mailverdict.kit.net.RequestFactory
import com.frederikberg.mailverdict.kit.net.WriteOutcome
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AssistantSettingsStoreTest {
    private val server = TestServer()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val store =
        AssistantSettingsStore(
            ApiClient(RequestFactory(server.baseUrl, "Test phone") { AuthMode.None }, OkHttpClient()),
            scope,
        )

    @After
    fun stop() {
        scope.cancel()
        server.close()
    }

    private val path = "/api/settings/assistant"

    @Test
    fun askBeforeChangesIsWrittenAsTheUsersOwnSettingAndPutBackWhenRefused() =
        runBlocking {
            server.script(path, TestServer.json("""{"ask_before_changes":false,"show_technical_details":false}"""))
            store.load()
            assertFalse(store.state.value.askBeforeChanges)

            server.script(path, TestServer.json("""{"ask_before_changes":true,"show_technical_details":false}"""))
            assertEquals(WriteOutcome.Done, store.set(AssistantSettingsStore.ASK_BEFORE_CHANGES, true))
            val put = server.requestsTo(path).last { it.method == "PUT" }
            assertEquals("""{"data":{"ask_before_changes":true}}""", put.body?.utf8())
            assertTrue(store.state.value.askBeforeChanges)

            server.script(path, TestServer.jsonError(422, "invalid"))
            assertTrue(store.set(AssistantSettingsStore.ASK_BEFORE_CHANGES, false) is WriteOutcome.Failed)
            assertTrue(store.state.value.askBeforeChanges)
        }

    @Test
    fun aChangeOnAnotherDeviceIsFollowed() =
        runBlocking {
            server.script(path, TestServer.json("""{"ask_before_changes":false}"""))
            store.load()
            val events = MutableSharedFlow<List<LiveEvent>>()
            store.follow(events)
            server.script(path, TestServer.json("""{"ask_before_changes":true}"""))

            withTimeout(5_000) {
                while (events.subscriptionCount.value == 0) kotlinx.coroutines.delay(10)
                events.emit(listOf(LiveEvent(LiveInvalidation.SettingsChanged("mail"), 0)))
                events.emit(listOf(LiveEvent(LiveInvalidation.SettingsChanged("assistant"), 0)))
                while (!store.state.value.askBeforeChanges) kotlinx.coroutines.delay(10)
            }
            assertEquals(2, server.requestsTo(path).size)
        }

    @Test
    fun anOwnKeyIsSentTrimmedAndARefusedOneSaysWhatTheProviderSaidAndThatNothingWasStored() =
        runBlocking {
            val path = "/api/me/assistant-key"
            server.script(path, TestServer.json("""{"configured":true,"applies":true,"hint":"a1b2","used_eur":null}"""))
            assertEquals(WriteOutcome.Done, store.saveOwnKey("  sk-ant-example \n"))
            assertEquals(
                """{"key":"sk-ant-example"}""",
                server
                    .requestsTo(path)
                    .single()
                    .body
                    ?.utf8(),
            )

            server.script(
                path,
                TestServer.json("""{"detail":"key_refused","provider_said":"invalid x-api-key"}""", code = 422),
            )
            val refused = store.saveOwnKey("sk-ant-wrong") as WriteOutcome.Failed
            assertTrue(refused.message.contains("invalid x-api-key"))
            assertTrue(refused.message.contains("Nothing was stored"))

            server.script(path, TestServer.jsonError(409, "own_key_not_used"))
            val unused = store.saveOwnKey("sk-ant-example") as WriteOutcome.Failed
            assertTrue(unused.message.contains("personal key"))

            server.script(path, TestServer.json("""{"configured":false,"applies":true,"hint":null,"used_eur":null}"""))
            assertEquals(WriteOutcome.Done, store.removeOwnKey())
            assertEquals("DELETE", server.requestsTo(path).last().method)
        }

    @Test
    fun theAcknowledgedProviderIsWrittenByName() =
        runBlocking {
            server.script(path, TestServer.json("""{"provider_notice_acknowledged_provider":"OpenAI"}"""))
            assertEquals(WriteOutcome.Done, store.acknowledgeProvider("OpenAI"))
            val put = server.requestsTo(path).single()
            assertEquals("PUT", put.method)
            assertEquals("""{"data":{"provider_notice_acknowledged_provider":"OpenAI"}}""", put.body?.utf8())

            server.script(path, TestServer.jsonError(500, "boom"))
            assertTrue(store.acknowledgeProvider("OpenAI") is WriteOutcome.Failed)
        }

    @Test
    fun aKeyCheckRefusedForRateSaysToWaitAndThatNothingWasStored() =
        runBlocking {
            server.script("/api/me/assistant-key", TestServer.jsonError(429, "rate_limited"))
            val refused = store.saveOwnKey("sk-ant-example") as WriteOutcome.Failed
            assertTrue(refused.message.contains("Wait a minute"))
            assertTrue(refused.message.contains("Nothing was stored"))
        }

    @Test
    fun aKeyRefusedWithoutAProviderAnswerStillSaysNothingWasStored() =
        runBlocking {
            server.script(
                "/api/me/assistant-key",
                TestServer.json("""{"detail":"key_refused","provider_said":null}""", code = 422),
            )
            val refused = store.saveOwnKey("sk ant") as WriteOutcome.Failed
            assertTrue(refused.message.contains("Nothing was stored"))
        }
}
