package com.frederikberg.mailverdict.kit.push

import com.frederikberg.mailverdict.kit.TestServer
import com.frederikberg.mailverdict.kit.auth.AuthMode
import com.frederikberg.mailverdict.kit.net.ApiClient
import com.frederikberg.mailverdict.kit.net.RequestFactory
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationMarkReadTest {
    private val server = TestServer()
    private val api = ApiClient(RequestFactory(server.baseUrl, "Test phone") { AuthMode.None }, OkHttpClient())

    @After
    fun stop() = server.close()

    private fun markRead() = runBlocking { markReadFromNotification(api, "m1") }

    @Test
    fun aReadMailSettlesTheNotificationAndTheRequestNamesTheAction() {
        server.script(
            "/api/messages/m1/action",
            TestServer.json("""{"message_id":"m1","action":"mark_read","success":true}"""),
        )

        assertTrue(markRead())

        val body =
            server
                .requestsTo("/api/messages/m1/action")
                .single()
                .body!!
                .utf8()
        assertTrue(body, "\"mark_read\"" in body && "idempotency_key" in body)
    }

    @Test
    fun aMailThatIsGoneSettlesTheNotification() {
        server.script("/api/messages/m1/action", TestServer.jsonError(404, "Message not found"))

        assertTrue(markRead())
    }

    @Test
    fun aMailThatCouldNotBeReadLeavesTheNotificationUnsettled() {
        server.script("/api/messages/m1/action", TestServer.jsonError(500, "boom"))
        assertFalse(markRead())

        server.script(
            "/api/messages/m1/action",
            TestServer.json("""{"message_id":"m1","action":"mark_read","success":false}"""),
        )
        assertFalse(markRead())
    }
}
