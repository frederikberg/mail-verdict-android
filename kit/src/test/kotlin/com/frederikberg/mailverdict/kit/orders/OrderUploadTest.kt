package com.frederikberg.mailverdict.kit.orders

import com.frederikberg.mailverdict.kit.TestServer
import com.frederikberg.mailverdict.kit.auth.AuthMode
import com.frederikberg.mailverdict.kit.net.ApiClient
import com.frederikberg.mailverdict.kit.net.RequestFactory
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OrderUploadTest {
    private val server = TestServer()
    private val api = ApiClient(RequestFactory(server.baseUrl, "Test phone") { AuthMode.None }, OkHttpClient())
    private val upload = OrderUpload(api, pollIntervalMs = 1, maxPolls = 5)
    private val file = OrderUploadFile("ticket.pdf", "application/pdf", "%PDF-1.7".toByteArray())

    @After
    fun stop() = server.close()

    private fun status(
        state: String,
        order: String? = null,
        error: String? = null,
    ) = TestServer.json(
        """{"file_id":"f1","order_id":${order?.let { "\"$it\"" }},"status":"$state","last_error":${error?.let {
            "\"$it\""
        }}}""",
        code = if (state == "pending") 202 else 200,
    )

    @Test
    fun aFileIsSentThenAskedAfterUntilItIsPlaced() =
        runBlocking {
            server.script("/api/orders/files", status("pending"))
            server.script("/api/orders/files/f1", status("pending"), status("pending"), status("attached", "o9"))
            var sent = 0

            val outcome = upload.upload(file, orderId = "o1") { sent++ }

            assertEquals(OrderUploadOutcome.Attached("f1", "o9"), outcome)
            assertEquals(1, sent)
            assertEquals(3, server.requestsTo("/api/orders/files/f1").size)
            val body =
                server
                    .requestsTo("/api/orders/files")
                    .single()
                    .body!!
                    .utf8()
            assertTrue("the order is named: $body", body.contains("name=\"order_id\"") && body.contains("o1"))
            assertTrue("the file goes as the file part: $body", body.contains("filename=\"ticket.pdf\""))
        }

    @Test
    fun withoutAnOrderTheServerChoosesAndNoOrderFieldIsSent() =
        runBlocking {
            server.script("/api/orders/files", status("attached", "o2"))

            assertEquals(OrderUploadOutcome.Attached("f1", "o2"), upload.upload(file))
            assertFalse(
                server
                    .requestsTo("/api/orders/files")
                    .single()
                    .body!!
                    .utf8()
                    .contains("order_id"),
            )
            assertTrue(
                "an answer that is already final is not asked after",
                server.requestsTo("/api/orders/files/f1").isEmpty(),
            )
        }

    @Test
    fun aFileTheServerCouldNotReadSaysWhy() =
        runBlocking {
            server.script("/api/orders/files", status("pending"))
            server.script("/api/orders/files/f1", status("failed", error = "No text found"))

            assertEquals(OrderUploadOutcome.Failed("No text found"), upload.upload(file))
        }

    @Test
    fun aRefusedUploadFailsWithTheServersWordsAndNeverCountsAsSent() =
        runBlocking {
            server.script("/api/orders/files", TestServer.jsonError(413, "The file is larger than 20 MB."))
            var sent = false

            val outcome = upload.upload(file) { sent = true }

            assertEquals(OrderUploadOutcome.Failed("The file is larger than 20 MB."), outcome)
            assertFalse(sent)
        }

    @Test
    fun aFileStillPendingAfterTheLastAskIsReportedAsStillBeingRead() =
        runBlocking {
            server.script("/api/orders/files", status("pending"))
            server.script("/api/orders/files/f1", status("pending"))

            assertEquals(OrderUploadOutcome.StillReading("f1"), upload.upload(file))
            assertEquals(5, server.requestsTo("/api/orders/files/f1").size)
        }

    @Test
    fun losingTheServerWhileAskingKeepsTheFileAsStillBeingRead() =
        runBlocking {
            server.script("/api/orders/files", status("pending"))
            server.script("/api/orders/files/f1", TestServer.jsonError(500, "boom"))

            assertEquals(OrderUploadOutcome.StillReading("f1"), upload.upload(file))
        }

    @Test
    fun heicIsConvertedAndEverythingElseIsSentAsItIs() {
        assertTrue(OrderUploadFile.needsJpegConversion("image/heic", "a"))
        assertTrue(OrderUploadFile.needsJpegConversion(null, "IMG_0001.HEIC"))
        assertTrue(OrderUploadFile.needsJpegConversion("", "x.heif"))
        assertFalse(OrderUploadFile.needsJpegConversion("image/jpeg", "a.jpg"))
        assertFalse(OrderUploadFile.needsJpegConversion("application/pdf", "t.pdf"))
        assertEquals("IMG_0001.jpg", OrderUploadFile.jpegFilename("IMG_0001.HEIC"))
        assertEquals("image.jpg", OrderUploadFile.jpegFilename(""))
        assertEquals("scan.jpg", OrderUploadFile.jpegFilename("scan"))
    }

    @Test
    fun aPickedFileWithoutNameOrTypeStillGoesOutNamedAndTyped() {
        val prepared = OrderUploadFile.prepared(null, " ", byteArrayOf(1))
        assertEquals("document", prepared.filename)
        assertEquals("application/octet-stream", prepared.contentType)
    }
}
