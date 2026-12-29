package com.frederikberg.mailverdict.kit.assistant

import com.frederikberg.mailverdict.kit.TestServer
import com.frederikberg.mailverdict.kit.auth.AuthMode
import com.frederikberg.mailverdict.kit.fixtures.AssistantFixtures
import com.frederikberg.mailverdict.kit.live.LiveEvent
import com.frederikberg.mailverdict.kit.live.LiveInvalidation
import com.frederikberg.mailverdict.kit.net.ApiClient
import com.frederikberg.mailverdict.kit.net.RequestFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AssistantChatsStoreTest {
    private val server = TestServer()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val store =
        AssistantChatsStore(
            ApiClient(RequestFactory(server.baseUrl, "Test phone") { AuthMode.None }, OkHttpClient()),
            scope,
        )

    @After
    fun stop() {
        scope.cancel()
        server.close()
    }

    private fun serve(pending: Boolean) {
        val assistant = AssistantFixtures.routes.getValue("GET /api/assistant")
        server.script(
            "/api/assistant",
            TestServer.json(
                assistant.replace(""""provider_notice_pending":false""", """"provider_notice_pending":$pending"""),
            ),
        )
        server.script(
            "/api/assistant/chats/list",
            TestServer.json(AssistantFixtures.routes.getValue("POST /api/assistant/chats/list")),
        )
    }

    @Test
    fun theNoticeFollowsTheServersAnswerAndAnotherDevicesAcknowledgementTurnsItOff() =
        runBlocking {
            serve(pending = true)
            store.load()
            assertTrue(
                store.state.value.assistant!!
                    .providerNoticePending,
            )

            val events = MutableSharedFlow<List<LiveEvent>>()
            store.follow(events)
            serve(pending = false)
            withTimeout(5_000) {
                while (events.subscriptionCount.value == 0) delay(10)
                events.emit(listOf(LiveEvent(LiveInvalidation.SettingsChanged("assistant"), 0)))
                while (store.state.value.assistant!!
                        .providerNoticePending
                ) {
                    delay(10)
                }
            }
            assertFalse(
                store.state.value.assistant!!
                    .providerNoticePending,
            )
            assertEquals(2, server.requestsTo("/api/assistant").size)
        }

    @Test
    fun aResyncReadsTheWaitingCountAgainBeforeTheListWasEverOpened() =
        runBlocking {
            val waiting = AssistantFixtures.routes.getValue("GET /api/assistant")
            assertTrue(waiting.contains(""""waiting_chats":1"""))
            server.script("/api/assistant", TestServer.json(waiting))
            store.refreshState()
            assertEquals(1, store.state.value.waitingChats)

            server.script(
                "/api/assistant",
                TestServer.json(waiting.replace(""""waiting_chats":1""", """"waiting_chats":0""")),
            )
            store.apply(AssistantBatch.of(listOf(LiveEvent(LiveInvalidation.Resync, 0))))
            assertEquals(0, store.state.value.waitingChats)
        }
}
