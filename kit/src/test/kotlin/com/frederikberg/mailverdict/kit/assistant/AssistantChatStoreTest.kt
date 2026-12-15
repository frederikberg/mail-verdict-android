package com.frederikberg.mailverdict.kit.assistant

import com.frederikberg.mailverdict.contract.AssistantItem
import com.frederikberg.mailverdict.contract.AssistantTextItem
import com.frederikberg.mailverdict.contract.ChatSecretState
import com.frederikberg.mailverdict.contract.ChatStarter
import com.frederikberg.mailverdict.contract.ChatStarterKind
import com.frederikberg.mailverdict.contract.ChatStatus
import com.frederikberg.mailverdict.contract.ConfirmationItem
import com.frederikberg.mailverdict.contract.ConfirmationState
import com.frederikberg.mailverdict.contract.ContractJson
import com.frederikberg.mailverdict.contract.SecretInput
import com.frederikberg.mailverdict.contract.SendPreviewItem
import com.frederikberg.mailverdict.contract.SendPreviewState
import com.frederikberg.mailverdict.contract.SseEventName
import com.frederikberg.mailverdict.kit.TestServer
import com.frederikberg.mailverdict.kit.auth.AuthMode
import com.frederikberg.mailverdict.kit.live.LiveEvent
import com.frederikberg.mailverdict.kit.live.LiveInvalidation
import com.frederikberg.mailverdict.kit.net.ApiClient
import com.frederikberg.mailverdict.kit.net.RequestFactory
import com.frederikberg.mailverdict.kit.net.WriteOutcome
import com.frederikberg.mailverdict.kit.orders.OrderUploadFile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

class AssistantChatStoreTest {
    private val server = TestServer()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val api = ApiClient(RequestFactory(server.baseUrl, "Test phone") { AuthMode.None }, OkHttpClient())

    @After
    fun stop() {
        scope.cancel()
        server.close()
    }

    private val chat = "c1"
    private val base = "/api/assistant/chats/$chat"

    private fun store(id: String? = chat) =
        AssistantChatStore(api, scope, id, ChatStarter(ChatStarterKind.Rule), zone = { ZoneId.of("Europe/Berlin") })

    private fun detail(
        status: String = "idle",
        version: Int = 2,
    ) = """{"id":"$chat","title":"Loose ends","title_is_auto":true,"preview":"p","starter":{"kind":"blank"},
        |"starter_kind":"blank","status":"$status","version":$version,"compact_at_tokens":100000,
        |"created_at":"2026-12-10T09:00:00+00:00","updated_at":"2026-12-10T09:00:00+00:00"}
        """.trimMargin()

    private fun text(
        id: String,
        seq: Int,
        version: Int,
        text: String,
        chatId: String = chat,
        streaming: Boolean = false,
    ) = """{"id":"$id","chat_id":"$chatId","seq":$seq,"version":$version,"created_at":"2026-12-10T09:00:00+00:00",
        |"updated_at":"2026-12-10T09:00:00+00:00","fallback_text":"$text","kind":"assistant_text","text":"$text",
        |"streaming":$streaming}
        """.trimMargin()

    private fun summary(
        status: String,
        version: Int,
        title: String = "Loose ends",
    ) = """{"id":"$chat","title":"$title","title_is_auto":true,"preview":"p","starter_kind":"blank",
        |"status":"$status","version":$version,"created_at":"2026-12-10T09:00:00+00:00","updated_at":"2026-12-10T09:05:00+00:00"}
        """.trimMargin()

    private fun page(
        version: Int,
        vararg items: String,
    ) = """{"items":[${items.joinToString(",")}],"version":$version,"has_more":false}"""

    private fun event(
        name: SseEventName,
        data: String,
    ) = LiveEvent(LiveInvalidation.Assistant(name, data), 0)

    private suspend fun loaded(): AssistantChatStore {
        server.script(base, TestServer.json(detail()))
        server.script("$base/items", TestServer.json(page(2, text("a", 1, 1, "Hello"), text("b", 2, 2, "World"))))
        return store().also { it.load() }
    }

    @Test
    fun aGrowingAnswerReplacesItselfAndAnOlderCopyNeverPutsItBack() =
        runBlocking {
            val store = loaded()

            store.apply(
                AssistantBatch.of(
                    listOf(
                        event(
                            SseEventName.AssistantItem,
                            """{"chat_id":"$chat","item":${text("b", 2, 5, "World, and more", streaming = true)}}""",
                        ),
                        event(
                            SseEventName.AssistantItem,
                            """{"chat_id":"$chat","item":${text("b", 2, 4, "World, and")}}""",
                        ),
                        event(
                            SseEventName.AssistantItem,
                            """{"chat_id":"other","item":${text("x", 3, 9, "Elsewhere", chatId = "other")}}""",
                        ),
                    ),
                ),
            )

            val items = store.state.value.items
            assertEquals(listOf("a", "b"), items.map { it.id })
            assertEquals("World, and more", (items[1] as AssistantTextItem).text)
            assertEquals(5, store.state.value.version)
        }

