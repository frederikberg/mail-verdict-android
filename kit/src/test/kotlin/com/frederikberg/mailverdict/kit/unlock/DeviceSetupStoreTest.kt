package com.frederikberg.mailverdict.kit.unlock

import com.frederikberg.mailverdict.contract.ParkedMailbox
import com.frederikberg.mailverdict.kit.OidcFixtures
import com.frederikberg.mailverdict.kit.TestServer
import com.frederikberg.mailverdict.kit.unlock.FakeUnlockServer.Companion.text
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceSetupStoreTest {
    private val server = TestServer()
    private val fake = FakeUnlockServer(server)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val phone = fake.Phone(scope)
    private val finished = mutableListOf<Boolean>()
    private val setup =
        DeviceSetupStore(phone.api, phone.store, phone.access, server.baseUrl, "Mum's phone", scope, pollEveryMs = 20) {
            finished += it
        }
    private val state get() = setup.state.value

    private val first = "000G4-0R40M-30E20-9185G-R38EG"
    private val second = "M6SC7-N75YR-3HGA9-T9DE6-TZMF3"

    @After
    fun stop() {
        scope.cancel()
        server.close()
    }

    /** Takes the way in a request carries, as the server does, and answers with [mailKey]. */
    private fun takesDevices(
        path: String,
        mailKey: String? = null,
    ) = server.answer(path) {
        val body = FakeUnlockServer.json(it)
        fake.openers[body.text("opener_id")] = fake.open(body)!!
        fake.session = "from-setup"
        val key = mailKey?.let { k -> "\"$k\"" } ?: "null"
        TestServer.json("""{"opener_id":"${body.text("opener_id")}","session":"from-setup","mail_key":$key}""")
    }

    private suspend fun awaitStep(wanted: (SetupStep) -> Boolean) =
        withTimeout(5_000) { setup.state.first { wanted(it.step) } }

    @Test
    fun aNewPersonGetsAMailKeyAndGoesOnOnlyOnceItIsKept(): Unit =
        runBlocking {
            fake.stateFields = """"person":"new""""
            takesDevices("/api/unlock/setup", first)
            server.answer("/api/unlock/mail-key/prove") { TestServer.json("""{"proven":true}""") }

            setup.start()

            assertEquals(first, (state.step as SetupStep.ShowingMailKey).mailKey.text)
            assertEquals("mum@example.com", state.account)
            assertFalse(state.canContinue)
            setup.finishWithMailKey()
            assertTrue(state.step is SetupStep.ShowingMailKey)
            assertEquals(DeviceKey.Stage.ShowingMailKey, phone.ring.current?.stage)

            setup.check(second)
            assertTrue(state.problem.orEmpty().startsWith("This is another Mail Key"))
            setup.check(first.lowercase())
            assertEquals(MailKeyKept.Proven, state.kept)
            setup.finishWithMailKey()

            assertEquals(SetupStep.Done, state.step)
            assertEquals(DeviceKey.Stage.Ready, phone.ring.current?.stage)
            assertEquals(listOf(true), finished)
        }

    /** Saved as a PDF and the app gone before Continue: the next start opens the mailbox, and the PDF opens it too. */
    @Test
    fun aMailKeyThatWasSavedIsTheKeyEvenWithoutContinue(): Unit =
        runBlocking {
            fake.stateFields = """"person":"new""""
            takesDevices("/api/unlock/setup", first)
            setup.start()
            setup.kept(MailKeyKept.OnPaper)

            fake.stateFields = """"person":"set_up""""
            DeviceSetupStore(phone.api, phone.store, phone.access, server.baseUrl, "Mum's phone", scope).run {
                start()
                assertEquals(SetupStep.Done, state.value.step)
            }
            assertTrue("no other key was made", server.requestsTo("/api/unlock/mail-key").isEmpty())
        }

    /** The one switch of the Mail Key screen is stored with Continue, for every provider in use. */
    @Test
    fun theAnswerAboutAiProvidersIsStoredWithContinue(): Unit =
        runBlocking {
            fake.stateFields =
                """"person":"new","ai_providers":[{"address":"api.openai.com","name":"OpenAI","purposes":["spam"],""" +
                """"agreed":null},{"address":"ai.example.org","name":null,"purposes":["assistant"],"agreed":null}]"""
            takesDevices("/api/unlock/setup", first)
            server.answer("/api/unlock/mail-key/prove") { TestServer.json("""{"proven":true}""") }
            server.script("/api/me/ai-providers", TestServer.json("[]"))

            setup.start()
            setup.useAi(false)
            setup.check(first)
            setup.finishWithMailKey()

            val put = server.requestsTo("/api/me/ai-providers").single()
            assertEquals("PUT", put.method)
            assertEquals("""{"answers":{"api.openai.com":false,"ai.example.org":false}}""", put.body?.utf8())
            assertEquals(SetupStep.Done, state.step)
        }

    /** The browser that began the set-up is gone: nobody could answer a request to be let in. */
    @Test
    fun aSetUpNobodyFinishedIsTakenOverHere(): Unit =
        runBlocking {
            fake.stateFields = """"person":"set_up","unfinished":true"""
            setup.start()
            assertEquals(SetupStep.Unfinished, state.step)

            takesDevices("/api/unlock/setup", first)
            setup.setUpHere()

            assertEquals(first, (state.step as SetupStep.ShowingMailKey).mailKey.text)
        }

    /** The answer was lost on the way: the same way in is sent again, never a second one nobody holds. */
    @Test
    fun aLostAnswerIsAskedForAgainWithTheSameWayIn(): Unit =
        runBlocking {
            fake.stateFields = """"person":"new""""
            server.script("/api/unlock/setup", TestServer.status(500))
            setup.start()
            assertTrue(state.step is SetupStep.Failed)
            val sent = phone.ring.current!!
            assertEquals(DeviceKey.Stage.SettingUp, sent.stage)

            // The server had set the person up; its second answer carries no Mail Key.
            takesDevices("/api/unlock/setup")
            fake.guarded("/api/unlock/mail-key", """{"mail_key":"$second"}""")
            setup.start()

            assertEquals(sent.openerId, phone.ring.current?.openerId)
            assertEquals(second, (state.step as SetupStep.ShowingMailKey).mailKey.text)
        }

    /** The app ended with the Mail Key on show: it cannot be read again, so a new one takes its place. */
    @Test
    fun aMailKeyNobodyKeptIsReplacedAtTheNextStart(): Unit =
        runBlocking {
            phone.hold(DeviceKey.Stage.ShowingMailKey)
            fake.guarded("/api/unlock/mail-key", """{"mail_key":"$second"}""")

            setup.start()

            assertEquals(second, (state.step as SetupStep.ShowingMailKey).mailKey.text)
            assertFalse(state.canContinue)
            assertTrue("the one written down before is dead, and that is said", state.replacesShownKey)
        }

    @Test
    fun aMailKeyTheServerDoesNotReplaceGoesOnBeingTheOne(): Unit =
        runBlocking {
            phone.hold(DeviceKey.Stage.ShowingMailKey)
            server.answer("/api/unlock/mail-key") { TestServer.json("""{"detail":"no"}""", 409) }
            setup.start()
            assertEquals(SetupStep.MailKeyNotReplaced, state.step)
            setup.keepEarlierShownKey()
            awaitStep { it == SetupStep.Done }
        }

    @Test
    fun aPhoneThatHoldsItsWayInSeesNothing(): Unit =
        runBlocking {
            phone.hold()
            phone.store.update(phone.origin) { it.putAway() }

            setup.start()

            assertEquals(SetupStep.Done, state.step)
            assertEquals(listOf(false), finished)
        }

    /** While the server still holds the person's key, a phone with a way in of its own uses it, also after a wait. */
    @Test
    fun aPersonTheServerHoldsAKeyForComesInWithTheKeyThePhoneHolds(): Unit =
        runBlocking {
            fake.stateFields = """"person":"custody""""
            takesDevices("/api/unlock/setup", first)
            val held = phone.hold()

            fake.insteadOfUnlocking = TestServer.jsonError(503, "unreachable")
            setup.start()
            assertTrue(state.step is SetupStep.Failed)
            assertEquals(held.openerId, phone.ring.current?.openerId)

            fake.insteadOfUnlocking = null
            setup.start()

            assertEquals(SetupStep.Done, state.step)
            assertEquals(held.openerId, phone.ring.current?.openerId)
            assertEquals(held.secret, phone.ring.current?.secret)
            assertTrue(server.requestsTo("/api/unlock/setup").isEmpty())
        }

    @Test
    fun aRefusedKeyOfAPersonTheServerHoldsAKeyForIsReplacedBySetUp(): Unit =
        runBlocking {
            fake.stateFields = """"person":"custody""""
            takesDevices("/api/unlock/setup", first)
            val removed = phone.hold(known = false)

            setup.start()

            assertEquals(first, (state.step as SetupStep.ShowingMailKey).mailKey.text)
            assertNotEquals(removed.openerId, phone.ring.current?.openerId)
        }

    /** The Mail Key screen asks about the AI providers, also when the phone came in with the key it held. */
    @Test
    fun aMailKeyNobodyKeptInCustodyStillAsksAboutAiProviders(): Unit =
        runBlocking {
            fake.stateFields =
                """"person":"custody","ai_providers":[{"address":"ai.example.org","name":null,""" +
                """"purposes":["spam"],"agreed":null}]"""
            phone.hold(DeviceKey.Stage.ShowingMailKey)
            fake.guarded("/api/unlock/mail-key", """{"mail_key":"$second"}""")

            setup.start()

            assertEquals(second, (state.step as SetupStep.ShowingMailKey).mailKey.text)
            assertEquals(listOf("ai.example.org"), state.providers.map { it.address })
        }

    @Test
    fun aRemovedPhoneIsANewOneAndAnUnreachableServerChangesNothing(): Unit =
        runBlocking {
            val held = phone.hold()
            fake.insteadOfUnlocking = TestServer.proxyForbidden()
            setup.start()
            assertTrue(state.step is SetupStep.Failed)
            assertEquals(held.openerId, phone.ring.current?.openerId)

            fake.insteadOfUnlocking = TestServer.jsonError(403, "refused")
            setup.start()
            assertEquals(SetupStep.Choosing, state.step)
            assertNull(phone.ring.current)
        }

    @Test
    fun anotherDeviceLetsThisOneIn(): Unit =
        runBlocking {
            setup.start()
            assertEquals(SetupStep.Choosing, state.step)
            var asked: Pair<String, String>? = null
            server.answer("/api/unlock/approvals") {
                val body = FakeUnlockServer.json(it)
                assertEquals("Mum's phone", body.text("label"))
                asked = body.text("opener_id") to fake.open(body)!!
                TestServer.json("""{"id":"a1","digits":"47","copy":"c","expires_at":"2026-12-29T15:12:00Z"}""")
            }
            var answer = "waiting"
            server.answer("/api/unlock/approvals/a1") { TestServer.json("""{"state":"$answer"}""") }

            setup.askAnotherDevice()
            assertEquals("47", (state.step as SetupStep.Waiting).request.digits)
            asked!!.let { (id, secret) -> fake.openers[id] = secret }
            answer = "approved"

            awaitStep { it == SetupStep.Done }
            assertEquals(asked!!.first, phone.ring.current?.openerId)
            assertEquals(DeviceKey.Stage.Ready, phone.ring.current?.stage)
        }

    @Test
    fun aNoOrAnExpiredRequestLeavesNoWayInBehind(): Unit =
        runBlocking {
            setup.start()
            server.script(
                "/api/unlock/approvals",
                TestServer.json("""{"id":"a1","digits":"47","copy":"c","expires_at":"2026-12-29T15:12:00Z"}"""),
            )
            server.script("/api/unlock/approvals/a1", TestServer.json("""{"state":"refused"}"""))
            setup.askAnotherDevice()
            awaitStep { it == SetupStep.NotLetIn(expired = false) }
            assertNull(phone.ring.current)

            server.script("/api/unlock/approvals/a1", TestServer.json("""{"state":"expired"}"""))
            setup.askAnotherDevice()
            awaitStep { it == SetupStep.NotLetIn(expired = true) }
        }

    @Test
    fun theMailKeyLetsThisPhoneInAndAWrongOneSaysSo(): Unit =
        runBlocking {
            setup.start()
            setup.chooseMailKey()
            server.script("/api/unlock/devices", TestServer.jsonError(403, "refused"))
            setup.enter(first)
            assertTrue(state.problem.orEmpty().startsWith("This Mail Key does not open"))
            assertTrue(state.step is SetupStep.EnteringMailKey)

            takesDevices("/api/unlock/devices")
            setup.enter(second)

            assertEquals(SetupStep.Done, state.step)
            assertEquals(
                second,
                FakeUnlockServer.json(server.requestsTo("/api/unlock/devices").last()).text("mail_key"),
            )
        }

    /** The phone that still opens a mailbox set aside offers it, also when another device has set the person up anew. */
    @Test
    fun aMailboxSetAsideComesBackWithTheSecretKeptForIt(): Unit =
        runBlocking {
            val old = phone.hold(user = FakeUnlockServer.USER)
            val parkedAt = "2026-12-01T08:00:00Z"
            fake.userId = "00000000-0000-4000-8000-0000000000bb"
            fake.stateFields =
                """"person":"set_up","parked":[{"id":"${FakeUnlockServer.USER}","parked_at":"$parkedAt"}]"""

            setup.start()
            assertEquals(SetupStep.Reopening(ParkedMailbox(FakeUnlockServer.USER, parkedAt)), state.step)
            setup.leaveEarlier()
            assertEquals(SetupStep.Choosing, state.step)
            assertEquals(old.openerId, phone.ring.keyOf(FakeUnlockServer.USER)?.openerId)

            setup.start()
            server.answer("/api/unlock/parked/${FakeUnlockServer.USER}/open") {
                assertEquals(old.secret, fake.open(FakeUnlockServer.json(it), FakeUnlockServer.USER))
                fake.userId = FakeUnlockServer.USER
                fake.stateFields = """"person":"set_up""""
                TestServer.json("{}")
            }
            setup.reopen()

            assertEquals(SetupStep.Done, state.step)
            assertEquals(old.openerId, phone.ring.current?.openerId)
        }

    @Test
    fun startingOverSaysWhatItMeansFirst(): Unit =
        runBlocking {
            setup.start()
            server.answer("/api/unlock/start-over") {
                if (it.method == "GET") {
                    TestServer.json(
                        """{"accounts":2,"at_provider":{"messages":18234},"only_here":{"archived_messages":412,"orders":1,"rules":0,"chats":14}}""",
                    )
                } else {
                    assertEquals("""{"confirm":true}""", OidcFixtures.bodyOf(it))
                    fake.userId = "00000000-0000-4000-8000-0000000000bb"
                    fake.stateFields = """"person":"new""""
                    TestServer.json("""{"user_id":"${fake.userId}"}""")
                }
            }
            takesDevices("/api/unlock/setup", first)

            setup.showWhatStartingOverMeans()
            val summary = (state.step as SetupStep.NothingLeft).summary
            assertEquals("18,234 mails in 2 accounts, from your mail provider", SecurityWords.comesBack(summary))
            assertEquals(listOf("412 archived mails", "1 order", "14 chats"), SecurityWords.setAside(summary))
            setup.startOver()

            assertTrue(state.step is SetupStep.ShowingMailKey)
            assertNotEquals(FakeUnlockServer.USER, phone.ring.current?.userId)
        }

    /** A store that cannot be written means nothing is sent: a way in nobody holds is never made. */
    @Test
    fun aSecretThatCannotBeKeptIsNeverSent(): Unit =
        runBlocking {
            fake.stateFields = """"person":"new""""
            val broken =
                object : DeviceKeyStore() {
                    override fun load() = emptyMap<String, DeviceKeyRing>()

                    override fun save(rings: Map<String, DeviceKeyRing>) = error("disk full")
                }
            val store = DeviceSetupStore(phone.api, broken, phone.access, server.baseUrl, "Phone", scope)

            store.start()

            assertTrue("Restart it" in (store.state.value.step as SetupStep.Failed).sentence)
            assertTrue(server.requestsTo("/api/unlock/setup").isEmpty())
        }
}
