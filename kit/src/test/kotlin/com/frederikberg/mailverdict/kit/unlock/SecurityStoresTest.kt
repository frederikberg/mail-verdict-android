package com.frederikberg.mailverdict.kit.unlock

import com.frederikberg.mailverdict.contract.MailKeyStanding
import com.frederikberg.mailverdict.contract.PersonDevice
import com.frederikberg.mailverdict.contract.PersonStanding
import com.frederikberg.mailverdict.contract.UnlockState
import com.frederikberg.mailverdict.contract.WaysIn
import com.frederikberg.mailverdict.kit.TestServer
import com.frederikberg.mailverdict.kit.unlock.FakeUnlockServer.Companion.text
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.jsonObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class SecurityStoresTest {
    private val server = TestServer()
    private val fake = FakeUnlockServer(server)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val phone = fake.Phone(scope)
    private val asked = mutableListOf<String>()
    private var confirms = true
    private val prover =
        DeviceProver(phone.api, phone.store, phone.origin) {
            asked += it
            confirms
        }
    private var now = 1_000_000L
    private val card = InMemoryWaysInCardMemory()
    private val waysIn = WaysInStore(phone.api, prover, phone.access, phone.origin, card) { now }
    private val security = SecurityStore(phone.api, prover)

    private val waitingJson =
        """[{"id":"a1","kind":"browser","label":"Firefox on the laptop","visit":false,"copy":"0000000000000000","created_at":"2026-12-29T08:00:00Z"}]"""

    private fun waysInJson(proven: Int) =
        """"person":"set_up","ways_in":{"devices":1,"mail_key":"unproven","agent_keys":0,"proven":$proven,"custody":false}"""

    @Before
    fun setUp() {
        phone.hold()
        runBlocking { phone.access.comeIn() }
        fake.guarded("/api/unlock/approvals", "[]")
        fake.guarded("/api/unlock/agent-keys", "[]")
        fake.guarded("/api/unlock/history", "[]")
        fake.guarded(
            "/api/unlock/devices",
            """[{"id":"old","kind":"browser","label":"Firefox","created_at":"2026-01-01T00:00:00Z","last_used_at":"2026-12-28T10:00:00Z"},
              {"id":"me","kind":"phone","label":"Mum's phone","current":true,"created_at":"2026-01-01T00:00:00Z"}]""",
        )
    }

    @After
    fun stop() {
        scope.cancel()
        server.close()
    }

    @Test
    fun theCardShowsWhileOneWayInIsProvenAndLaterHidesItAWeek() =
        runBlocking {
            fake.stateFields = waysInJson(proven = 1)
            waysIn.load()
            assertTrue(waysIn.state.value.showsCard)

            waysIn.later()
            assertFalse(waysIn.state.value.showsCard)
            now += WaysInStore.LATER_QUIET_MS - 1
            waysIn.load()
            assertFalse(waysIn.state.value.showsCard)
            now += 1
            waysIn.load()
            assertTrue(waysIn.state.value.showsCard)

            fake.stateFields = waysInJson(proven = 2)
            waysIn.load()
            assertFalse(waysIn.state.value.showsCard)
        }

    @Test
    fun aServerThatWouldLikeTheKeysGetsThemUnasked() =
        runBlocking {
            fake.stateFields = waysInJson(proven = 2)
            fake.locked = true
            waysIn.load()
            assertFalse(fake.locked)
            assertTrue(asked.isEmpty())
        }

    @Test
    fun theMonthlyCheckAsksNobodyAnything() =
        runBlocking {
            fake.stateFields = """"person":"set_up","device":{"opener_id":"me","proof_due":true}"""
            fake.guarded("/api/unlock/proof", """{"opens":true}""")
            waysIn.load()
            val body = FakeUnlockServer.json(server.requestsTo("/api/unlock/proof").single())
            assertEquals("drill", body.text("purpose"))
            assertEquals(phone.ring.current?.secret, fake.open(body.getValue("proof").jsonObject))
            assertTrue(asked.isEmpty())
        }

    @Test
    fun aDeviceIsLetInWithItsDigitsAndThePersonsConfirmation() =
        runBlocking {
            fake.guarded("/api/unlock/approvals", waitingJson)
            waysIn.load()
            val device = waysIn.state.value.asking!!
            server.script(
                "/api/unlock/approvals/a1/approve",
                TestServer.json("""{"detail":"wrong_digits","left":2}""", 422),
                TestServer.status(204),
            )

            confirms = false
            assertEquals(LettingIn.NotConfirmed, waysIn.letIn(device, "46"))
            assertTrue(server.requestsTo("/api/unlock/approvals/a1/approve").isEmpty())
            confirms = true
            assertEquals(LettingIn.WrongDigits, waysIn.letIn(device, "46"))
            assertEquals(LettingIn.LetIn, waysIn.letIn(device, "47"))

            assertEquals(List(3) { "Let Firefox on the laptop in" }, asked)
            assertNull(waysIn.state.value.asking)
            // Sealed to the copy the waiting device's secret went to.
            assertEquals(
                "copy=0000000000000000",
                server
                    .requestsTo("/api/unlock/transport")
                    .last()
                    .url.query,
            )
        }

    /** The third wrong entry ends the request, which only the list says. */
    @Test
    fun aRequestThatEndedSaysSoInsteadOfWrongDigits() =
        runBlocking {
            fake.guarded("/api/unlock/approvals", waitingJson)
            waysIn.load()
            val device = waysIn.state.value.asking!!
            server.script("/api/unlock/approvals/a1/approve", TestServer.jsonError(422, "wrong_digits"))
            fake.guarded("/api/unlock/approvals", "[]")
            assertEquals(LettingIn.Over, waysIn.letIn(device, "11"))
        }

    @Test
    fun aQuestionPutOffIsNotAskedAgainByItself() =
        runBlocking {
            fake.guarded("/api/unlock/approvals", waitingJson)
            waysIn.load()
            waysIn.putOff(waysIn.state.value.asking!!)
            waysIn.load()
            assertNull(waysIn.state.value.asking)
            assertEquals(1, waysIn.state.value.waiting.size)
            waysIn.askAboutAll()
            assertEquals(
                "a1",
                waysIn.state.value.asking
                    ?.id,
            )
        }

    @Test
    fun aNoTheServerDidNotHearIsNotTakenForOne() =
        runBlocking {
            fake.guarded("/api/unlock/approvals", waitingJson)
            waysIn.load()
            val device = waysIn.state.value.asking!!
            server.script("/api/unlock/approvals/a1/refuse", TestServer.status(500), TestServer.status(204))
            assertFalse(waysIn.refuse(device))
            assertEquals(1, waysIn.state.value.waiting.size)
            assertTrue(waysIn.refuse(device))
            assertTrue(
                waysIn.state.value.waiting
                    .isEmpty(),
            )
        }

    @Test
    fun aLostDeviceIsRemovedWithEveryLockChanged() =
        runBlocking {
            security.load()
            assertEquals(
                listOf("me", "old"),
                security.state.value.devices
                    .map { it.id },
            )
            fake.guarded("/api/unlock/locks/change", "{}")
            security.removeLost(security.state.value.devices[1])
            val body = FakeUnlockServer.json(server.requestsTo("/api/unlock/locks/change").single())
            assertEquals("""["old"]""", body.getValue("remove").toString())
            assertEquals(listOf("Remove Firefox and change all locks"), asked)
        }

    @Test
    fun theLastWayInStaysAndAFailedCheckSaysWhy() =
        runBlocking {
            security.load()
            server.script("/api/unlock/devices/old", TestServer.jsonError(409, "last_way_in"))
            security.remove(security.state.value.devices[1])
            assertTrue(
                security.state.value.problem
                    .orEmpty()
                    .startsWith("This is your last way in"),
            )

            assertFalse(security.prove("too short"))
            assertTrue(
                "characters" in
                    security.state.value.problem
                        .orEmpty(),
            )
            server.script(
                "/api/unlock/mail-key/prove",
                TestServer.jsonError(422, "wrong_mail_key"),
                TestServer.status(204),
            )
            assertFalse(security.prove("M6SC7-N75YR-3HGA9-T9DE6-TZMF3"))
            assertTrue(
                "Only the newest one counts" in
                    security.state.value.problem
                        .orEmpty(),
            )
            assertTrue(security.prove("M6SC7-N75YR-3HGA9-T9DE6-TZMF3"))
            assertNull(security.state.value.problem)
        }

    /** The one place that says whether somebody else can still read along: custody is never dressed up. */
    @Test
    fun whoeverRunsTheServerIsNamedWhileTheyHoldAKey() {
        fun line(
            proven: Int,
            custody: Boolean,
            key: MailKeyStanding = MailKeyStanding.Unproven,
        ) = SecurityWords.waysBack(
            UnlockState("u", PersonStanding.SetUp, waysIn = WaysIn(1, key, 0, proven, custody)),
        )
        assertTrue(line(1, true).startsWith("Not protected yet. Whoever runs this server can still open"))
        assertTrue(line(1, false, MailKeyStanding.None).startsWith("If this phone is lost"))
        assertTrue("made a minute ago is no alarm", line(1, false).startsWith("Your Mail Key was made"))
        assertEquals("You have 3 ways in. Losing one of them loses nothing.", line(3, false))
    }

    @Test
    fun aDeviceThatWasNeverLetInIsSaidToOpenNothing() {
        val device = PersonDevice("1", "phone", "Old phone", setUp = false, createdAt = "2026-01-01T00:00:00Z")
        assertTrue(SecurityWords.activity(device).startsWith("Not used yet. Signed in, not let in: it opens nothing."))
    }
}