    @Test
    fun theChatRowFollowsTheStreamAndADeletionIsNoticed() =
        runBlocking {
            val store = loaded()

            store.apply(
                AssistantBatch.of(listOf(event(SseEventName.AssistantChat, """{"chat":${summary("running", 3)}}"""))),
            )
            assertTrue(store.state.value.isRunning)

            store.apply(AssistantBatch.of(listOf(event(SseEventName.AssistantChatDeleted, """{"chat_id":"$chat"}"""))))
            assertTrue(store.state.value.isDeleted)
        }

    @Test
    fun theTitleTheServerSetsAfterTheFirstExchangeReplacesTheOneHeld() =
        runBlocking {
            val store = loaded()
            assertEquals(
                "Loose ends",
                store.state.value.chat
                    ?.title,
            )

            store.apply(
                AssistantBatch.of(
                    listOf(
                        event(
                            SseEventName.AssistantChat,
                            """{"chat":${summary("idle", 3, title = "Climbing on Saturday")}}""",
                        ),
                    ),
                ),
            )

            assertEquals(
                "Climbing on Saturday",
                store.state.value.chat
                    ?.title,
            )
        }

    @Test
    fun anUnreadableEventOrAResyncCatchesUpFromTheVersionHeld() =
        runBlocking {
            val store = loaded()
            server.script("$base/items", TestServer.json(page(7, text("c", 3, 7, "Caught up"))))

            store.apply(
                AssistantBatch.of(
                    listOf(event(SseEventName.AssistantItem, """{"chat_id":"$chat","item":{"broken":true}}""")),
                ),
            )

            val catchUp = server.requestsTo("$base/items").last()
            assertEquals("2", catchUp.url.queryParameter("since_version"))
            assertEquals(
                listOf("a", "b", "c"),
                store.state.value.items
                    .map { it.id },
            )

            store.apply(AssistantBatch.of(listOf(LiveEvent(LiveInvalidation.Resync, 0))))
            assertEquals(
                "7",
                server
                    .requestsTo("$base/items")
                    .last()
                    .url
                    .queryParameter("since_version"),
            )
        }

    @Test
    fun aRefusedMessageIsNotTakenAsSentAndSaysWhy() =
        runBlocking {
            val store = loaded()
            server.script("$base/messages", TestServer.jsonError(409, "run_active"))

            val outcome = store.send("File it", clientId = "k1")

            assertTrue(outcome is WriteOutcome.Failed)
            assertTrue((outcome as WriteOutcome.Failed).message.contains("still working"))
            assertEquals(
                listOf("a", "b"),
                store.state.value.items
                    .map { it.id },
            )
            assertFalse(store.state.value.isSending)
        }

    @Test
    fun anAcceptedMessageJoinsTheTranscriptWithTheDevicesZone() =
        runBlocking {
            val store = loaded()
            val accepted =
                """{"chat":${summary("running", 3)},"item":{"id":"u","chat_id":"$chat","seq":3,"version":3,
                |"created_at":"2026-12-10T09:00:00+00:00","updated_at":"2026-12-10T09:00:00+00:00",
                |"fallback_text":"File it","kind":"user_message","text":"File it"}}
                """.trimMargin()
            server.script("$base/messages", TestServer.json(accepted, code = 202))

            assertEquals(WriteOutcome.Done, store.send("File it", clientId = "k1"))

            val body =
                Json
                    .parseToJsonElement(
                        server
                            .requestsTo("$base/messages")
                            .last()
                            .body!!
                            .utf8(),
                    ).jsonObject
            assertEquals("Europe/Berlin", body.getValue("timezone").jsonPrimitive.content)
            assertEquals("k1", body.getValue("client_id").jsonPrimitive.content)
            assertEquals(
                "u",
                store.state.value.items
                    .last()
                    .id,
            )
            assertTrue(store.state.value.isRunning)
        }

