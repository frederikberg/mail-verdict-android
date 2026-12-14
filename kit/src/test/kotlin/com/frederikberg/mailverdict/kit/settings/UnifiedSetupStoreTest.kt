package com.frederikberg.mailverdict.kit.settings

import com.frederikberg.mailverdict.kit.TestServer
import com.frederikberg.mailverdict.kit.auth.AuthMode
import com.frederikberg.mailverdict.kit.net.ApiClient
import com.frederikberg.mailverdict.kit.net.RequestFactory
import com.frederikberg.mailverdict.kit.net.WriteOutcome
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import mockwebserver3.MockResponse
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UnifiedSetupStoreTest {
    private val server = TestServer()
    private val store =
        UnifiedSetupStore(
            ApiClient(RequestFactory(server.baseUrl, "Test phone") { AuthMode.None }, okhttp3.OkHttpClient()),
        )

    @After
    fun stop() = server.close()

    private fun view(
        id: String,
        name: String,
        emoji: String? = null,
    ) = """{"id":"$id","unified_name":"$name","emoji":${emoji?.let {
        "\"$it\""
    }},"total_count":0,"unread_count":0,"folders":[]}"""

    private fun folder(
        id: String,
        unifiedViewIds: List<String>,
    ) = """{"id":"$id","account_id":"a1","imap_name":"Projects","unified_view_ids":[${unifiedViewIds.joinToString(
        ",",
    ) { "\"$it\"" }}]}"""

    private val account =
        """{"id":"a1","name":"Private","imap_host":"h","imap_port":993,"imap_user":"u",
        |"created_at":"2026-01-01T00:00:00+00:00","updated_at":"2026-01-01T00:00:00+00:00"}
        """.trimMargin()

    private fun serve(
        views: String = "[${view("v1", "Inboxes")},${view("v2", "Work")},${view("v3", "Home")}]",
        folders: List<MockResponse> = listOf(TestServer.json("[${folder("f1", emptyList())}]")),
    ) {
        server.script("/api/unified/folders", TestServer.json(views))
        server.script("/api/accounts", TestServer.json("[$account]"))
        server.script("/api/accounts/a1/folders", *folders.toTypedArray())
    }

    private fun body(
        method: String,
        path: String,
        index: Int = 0,
    ) = Json
        .parseToJsonElement(
            server
                .requestsTo(path)
                .filter { it.method == method }[index]
                .body!!
                .utf8(),
        ).jsonObject

    @Test
    fun twoQuickTapsOnOneFolderBothEndUpSaved() =
        runBlocking {
            serve(
                folders =
                    listOf(
                        TestServer.json("[${folder("f1", emptyList())}]"),
                        TestServer.json("[${folder("f1", listOf("v1"))}]"),
                        TestServer.json("[${folder("f1", listOf("v1", "v2"))}]"),
                    ),
            )
            server.script("/api/folders/f1/prefs", TestServer.json(folder("f1", emptyList())))
            store.load()

            val outcomes = listOf("v1", "v2").map { async { store.toggleFolderView("f1", it) } }.awaitAll()

            assertEquals(listOf(WriteOutcome.Done, WriteOutcome.Done), outcomes)
            assertEquals(
                JsonArray(listOf(JsonPrimitive("v1"))),
                body("PATCH", "/api/folders/f1/prefs", 0)["unified_view_ids"],
            )
            assertEquals(
                "the second tap starts from what the first one saved",
                JsonArray(listOf(JsonPrimitive("v1"), JsonPrimitive("v2"))),
                body("PATCH", "/api/folders/f1/prefs", 1)["unified_view_ids"],
            )
        }

    @Test
    fun tappingAViewTheFolderIsInTakesItOut() =
        runBlocking {
            serve(folders = listOf(TestServer.json("[${folder("f1", listOf("v1", "v2"))}]")))
            server.script("/api/folders/f1/prefs", TestServer.json(folder("f1", listOf("v2"))))
            store.load()

            store.toggleFolderView("f1", "v1")

            assertEquals(
                JsonArray(listOf(JsonPrimitive("v2"))),
                body("PATCH", "/api/folders/f1/prefs")["unified_view_ids"],
            )
        }

    @Test
    fun movingAViewShowsAtOnceAndSavesTheNamesInTheNewOrder() =
        runBlocking {
            serve()
            server.script("/api/unified/folder-order", TestServer.json("""{"order":["Work","Inboxes","Home"]}"""))
            store.load()

            val outcome = store.moveView("v2", 0)

            assertEquals(WriteOutcome.Done, outcome)
            assertEquals(
                listOf("Work", "Inboxes", "Home"),
                store.state.value.views
                    .map { it.unifiedName },
            )
            assertEquals(
                listOf("Work", "Inboxes", "Home"),
                body("PUT", "/api/unified/folder-order")["order"]!!.jsonArray.map { (it as JsonPrimitive).content },
            )
        }

    @Test
    fun aRefusedMoveShowsTheServersOrderAgain() =
        runBlocking {
            serve()
            server.script("/api/unified/folder-order", TestServer.jsonError(500, "database is down"))
            store.load()

            val outcome = store.moveView("v3", 0)

            assertEquals(WriteOutcome.Failed("database is down", 500), outcome)
            assertEquals(
                listOf("Inboxes", "Work", "Home"),
                store.state.value.views
                    .map { it.unifiedName },
            )
        }

    @Test
    fun anEmojiIsClearedWithAnExplicitNullAndARenameLeavesTheEmojiAlone() =
        runBlocking {
            serve()
            server.script(
                "/api/unified/views/v1",
                TestServer.json("""{"id":"v1","name":"Inboxes","emoji":null,"position":0}"""),
            )
            store.load()

            store.setViewEmoji("v1", null)
            store.renameView("v1", "  Mail  ")

            assertEquals(JsonNull, body("PATCH", "/api/unified/views/v1", 0)["emoji"])
            val rename = body("PATCH", "/api/unified/views/v1", 1)
            assertEquals(JsonPrimitive("Mail"), rename["name"])
            assertFalse("a rename does not touch the emoji", "emoji" in rename)
        }

    @Test
    fun aNameThatIsTakenIsRefusedAsAConflictAndNothingIsReadAgain() =
        runBlocking {
            serve()
            server.script("/api/unified/views", TestServer.jsonError(409, "A view named Work already exists"))
            store.load()
            val readsBefore = server.requestsTo("/api/unified/folders").size

            val outcome = store.createView("Work")

            assertTrue((outcome as WriteOutcome.Failed).isConflict)
            assertEquals(readsBefore, server.requestsTo("/api/unified/folders").size)
        }

    @Test
    fun aWriteThatWorkedReadsEverythingAgain() =
        runBlocking {
            serve()
            server.script("/api/unified/views/v1", TestServer.status(204))
            store.load()
            val readsBefore = server.requestsTo("/api/unified/folders").size

            assertEquals(WriteOutcome.Done, store.deleteView("v1"))

            assertEquals(readsBefore + 1, server.requestsTo("/api/unified/folders").size)
        }
}
