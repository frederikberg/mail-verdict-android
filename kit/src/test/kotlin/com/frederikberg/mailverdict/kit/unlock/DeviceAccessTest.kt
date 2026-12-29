package com.frederikberg.mailverdict.kit.unlock

import com.frederikberg.mailverdict.kit.OidcFixtures
import com.frederikberg.mailverdict.kit.TestServer
import com.frederikberg.mailverdict.kit.actions.IntentDelivery
import com.frederikberg.mailverdict.kit.api.listAccounts
import com.frederikberg.mailverdict.kit.api.listDevices
import com.frederikberg.mailverdict.kit.calendar.isRefusal
import com.frederikberg.mailverdict.kit.live.OkHttpSseTransport
import com.frederikberg.mailverdict.kit.live.SseCallbacks
import com.frederikberg.mailverdict.kit.live.SseClient
import com.frederikberg.mailverdict.kit.live.SseRecord
import com.frederikberg.mailverdict.kit.live.SseTiming
import com.frederikberg.mailverdict.kit.net.ApiError
import com.frederikberg.mailverdict.kit.net.RequestFactory
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class DeviceAccessTest {
    private val server = TestServer()
    private val fake = FakeUnlockServer(server)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @After
    fun stop() {
        scope.cancel()
        server.close()
    }

    private fun phone() = fake.Phone(scope)

    @Test
    fun aLockedServerIsUnlockedOnceForEveryRequestThatFindsItLocked() =
        runBlocking {
            val phone = phone()
            phone.hold()
            phone.access.comeIn()
            fake.guarded("/api/accounts", "[]")
            fake.locked = true
            fake.unlockTakesMs = 500

            val answers = List(6) { async(Dispatchers.IO) { phone.api.listAccounts() } }.awaitAll()

            assertEquals(List(6) { emptyList<Any>() }, answers)
            // One to come in, one to unlock.
            assertEquals(2, server.requestsTo("/api/unlock").size)
            assertEquals(listOf(DeviceAccessEvent.Locked, DeviceAccessEvent.Unlocked), phone.events)
            // Unlocking leaves the session the app is using alone.
            assertEquals(fake.session, phone.ring.current?.session)
        }

    @Test
    fun aSessionTheServerDoesNotCountIsRenewedUnseen() =
        runBlocking {
            val phone = phone()
            phone.hold()
            fake.guarded("/api/accounts", "[]")
            phone.api.listAccounts()
            fake.session = "ended elsewhere"

            phone.api.listAccounts()

            assertEquals(fake.session, phone.access.session)
            assertEquals(fake.session, phone.ring.current?.session)
            assertTrue(phone.events.isEmpty())
        }

    /** Only the server's own JSON `refused` ends a way in: everything else that can come back on that path leaves it. */
    @Test
    fun noOtherAnswerThrowsTheWayInAway() =
        runBlocking {
            val phone = phone()
            val held = phone.hold()
            val others =
                listOf(
                    TestServer.proxyForbidden(),
                    TestServer.jsonError(403, "forbidden"),
                    TestServer.jsonError(503, "unreachable"),
                    TestServer.jsonError(404, "refused"),
                    TestServer.json("<html>login</html>"),
                    TestServer.status(302),
                )
            for (answer in others) {
                fake.insteadOfUnlocking = answer
                assertEquals(UnlockOutcome.Unavailable, phone.access.comeIn())
            }
            assertEquals(held.openerId, phone.ring.current?.openerId)
            assertTrue(phone.events.isEmpty())

            fake.insteadOfUnlocking = TestServer.jsonError(403, "refused")
            assertEquals(UnlockOutcome.Refused, phone.access.comeIn())
            assertEquals(listOf(DeviceAccessEvent.Refused), phone.events)
            // Whether it is forgotten is for set-up to say, which knows whose key it is.
            assertEquals(held.openerId, phone.ring.current?.openerId)
        }

    @Test
    fun aKeyServiceThatRestartsInBetweenIsSealedToAgain() =
        runBlocking {
            val phone = phone()
            phone.hold()
            var first = true
            server.answer("/api/unlock") {
                if (first) {
                    first = false
                    fake.restartKeyService()
                    TestServer.jsonError(409, "transport_changed")
                } else {
                    val body = FakeUnlockServer.json(it)
                    assertEquals(phone.ring.current?.secret, fake.open(body))
                    TestServer.json("""{"unlocked":[],"sessions":[]}""")
                }
            }

            assertTrue(phone.access.unlock() is UnlockOutcome.Unlocked)
            assertEquals(2, server.requestsTo("/api/unlock/transport").size)
        }

    /** A server that runs one key service has none for a second or two during its update. */
    @Test
    fun aKeyServiceThatIsJustStartingIsAskedAgain() =
        runBlocking {
            val phone = phone()
            phone.hold()
            var asked = 0
            val transport = fake.transportJson()
            server.answer("/api/unlock/transport") {
                if (asked++ < 2) TestServer.jsonError(503, "unreachable") else TestServer.json(transport)
            }
            assertTrue(phone.access.unlock() is UnlockOutcome.Unlocked)
            assertEquals(3, asked)
        }

    /** A screen draws its saved copy after a moment; the unlocking goes on behind it. */
    @Test
    fun aReadDoesNotWaitForASlowUnlocking() =
        runBlocking {
            val phone = phone()
            phone.hold()
            phone.access.comeIn()
            fake.guarded("/api/accounts", "[]")
            fake.locked = true
            fake.insteadOfUnlocking = TestServer.json("""{"unlocked":[],"sessions":[]}""", delayMs = 3_000)

            val started = System.nanoTime()
            val error = assertThrows(ApiError::class.java) { runBlocking { phone.api.listAccounts() } }

            assertTrue(error.isLocked && error.isServerUnreachable)
            assertFalse("a locked server is no refusal", error.endsSession)
            assertTrue((System.nanoTime() - started) / 1_000_000 in 900..2_500)
        }

    @Test
    fun anUnreachableKeyServiceReadsAsCatchingUpNotAsARefusal() =
        runBlocking {
            val phone = phone()
            phone.hold()
            fake.guarded("/api/unlock/devices", "[]")
            fake.insteadOfUnlocking = TestServer.jsonError(503, "unreachable")

            val error = assertThrows(ApiError::class.java) { runBlocking { phone.api.listDevices() } }

            assertTrue(error.isLocked)
            assertTrue(phone.events.isEmpty())
        }

    /** The stream's 403 is not a refused token: taken for one, a locked server would sign everybody out. */
    @Test
    fun theEventStreamUnlocksAndOpensAgainInsteadOfEndingTheSignIn() =
        runBlocking {
            val phone = phone()
            phone.hold()
            fake.locked = true
            server.answer("/api/events") {
                when {
                    it.headers["X-Device-Session"] == null -> TestServer.jsonError(403, "device_required")
                    fake.locked -> TestServer.jsonError(423, "locked")
                    else -> TestServer.json("event: connected\ndata: {}\n\n")
                }
            }
            val connected = CompletableDeferred<Unit>()
            val ended = CompletableDeferred<Unit>()
            val client =
                SseClient(
                    scope,
                    RequestFactory(server.baseUrl, "Test phone", { phone.access.session }) { OidcFixtures.mode() },
                    OkHttpSseTransport(OkHttpClient()),
                    object : SseCallbacks {
                        override fun onRecord(record: SseRecord) = Unit

                        override fun onConnected() {
                            connected.complete(Unit)
                        }

                        override fun onDisconnected() = Unit
                    },
                    onAuthenticationFailure = { ended.complete(Unit) },
                    timing = SseTiming(initialBackoffMs = 50, minAttemptIntervalMs = 10),
                    deviceAccess = phone.access,
                )
            client.connect()
            withTimeout(10_000) { connected.await() }
            client.disconnect()
            assertFalse(ended.isCompleted)
        }

    /** What the person did while the server was locked waits and goes out: it is never turned down for good. */
    @Test
    fun aWaitingChangeIsNotTakenForARefusedOne() {
        val locked = ApiError.catchingUp()
        val deviceRequired = ApiError.Detail("device_required", 403)
        assertTrue(IntentDelivery.classify(locked) is IntentDelivery.Busy)
        assertTrue(IntentDelivery.classify(deviceRequired) is IntentDelivery.Hold)
        assertFalse(locked.isRefusal() || deviceRequired.isRefusal())
    }

    @Test
    fun aWakeUnlocksWithoutASignInAndLeavesTheSessionAlone() =
        runBlocking {
            val phone = phone()
            phone.hold()
            phone.access.comeIn()
            val session = fake.session
            fake.locked = true

            assertTrue(UnlockWake.unlockAll(phone.store, phone.unlocker) is UnlockOutcome.Unlocked)

            assertFalse(fake.locked)
            assertEquals(session, fake.session)
            assertNull(server.requestsTo("/api/unlock").last().headers["Authorization"])
        }

    @Test
    fun aWakeOnAPhoneThatIsNotLetInCanDoNothing() =
        runBlocking {
            val phone = phone()
            assertEquals(UnlockOutcome.Refused, UnlockWake.unlockAll(phone.store, phone.unlocker))
            phone.hold(DeviceKey.Stage.Asking, known = false)
            assertEquals(UnlockOutcome.Refused, UnlockWake.unlockAll(phone.store, phone.unlocker))
            assertTrue(server.requestsTo("/api/unlock").isEmpty())
        }

    @Test
    fun whatTheWakeSaysFollowsWhatCameOfIt() {
        val unlocked = UnlockOutcome.Unlocked()
        assertTrue(UnlockWake.Plain.notice(unlocked)!!.let { it.isQuiet && "nothing to do" in it.body })
        assertTrue(UnlockWake.Quiet.notice(null)!!.let { it.isQuiet && "continues by itself" in it.body })
        assertTrue(UnlockWake.Quiet.notice(UnlockOutcome.Refused)!!.let { it.isQuiet && "Open MailVerdict" in it.body })
        assertTrue(UnlockWake.Plain.notice(null)!!.let { !it.isQuiet && "Open MailVerdict" in it.body })
        assertNull(UnlockWake.Silent.notice(UnlockOutcome.Refused))
    }

    @Test
    fun theWakeIsReadFromItsBlobAndNothingElseIs() {
        fun blob(text: String) = Base64.getEncoder().encodeToString(text.toByteArray())
        assertEquals(UnlockWake.Quiet, UnlockWake.ofBlob(blob("""{"v":1,"wake":"keys","step":"quiet"}""")))
        assertEquals(UnlockWake.Plain, UnlockWake.ofBlob(blob("""{"v":1,"wake":"keys","step":"later on"}""")))
        assertNull(UnlockWake.ofBlob(blob("""{"v":2,"wake":"keys","step":"quiet"}""")))
        assertNull(UnlockWake.ofBlob(Base64.getEncoder().encodeToString(byteArrayOf(1, 2, 3))))
        assertNull(UnlockWake.ofBlob(null))
    }
}