    @Test
    fun aNewChatWithAFileUploadsItBeforeTheMessageNamesItAndARefusalKeepsTheFileAndTheDraft() =
        runBlocking {
            server.script("/api/assistant/chats", TestServer.json(detail(), code = 201))
            server.script(base, TestServer.json(detail(status = "running")))
            server.script("$base/items", TestServer.json(page(1, text("a", 1, 1, "Hello"))))
            server.script(
                "$base/attachments",
                TestServer.jsonError(503, "assistant_unavailable"),
                TestServer.json(
                    """{"id":"att1","filename":"scan.pdf","content_type":"application/pdf","size_bytes":3}""",
                    code = 201,
                ),
            )
            server.script(
                "$base/messages",
                TestServer.json(
                    """{"chat":${summary("running", 2)},"item":{"id":"u","chat_id":"$chat","seq":1,"version":2,
                    |"created_at":"2026-12-10T09:00:00+00:00","updated_at":"2026-12-10T09:00:00+00:00",
                    |"fallback_text":"Read this","kind":"user_message","text":"Read this"}}
                    """.trimMargin(),
                    code = 201,
                ),
            )
            val store = store(id = null)
            assertEquals(null, store.attach(OrderUploadFile("scan.pdf", "application/pdf", "PDF".toByteArray()), null))

            val refused = store.send("Read this", "k1")

            assertTrue(refused is WriteOutcome.Failed)
            assertEquals("the screen stays on the draft", null, store.state.value.chat)
            assertEquals(1, store.state.value.files.size)

            assertEquals(WriteOutcome.Done, store.send("Read this", "k1"))

            val created =
                server
                    .requestsTo("/api/assistant/chats")
                    .single()
                    .body!!
                    .utf8()
            assertFalse("a chat opened for its files does not start on the text", "Read this" in created)
            assertEquals(2, server.requestsTo("$base/attachments").size)
            val message =
                Json
                    .parseToJsonElement(
                        server
                            .requestsTo("$base/messages")
                            .single()
                            .body!!
                            .utf8(),
                    ).jsonObject
            assertEquals(
                "att1",
                message
                    .getValue("attachment_ids")
                    .jsonArray
                    .single()
                    .jsonPrimitive.content,
            )
            assertEquals(emptyList<AssistantComposerFile>(), store.state.value.files)
            assertEquals(
                chat,
                store.state.value.chat
                    ?.id,
            )
        }

    @Test
    fun aFileTheServerWouldRefuseIsRefusedWhenPicked() {
        val store = store()
        val limits =
            ContractJson.decodeFromString(
                com.frederikberg.mailverdict.contract.AssistantState
                    .serializer(),
                """{"allowance":{"exhausted":false,"limited":false,"resets_at":"2026-12-31T00:00:00+00:00",""" +
                    """"used_fraction":0},"attachment_content_types":["application/pdf"],"available":true,""" +
                    """"max_attachment_bytes":4,"waiting_chats":0,"web_lookup":false,""" +
                    """"provider_notice_pending":false,""" +
                    """"own_key":{"configured":false,"applies":true,"hint":null,"used_eur":null}}""",
            )

        assertTrue(store.attach(OrderUploadFile("a.zip", "application/zip", byteArrayOf(1)), limits) != null)
        assertTrue(store.attach(OrderUploadFile("big.pdf", "application/pdf", ByteArray(5)), limits) != null)
        assertEquals(null, store.attach(OrderUploadFile("ok.pdf", "application/pdf", ByteArray(4)), limits))
        assertEquals(
            listOf("ok.pdf"),
            store.state.value.files
                .map { it.filename },
        )
    }

    @Test
    fun aNewChatIsOpenedByItsFirstMessageWithItsStarterAndSecrets() =
        runBlocking {
            server.script("/api/assistant/chats", TestServer.json(detail(status = "running"), code = 201))
            server.script(base, TestServer.json(detail(status = "running")))
            server.script("$base/items", TestServer.json(page(1, text("a", 1, 1, "Hello"))))
            val store = store(id = null)

            val outcome =
                store.send(
                    "Everything from my landlord to Housing",
                    "k2",
                    listOf(SecretInput("password", "pw")),
                )

            assertEquals(WriteOutcome.Done, outcome)
            assertEquals(chat, store.chatId)
            val body =
                Json
                    .parseToJsonElement(
                        server
                            .requestsTo("/api/assistant/chats")
                            .single()
                            .body!!
                            .utf8(),
                    ).jsonObject
            assertEquals(
                "rule",
                body
                    .getValue("starter")
                    .jsonObject
                    .getValue("kind")
                    .jsonPrimitive.content,
            )
            assertEquals(
                "password",
                body
                    .getValue("secrets")
                    .jsonArray
                    .single()
                    .jsonObject
                    .getValue("name")
                    .jsonPrimitive.content,
            )
            assertEquals(
                ChatStatus.Running,
                store.state.value.chat
                    ?.status,
            )
            assertEquals(
                listOf("a"),
                store.state.value.items
                    .map { it.id },
            )
        }

