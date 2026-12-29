package com.frederikberg.mailverdict.kit.unlock

import com.frederikberg.mailverdict.kit.auth.SealedFile
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.File
import java.security.SecureRandom
import java.util.Base64
import java.util.UUID
import javax.crypto.AEADBadTagException
import javax.crypto.SecretKey

/**
 * What this phone holds to open one person's mailbox on one server: its way in.
 *
 * The secret is made on the phone and leaves it only sealed to the server's key service
 * ([SecretSealing]). Whoever has it can unlock that person, so it is never printed.
 */
@Serializable
data class DeviceKey(
    @SerialName("opener_id") val openerId: String,
    /** 32 bytes, in base64. */
    val secret: String,
    @SerialName("user_id") val userId: String,
    @SerialName("server_url") val serverUrl: String,
    val session: String? = null,
    val stage: Stage,
) {
    /** How far the way in has come. */
    @Serializable
    enum class Stage {
        /** Sent with the person's first set-up; the answer, and with it the Mail Key, was not seen. */
        @SerialName("setting_up")
        SettingUp,

        /** Sent with a request to be let in, or with the Mail Key; not known to open yet. */
        @SerialName("asking")
        Asking,

        /** Opens, but the person has not saved the Mail Key made with it. */
        @SerialName("showing_mail_key")
        ShowingMailKey,

        @SerialName("ready")
        Ready,

        ;

        /** Whether the server is known to have taken this way in. */
        val opens: Boolean get() = this == ShowingMailKey || this == Ready
    }

    override fun toString(): String = "DeviceKey(openerId=$openerId, stage=$stage)"

    companion object {
        private const val SECRET_BYTES = 32

        fun generate(
            userId: String,
            serverUrl: String,
            stage: Stage,
        ): DeviceKey {
            val secret = ByteArray(SECRET_BYTES).also(SecureRandom()::nextBytes)
            return DeviceKey(
                openerId = UUID.randomUUID().toString(),
                secret = Base64.getEncoder().encodeToString(secret),
                userId = userId,
                serverUrl = serverUrl,
                stage = stage,
            )
        }
    }
}

/**
 * Every way in this phone holds for one server: the one in use, and those of people or mailboxes it was set
 * up for earlier. An earlier one is kept because it still opens what it was made for: a person signing in
 * again, or a mailbox that was set aside and comes back.
 */
@Serializable
data class DeviceKeyRing(
    val current: DeviceKey? = null,
    val earlier: List<DeviceKey> = emptyList(),
) {
    fun keyOf(userId: String): DeviceKey? =
        current?.takeIf { it.userId == userId } ?: earlier.firstOrNull { it.userId == userId }

    /** With [key] in use, in place of any other for the same person. */
    fun using(key: DeviceKey): DeviceKeyRing {
        val replaced = listOfNotNull(current?.takeIf { it.userId != key.userId })
        return DeviceKeyRing(key, replaced + earlier.filterNot { it.userId == key.userId })
    }

    /** Without a way in the server refused. */
    fun forgetting(openerId: String): DeviceKeyRing =
        DeviceKeyRing(
            current?.takeIf { it.openerId != openerId },
            earlier.filterNot { it.openerId == openerId },
        )

    /** Signed out: nothing is in use, and what was stays for the next sign-in, without its session. */
    fun putAway(): DeviceKeyRing {
        val key = current ?: return this
        return DeviceKeyRing(null, listOf(key.copy(session = null)) + earlier.filterNot { it.userId == key.userId })
    }
}

/** The store of the ways in could not answer. That is not the same as holding none. */
class DeviceKeyStoreException(
    cause: Throwable,
) : Exception("The phone's part of the lock could not be read or written.", cause)

/**
 * Where the rings live, by server origin: a sealed file on a phone, memory in tests and fixture runs. Reading and
 * writing throw [DeviceKeyStoreException] when the store cannot answer: a caller that took that for "holds none"
 * would set the person up again.
 */
abstract class DeviceKeyStore {
    private var cached: Map<String, DeviceKeyRing>? = null

    protected abstract fun load(): Map<String, DeviceKeyRing>

    protected abstract fun save(rings: Map<String, DeviceKeyRing>)

    /** Every server's ring, for a wake push, which does not say which server asks. */
    @Synchronized
    fun rings(): Map<String, DeviceKeyRing> = cached ?: guarded { load() }.also { cached = it }

    fun ring(serverOrigin: String): DeviceKeyRing = rings()[serverOrigin] ?: DeviceKeyRing()

    /** Returns once the change is on disk. */
    @Synchronized
    fun update(
        serverOrigin: String,
        change: (DeviceKeyRing) -> DeviceKeyRing,
    ) {
        val rings = rings()
        val next = rings + (serverOrigin to change(rings[serverOrigin] ?: DeviceKeyRing()))
        if (next == rings) return
        guarded { save(next) }
        cached = next
    }

    private inline fun <T> guarded(work: () -> T): T =
        try {
            work()
        } catch (e: Exception) {
            throw DeviceKeyStoreException(e)
        }
}

class InMemoryDeviceKeyStore(
    private var rings: Map<String, DeviceKeyRing> = emptyMap(),
) : DeviceKeyStore() {
    override fun load() = rings

    override fun save(rings: Map<String, DeviceKeyRing>) {
        this.rings = rings
    }
}

/**
 * Keeps the rings in one [SealedFile]. The key that seals it never leaves this phone, so the file opens nowhere
 * else. A file sealed under a key that is gone, which is what a copied or restored one is, holds nothing for
 * this phone; a keystore that does not answer is an error and never an empty ring.
 */
class SealedFileDeviceKeyStore(
    file: File,
    key: () -> SecretKey,
) : DeviceKeyStore() {
    private val sealed = SealedFile(file, key)
    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = MapSerializer(String.serializer(), DeviceKeyRing.serializer())

    override fun load(): Map<String, DeviceKeyRing> {
        val plain =
            try {
                sealed.open()
            } catch (_: AEADBadTagException) {
                null
            }
        return plain?.let { json.decodeFromString(serializer, it.decodeToString()) }.orEmpty()
    }

    override fun save(rings: Map<String, DeviceKeyRing>) =
        sealed.write(json.encodeToString(serializer, rings).toByteArray())
}

object ServerOrigin {
    /**
     * `scheme://host[:port]`, lowercased: what everything kept for a server is filed under, so a trailing slash or a
     * path on the typed address never makes the same server look new. An address that is no URL stands for itself.
     */
    fun of(serverUrl: String): String {
        val url = serverUrl.trim().toHttpUrlOrNull() ?: return serverUrl.trim()
        val port = if (url.port == okhttp3.HttpUrl.defaultPort(url.scheme)) "" else ":${url.port}"
        return "${url.scheme}://${url.host}$port"
    }
}
