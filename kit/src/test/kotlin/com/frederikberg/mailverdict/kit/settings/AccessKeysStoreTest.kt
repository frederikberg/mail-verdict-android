package com.frederikberg.mailverdict.kit.settings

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
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AccessKeysStoreTest {
    private val server = TestServer()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @After
    fun stop() {
        scope.cancel()
        server.close()
    }

    private val store =
        AccessKeysStore(
            ApiClient(RequestFactory(server.baseUrl, "Test phone") { AuthMode.None }, OkHttpClient()),
            scope,
        )

    private fun key(
        subject: String,
        signInId: String?,
        scopes: String = "[]",
        access: String = "scoped",
        calendarWriteIds: String = "null",
        revokedAt: String? = null,
    ) = """{"subject":"$subject","label":null,"user_id":"u1","user_display_name":"Alex","access":"$access",
        |"scopes":$scopes,"calendar_write_ids":$calendarWriteIds,"addressbook_write_ids":null,
        |"created_at":"2026-10-01T08:00:00+00:00","sign_in_id":${signInId?.let { "\"$it\"" }},
        |"first_seen_at":null,"last_seen_at":null,"revoked_at":${revokedAt?.let { "\"$it\"" }},"last_refusal_at":null}
        """.trimMargin()

    private fun calendar(
        id: String,
        name: String,
    ) = """{"id":"$id","dav_account_id":"d1","dav_account_name":"Cal","display_name":"$name","color":"#22c55e",
        |"is_visible":true,"is_enabled":true,"read_only":false,"intake":"import","supported_components":["VEVENT"],
        |"holds_events":true,"initial_sync_done":true,"total_count":1}
        """.trimMargin()

    private val subjects get() =
        store.state.value.keys
            .map { it.subject }

    @Test
    fun aKeyLimitedToCalendarsIsNamedByTheCalendarsTheServerListsForThePerson() =
        runBlocking {
            server.script(
                "/api/me/access-keys",
                TestServer.json("[${key("k1", "s1", """["calendar:write"]""", calendarWriteIds = """["c1","c9"]""")}]"),
            )
            server.script("/api/calendars", TestServer.json("[${calendar("c1", "Work")}]"))
            store.load()

            assertEquals(mapOf("c1" to "Work"), store.state.value.calendarNames)
            assertEquals(
                listOf("Calendars: can read and change, only in Work, one calendar not listed here"),
                AccessKeyWording.grantLines(
                    store.state.value.keys
                        .single(),
                    store.state.value.calendarNames,
                ),
            )
        }

    @Test
    fun theCalendarsAreOnlyAskedForWhenAKeyIsLimitedToSome() =
        runBlocking {
            server.script("/api/me/access-keys", TestServer.json("[${key("k1", "s1", access = "full")}]"))
            store.load()

            assertEquals(emptyList<String>(), server.requestsTo("/api/calendars").map { it.method })
        }

    @Test
    fun aKeyIsStillListedWhenItsCalendarsCannotBeRead() =
        runBlocking {
            server.script(
                "/api/me/access-keys",
                TestServer.json("[${key("k1", "s1", """["calendar:write"]""", calendarWriteIds = """["c1"]""")}]"),
            )
            server.script("/api/calendars", TestServer.jsonError(500, "database is down"))
            store.load()

            assertEquals(listOf("k1"), subjects)
            assertEquals(null, store.state.value.errorMessage)
        }

    @Test
    fun signingOutEndsItsSignInAndReadsTheKeysAgain() =
        runBlocking {
            server.script("/api/me/access-keys", TestServer.json("[${key("k1", "s1")}]"))
            store.load()
            server.script("/api/me/sign-ins/s1/revoke", TestServer.json(SIGN_IN))
            server.script(
                "/api/me/access-keys",
                TestServer.json("[${key("k1", "s1", revokedAt = "2026-11-19T19:00:00+00:00")}]"),
            )
            val outcome =
                store.signOut(
                    store.state.value.keys
                        .single(),
                )

            assertEquals(WriteOutcome.Done, outcome)
            assertEquals("POST", server.requestsTo("/api/me/sign-ins/s1/revoke").single().method)
            assertTrue(
                AccessKeyWording.state(
                    store.state.value.keys
                        .single(),
                ) == AccessKeyState.SignedOut,
            )
        }

    @Test
    fun aKeyThatNeverSignedInHasNothingToEndAndNothingIsSent() =
        runBlocking {
            server.script("/api/me/access-keys", TestServer.json("[${key("k1", null)}]"))
            store.load()
            val outcome =
                store.signOut(
                    store.state.value.keys
                        .single(),
                )

            assertTrue(outcome is WriteOutcome.Failed)
            assertTrue(server.requests.none { it.url.encodedPath.endsWith("/revoke") })
        }

    @Test
    fun aRefusedSignOutKeepsTheKeyLiveAndSaysWhy() =
        runBlocking {
            server.script("/api/me/access-keys", TestServer.json("[${key("k1", "s1")}]"))
            store.load()
            server.script("/api/me/sign-ins/s1/revoke", TestServer.jsonError(403, "not yours"))

            assertEquals(
                WriteOutcome.Failed("not yours", 403),
                store.signOut(
                    store.state.value.keys
                        .single(),
                ),
            )
            assertEquals(
                AccessKeyState.Active,
                AccessKeyWording.state(
                    store.state.value.keys
                        .single(),
                ),
            )
        }

    @Test
    fun aChangeAnnouncedLiveReadsTheKeysAgain() =
        runBlocking {
            server.script("/api/me/access-keys", TestServer.json("[${key("k1", "s1")}]"))
            store.load()
            val events = MutableSharedFlow<List<LiveEvent>>()
            store.follow(events)
            waitFor { events.subscriptionCount.value > 0 }
            server.script("/api/me/access-keys", TestServer.json("[${key("k1", "s1")},${key("k2", "s2")}]"))
            events.emit(listOf(LiveEvent(LiveInvalidation.AccessKeysChanged, 0L)))

            waitFor { subjects == listOf("k1", "k2") }
        }

    private suspend fun waitFor(condition: () -> Boolean) {
        repeat(200) {
            if (condition()) return
            kotlinx.coroutines.delay(25)
        }
        throw AssertionError("the condition never held")
    }

    private companion object {
        const val SIGN_IN = """{"id":"s1","user_id":"u1","kind":"machine","name":null,"subject":"k1",
            "first_seen_at":"2026-11-01T08:00:00+00:00","last_seen_at":"2026-11-19T18:30:00+00:00",
            "revoked_at":"2026-11-19T19:00:00+00:00","current":false}"""
    }
}
