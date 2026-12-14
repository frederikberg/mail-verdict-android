package com.frederikberg.mailverdict.kit.accounts

import com.frederikberg.mailverdict.contract.FolderKind
import com.frederikberg.mailverdict.contract.FolderOrderItem
import com.frederikberg.mailverdict.kit.TestServer
import com.frederikberg.mailverdict.kit.auth.AuthMode
import com.frederikberg.mailverdict.kit.net.ApiClient
import com.frederikberg.mailverdict.kit.net.RequestFactory
import com.frederikberg.mailverdict.kit.net.WriteOutcome
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FolderOrderStoreTest {
    private val server = TestServer()

    @After
    fun stop() = server.close()

    private val store =
        FolderOrderStore(
            ApiClient(RequestFactory(server.baseUrl, "Test phone") { AuthMode.None }, OkHttpClient()),
            "a1",
        )

    private fun folder(
        id: String,
        name: String,
        role: String? = null,
        visible: Boolean = true,
        ai: Boolean = true,
        kind: String = "imap",
    ) = """{"folder_id":"$id","imap_name":"$name","special_use":${role?.let { "\"$it\"" }},"is_visible":$visible,
        |"kind":"$kind","pipeline_enabled":$ai,"total_count":10,"unread_count":2}
        """.trimMargin()

    /** What `PATCH /folders/{id}/prefs` answers: the folder itself, not its order entry. */
    private fun folderResponse(id: String) = """{"id":"$id","account_id":"a1","imap_name":"X"}"""

    private fun account(savedOrder: String) =
        """{"id":"a1","name":"Private","imap_host":"imap.example.com","imap_port":993,"imap_user":"alex",
        |"state":"active","folder_order":$savedOrder,
        |"created_at":"2026-01-01T00:00:00+00:00","updated_at":"2026-01-01T00:00:00+00:00"}
        """.trimMargin()

    private fun serve(
        savedOrder: String,
        vararg folders: String,
    ) {
        server.script("/api/accounts", TestServer.json("[${account(savedOrder)}]"))
        server.script(
            "/api/accounts/a1/folder-order",
            TestServer.json("""{"folders":[${folders.joinToString(",")}]}"""),
        )
    }

    private val ids get() =
        store.state.value.folders
            .map { it.folderId }

    @Test
    fun withNothingSavedTheFoldersAreShownInTheSequenceTheSidebarFallsBackTo() =
        runBlocking {
            serve(
                "[]",
                folder("f3", "Zeta"),
                folder("f2", "Sent", "sent"),
                folder("f1", "INBOX", "inbox"),
                folder("f4", "Alpha"),
            )
            store.load()

            assertEquals(listOf("f1", "f2", "f4", "f3"), ids)
        }

    @Test
    fun aSavedOrderIsShownAsTheServerGivesIt() =
        runBlocking {
            serve("""["f3","f1"]""", folder("f3", "Zeta"), folder("f1", "INBOX", "inbox"))
            store.load()

            assertEquals(listOf("f3", "f1"), ids)
        }

    @Test
    fun movingAFolderSavesTheWholeOrderOnceAndShowsItAtOnce() =
        runBlocking {
            serve("""["f1","f2","f3"]""", folder("f1", "A"), folder("f2", "B"), folder("f3", "C"))
            store.load()
            server.script("/api/accounts/a1/folder-order", TestServer.json("""{"folders":[]}"""))
            val outcome = store.move("f1", 2)

            assertEquals(WriteOutcome.Done, outcome)
            assertEquals(listOf("f2", "f3", "f1"), ids)
            val put = server.requestsTo("/api/accounts/a1/folder-order").single { it.method == "PUT" }
            val sent =
                Json
                    .parseToJsonElement(put.body!!.utf8())
                    .jsonObject
                    .getValue("order")
                    .jsonArray
            assertEquals(JsonArray(listOf("f2", "f3", "f1").map(::JsonPrimitive)), sent)
        }

    @Test
    fun aRefusedMoveIsTakenBackAndSaysWhy() =
        runBlocking {
            serve("""["f1","f2"]""", folder("f1", "A"), folder("f2", "B"))
            store.load()
            server.script("/api/accounts/a1/folder-order", TestServer.jsonError(409, "folders changed"))
            val outcome = store.move("f1", 1)

            assertEquals(WriteOutcome.Failed("folders changed", 409), outcome)
            assertEquals(listOf("f1", "f2"), ids)
        }

    @Test
    fun movingToWhereItAlreadyIsSendsNothing() =
        runBlocking {
            serve("""["f1","f2"]""", folder("f1", "A"), folder("f2", "B"))
            store.load()

            assertEquals(WriteOutcome.Done, store.move("f2", 1))
            assertTrue(server.requestsTo("/api/accounts/a1/folder-order").none { it.method == "PUT" })
        }

    @Test
    fun hidingAFolderPatchesOnlyItsVisibilityAndARefusalPutsOnlyThatFolderBack() =
        runBlocking {
            serve("""["f1","f2"]""", folder("f1", "A"), folder("f2", "B"))
            store.load()
            server.script("/api/folders/f1/prefs", TestServer.json(folderResponse("f1")))
            assertEquals(WriteOutcome.Done, store.setVisible("f1", false))
            val body =
                Json
                    .parseToJsonElement(
                        server
                            .requestsTo("/api/folders/f1/prefs")
                            .single()
                            .body!!
                            .utf8(),
                    ).jsonObject
            assertEquals(setOf("is_visible"), body.keys)
            assertFalse(
                store.state.value.folders
                    .first { it.folderId == "f1" }
                    .isVisible,
            )

            server.script("/api/folders/f2/prefs", TestServer.jsonError(403, "not yours"))
            assertEquals(WriteOutcome.Failed("not yours", 403), store.setVisible("f2", false))
            assertTrue(
                store.state.value.folders
                    .first { it.folderId == "f2" }
                    .isVisible,
            )
            assertFalse(
                store.state.value.folders
                    .first { it.folderId == "f1" }
                    .isVisible,
            )
        }

    @Test
    fun theAiSwitchPatchesOnlyThePipelineFlag() =
        runBlocking {
            serve("""["f1"]""", folder("f1", "A"))
            store.load()
            server.script("/api/folders/f1/prefs", TestServer.json(folderResponse("f1")))
            store.setAiEnabled("f1", false)

            val body =
                Json
                    .parseToJsonElement(
                        server
                            .requestsTo("/api/folders/f1/prefs")
                            .single()
                            .body!!
                            .utf8(),
                    ).jsonObject
            assertEquals(setOf("pipeline_enabled"), body.keys)
            assertFalse(
                store.state.value.folders
                    .single()
                    .pipelineEnabled,
            )
        }

    @Test
    fun onlyAFolderTheAiReadsCarriesItsOwnSwitch() {
        fun item(
            role: String?,
            kind: FolderKind = FolderKind.Imap,
        ) = FolderOrderItem("f", "X", specialUse = role, kind = kind)

        assertTrue(FolderOrderStore.hasAiSwitch(item(null)))
        assertTrue(FolderOrderStore.hasAiSwitch(item("inbox")))
        listOf("sent", "drafts", "trash", "junk", "archive", "all").forEach {
            assertFalse(it, FolderOrderStore.hasAiSwitch(item(it)))
        }
        assertFalse(FolderOrderStore.hasAiSwitch(item(null, FolderKind.Glacier)))
    }

    @Test
    fun aFailedLoadSaysWhyAndKeepsWhatWasShown() =
        runBlocking {
            serve("""["f1"]""", folder("f1", "A"))
            store.load()
            server.script("/api/accounts/a1/folder-order", TestServer.jsonError(500, "database is down"))
            store.load()

            assertEquals(listOf("f1"), ids)
            assertEquals("database is down", store.state.value.errorMessage)
        }
}
