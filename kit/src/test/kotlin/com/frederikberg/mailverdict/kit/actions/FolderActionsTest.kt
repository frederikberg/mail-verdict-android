package com.frederikberg.mailverdict.kit.actions

import com.frederikberg.mailverdict.contract.BulkActionResponse
import com.frederikberg.mailverdict.kit.auth.AuthMode
import com.frederikberg.mailverdict.kit.net.ApiClient
import com.frederikberg.mailverdict.kit.net.RequestFactory
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FolderActionsTest {
    private val sent = mutableListOf<Request>()
    private val bodies = mutableListOf<String>()

    private fun reply(
        request: Request,
        code: Int,
        body: String,
    ) = Response
        .Builder()
        .request(request)
        .protocol(Protocol.HTTP_1_1)
        .code(code)
        .message("")
        .body(body.toResponseBody("application/json".toMediaType()))
        .build()

    private val actions =
        FolderActions(
            ApiClient(
                RequestFactory("https://mail.example.com", "Test phone") { AuthMode.None },
                OkHttpClient
                    .Builder()
                    .addInterceptor { chain ->
                        val request = chain.request()
                        sent += request
                        bodies += request.body?.let { Buffer().also { b -> it.writeTo(b) }.readUtf8() }.orEmpty()
                        when {
                            request.url.encodedPath.endsWith("/messages/selection") ->
                                reply(request, 200, """{"count":42,"snapshot_at":"2026-12-11T10:00:00+00:00"}""")
                            request.url.encodedPath.endsWith("/bulk-action") ->
                                reply(request, 200, """{"action":"x","success":true,"affected_count":42}""")
                            request.method == "DELETE" -> reply(request, 204, "")
                            else -> reply(request, 201, """{"id":"f2","account_id":"a1","imap_name":"Projects"}""")
                        }
                    }.build(),
            ),
        )

    private fun body(index: Int) = Json.parseToJsonElement(bodies[index]).jsonObject

    @Test
    fun markAllAsReadMintsTheSnapshotThenActsOnTheWholeFolderAsOfThen() =
        runBlocking {
            actions.markAllAsRead("a1", "f1")

            assertEquals("folder_id=f1&filter=all", sent[0].url.encodedQuery)
            assertEquals("POST", sent[1].method)
            val request = body(1)
            assertEquals("mark_read", request.getValue("action").jsonPrimitive.content)
            val scope = request.getValue("scope").jsonObject
            assertEquals("f1", scope.getValue("folder_id").jsonPrimitive.content)
            assertEquals("2026-12-11T10:00:00+00:00", scope.getValue("snapshot_at").jsonPrimitive.content)
            assertEquals("all", scope.getValue("filter").jsonPrimitive.content)
            assertFalse("no id list beside a scope", request.containsKey("ids"))
        }

    @Test
    fun emptyingNamesTheCountThePersonConfirmedAndTheSnapshotItWasTakenAt() =
        runBlocking {
            val snapshot = actions.countForEmptying("a1", "f1")
            actions.emptyFolder("a1", "f1", snapshot)

            assertEquals(42, snapshot.count)
            val request = body(1)
            assertEquals("expunge", request.getValue("action").jsonPrimitive.content)
            assertEquals("42", request.getValue("confirm_message_count").jsonPrimitive.content)
            assertEquals("true", request.getValue("confirm").jsonPrimitive.content)
            assertEquals(
                snapshot.snapshotAt,
                request
                    .getValue("scope")
                    .jsonObject
                    .getValue("snapshot_at")
                    .jsonPrimitive.content,
            )
        }

    @Test
    fun aNewFolderIsTrimmedAndSentWithItsParent() =
        runBlocking {
            actions.createFolder("a1", "  Projects ", "f9")

            assertEquals("/api/accounts/a1/folders", sent[0].url.encodedPath)
            assertEquals("Projects", body(0).getValue("name").jsonPrimitive.content)
            assertEquals("f9", body(0).getValue("parent_id").jsonPrimitive.content)
        }

    @Test
    fun deletingAFolderRepeatsTheCountItWasConfirmedWith() =
        runBlocking {
            actions.deleteFolder("f1", 7)

            assertEquals("DELETE", sent[0].method)
            assertEquals("confirm_message_count=7", sent[0].url.encodedQuery)
        }

    @Test
    fun onlyAFolderTheServerDidNotCreateCanBeDeletedAndTheGlacierCannotBeEmptied() {
        assertTrue(FolderActions.canDelete(null, isGlacier = false))
        assertFalse(FolderActions.canDelete("inbox", isGlacier = false))
        assertFalse(FolderActions.canDelete(null, isGlacier = true))
        assertTrue(FolderActions.canEmpty(false))
        assertFalse(FolderActions.canEmpty(true))
    }

    @Test
    fun anUnsuccessfulBulkAnswerCarriesItsReasons() {
        val failed = BulkActionResponse("expunge", false, 0, errors = listOf("a", "b"))
        assertEquals("a; b", FolderActions.failure(failed))
        assertNull(FolderActions.failure(BulkActionResponse("expunge", true, 3)))
    }
}