    @Test
    fun anAnswerSendsTheChosenActionAndAnAnswerFromElsewhereIsReadBack() =
        runBlocking {
            val store = loaded()
            val answered =
                """{"id":"q","chat_id":"$chat","seq":3,"version":4,"created_at":"2026-12-10T09:00:00+00:00",
                |"updated_at":"2026-12-10T09:00:00+00:00","fallback_text":"f","kind":"confirmation","state":"partly_approved",
                |"title":"t","rows":[],"actions":[],"answer":{"decision":"approve_selected","at":"2026-12-10T09:01:00+00:00","device":"Pixel"}}
                """.trimMargin()
            server.script("$base/items/q/answer", TestServer.json(answered))

            assertEquals(WriteOutcome.Done, store.answer("q", "approve_selected", rowIds = listOf("r1", "r3")))

            val body =
                Json
                    .parseToJsonElement(
                        server
                            .requestsTo("$base/items/q/answer")
                            .last()
                            .body!!
                            .utf8(),
                    ).jsonObject
            assertEquals("approve_selected", body.getValue("decision").jsonPrimitive.content)
            assertEquals(listOf("r1", "r3"), body.getValue("row_ids").jsonArray.map { it.jsonPrimitive.content })
            assertEquals(
                ConfirmationState.PartlyApproved,
                (store.state.value.transcript["q"] as ConfirmationItem).state,
            )

            server.script("$base/items/q/answer", TestServer.jsonError(409, "already_answered"))
            server.script("$base/items", TestServer.json(page(8, answered.replace("\"version\":4", "\"version\":8"))))
            val second = store.answer("q", "decline")

            assertTrue(second is WriteOutcome.Failed)
            assertEquals(
                "4",
                server
                    .requestsTo("$base/items")
                    .last()
                    .url
                    .queryParameter("since_version"),
            )
            assertEquals(
                8,
                store.state.value.transcript["q"]
                    ?.version,
            )
            assertTrue(
                store.state.value.busyItems
                    .isEmpty(),
            )
        }

    @Test
    fun undoSendCancelsThePendingSendAndReadsTheItemBack() =
        runBlocking {
            val store = loaded()

            fun preview(
                state: String,
                version: Int,
            ) =
                """{"id":"p","chat_id":"$chat","seq":3,"version":$version,"created_at":"2026-12-10T09:00:00+00:00",
                |"updated_at":"2026-12-10T09:00:00+00:00","fallback_text":"f","kind":"send_preview","state":"$state",
                |"account_id":"a","from_identity":{"identity_id":null,"account_id":"a","address":"a@example.com"},
                |"to":[],"subject":"s","body_text":"b","outbox_id":"o1","undo_send_until":"2026-12-10T09:00:10+00:00"}
                """.trimMargin()
            val sent = ContractJson.decodeFromString(AssistantItem.serializer(), preview("sent", 3)) as SendPreviewItem
            server.script("/api/outbox/pending/o1/cancel", TestServer.status(204))
            server.script("$base/items", TestServer.json(page(4, preview("cancelled", 4))))

            assertEquals(WriteOutcome.Done, store.undoSend(sent))

            assertEquals("POST", server.requestsTo("/api/outbox/pending/o1/cancel").single().method)
            assertEquals(SendPreviewState.Cancelled, (store.state.value.transcript["p"] as SendPreviewItem).state)
        }

    @Test
    fun aRemovedSecretReadsRemovedAndANeighbourIsLeftAlone() =
        runBlocking {
            val withSecrets =
                detail().dropLast(1) +
                    ""","secrets":[{"name":"password","state":"set","created_at":"2026-12-10T09:00:00+00:00",""" +
                    """"expires_at":"2026-12-11T09:00:00+00:00"},{"name":"token","state":"set",""" +
                    """"created_at":"2026-12-10T09:00:00+00:00","expires_at":"2026-12-11T09:00:00+00:00"}]}"""
            server.script(base, TestServer.json(withSecrets))
            server.script("$base/items", TestServer.json(page(2)))
            val store = store().also { it.load() }
            server.script("$base/secrets/password", TestServer.status(204))

            assertEquals(WriteOutcome.Done, store.removeSecret("password"))

            assertEquals("DELETE", server.requestsTo("$base/secrets/password").single().method)
            assertEquals(
                listOf(ChatSecretState.Removed, ChatSecretState.Set),
                store.state.value.chat!!
                    .secrets
                    .map { it.state },
            )
        }
}
