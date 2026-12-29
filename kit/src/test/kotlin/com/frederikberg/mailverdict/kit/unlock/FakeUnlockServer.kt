package com.frederikberg.mailverdict.kit.unlock

import com.frederikberg.mailverdict.kit.OidcFixtures
import com.frederikberg.mailverdict.kit.TestServer
import com.frederikberg.mailverdict.kit.net.ApiClient
import com.frederikberg.mailverdict.kit.net.RequestFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.MockResponse
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import org.conscrypt.Conscrypt
import org.conscrypt.HpkeContextRecipient
import org.conscrypt.HpkeSuite
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.util.Base64
import java.util.concurrent.CopyOnWriteArrayList

/**
 * The key-service side of `/api/unlock`: holds a real X-Wing key and opens what a phone sealed, so a secret sealed wrongly
 * fails here as it would on the server.
 */
class FakeUnlockServer(
    val server: TestServer,
) {
    /** The secrets the server takes, by way-in id. */
    val openers = HashMap<String, String>()

    /** What `POST /unlock` answers instead of looking at the secret. */
    @Volatile var insteadOfUnlocking: MockResponse? = null

    @Volatile var locked = false

    /** How long an unlocking takes, for requests that meet it under way. */
    @Volatile var unlockTakesMs = 0L

    @Volatile var stateFields = """"person":"set_up""""

    @Volatile var userId = USER

    /** Whose way in `POST /unlock` opens, when that is not [userId]'s. */
    @Volatile var sealedFor: String? = null
    private var sessions = 0
    private var copies = 0

    @Volatile private var keys: KeyPair = newKeys()

    /** The session the server counts; null refuses every one. */
    @Volatile var session: String? = null

    init {
        server.answer("/api/unlock/transport") { TestServer.json(transportJson()) }
        server.answer("/api/unlock/state") {
            TestServer.json("""{"user_id":"$userId","locked":$locked,"wanted":$locked,$stateFields}""")
        }
        server.answer("/api/unlock") { unlock(it) }
        server.script("/api/me", TestServer.json(ME))
    }

    fun transportJson() =
        """{"copy":"${copies.toString().padStart(
            16,
            '0',
        )}","hybrid":"${encode(raw(keys))}","x25519":"${encode(ByteArray(32) { 9 })}"}"""

    /** The copy restarted: its key is another one. */
    fun restartKeyService() {
        keys = newKeys()
        copies++
    }

    /** The secret in the request, opened; null when it was not sealed for this server, person and way in. */
    fun open(
        sealed: JsonObject,
        user: String = userId,
    ): String? {
        val bytes = Base64.getDecoder().decode(sealed.text("secret"))
        val recipient = HpkeContextRecipient.getInstance(SUITE, provider)
        val info = """["mail-verdict","device secret","$user","${sealed.text("opener_id")}"]""".toByteArray()
        return runCatching {
            recipient.init(bytes.copyOf(ENCAPSULATED), keys.private, info)
            encode(recipient.open(bytes.copyOfRange(ENCAPSULATED, bytes.size), ByteArray(0)))
        }.getOrNull()
    }

    private fun unlock(request: RecordedRequest): MockResponse {
        insteadOfUnlocking?.let { return it }
        val body = json(request)
        val opener = body.text("opener_id")
        val secret = open(body, sealedFor ?: userId)
        if (secret == null || openers[opener] != secret) return TestServer.jsonError(403, "refused")
        locked = false
        val issued =
            if (body["session"]?.jsonPrimitive?.booleanOrNull == true) {
                session = "session-${++sessions}"
                """{"opener_id":"$opener","session":"$session","expires_at":null}"""
            } else {
                ""
            }
        return TestServer.json("""{"unlocked":["$userId"],"sessions":[$issued]}""", delayMs = unlockTakesMs)
    }

    /** What a route behind the device session answers: refused, locked, or [body]. */
    fun guarded(
        path: String,
        body: String,
    ) = server.answer(path) { request ->
        val carried = request.headers["X-Device-Session"]
        when {
            carried == null || carried != session -> TestServer.jsonError(403, "device_required")
            locked -> TestServer.jsonError(423, "locked")
            else -> TestServer.json(body)
        }
    }

    /** A phone's connection to this server, without the screens. */
    inner class Phone(
        scope: CoroutineScope,
        val store: DeviceKeyStore = InMemoryDeviceKeyStore(),
    ) {
        val origin = ServerOrigin.of(server.baseUrl)
        val events = CopyOnWriteArrayList<DeviceAccessEvent>()
        val unlocker = KeyUnlocker(OkHttpClient(), "Test phone")
        val access = DeviceAccess(origin, store, unlocker, scope, events::add)
        val api =
            ApiClient(
                RequestFactory(server.baseUrl, "Test phone", { access.session }) { OidcFixtures.mode() },
                OkHttpClient(),
                deviceAccess = access,
            )
        val ring get() = store.ring(origin)

        /** Gives the phone a way in, one the server takes when [known]. */
        fun hold(
            stage: DeviceKey.Stage = DeviceKey.Stage.Ready,
            known: Boolean = true,
            user: String = userId,
        ): DeviceKey {
            val key = DeviceKey.generate(user, server.baseUrl, stage)
            store.update(origin) { it.using(key) }
            if (known) openers[key.openerId] = key.secret
            return key
        }
    }

    companion object {
        const val USER = "00000000-0000-4000-8000-0000000000aa"
        const val ME =
            """{"user_id":"$USER","email":"mum@example.com","display_name":"Mum","role":"user","disabled":false}"""
        private const val ENCAPSULATED = 1120
        private val provider = Conscrypt.newProvider()
        private val SUITE =
            HpkeSuite(HpkeSuite.KEM_XWING, HpkeSuite.KDF_HKDF_SHA256, HpkeSuite.AEAD_CHACHA20POLY1305).name()

        private fun newKeys() = KeyPairGenerator.getInstance("XWING", provider).generateKeyPair()

        /** The public key as the server sends it, without the wrapping Java puts around it. */
        private fun raw(
            keys: KeyPair,
        ): ByteArray = keys.public.encoded.let { it.copyOfRange(it.size - PUBLIC, it.size) }

        private const val PUBLIC = 1216

        fun encode(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)

        fun json(request: RecordedRequest): JsonObject =
            Json.parseToJsonElement(OidcFixtures.bodyOf(request)).jsonObject

        fun JsonObject.text(name: String): String = get(name)?.jsonPrimitive?.contentOrNull.orEmpty()
    }
}
