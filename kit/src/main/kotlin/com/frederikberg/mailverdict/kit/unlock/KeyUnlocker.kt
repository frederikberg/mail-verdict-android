package com.frederikberg.mailverdict.kit.unlock

import com.frederikberg.mailverdict.contract.ContractJson
import com.frederikberg.mailverdict.contract.TransportKey
import com.frederikberg.mailverdict.contract.UnlockAnswer
import com.frederikberg.mailverdict.contract.UnlockRequest
import com.frederikberg.mailverdict.kit.auth.AuthMode
import com.frederikberg.mailverdict.kit.net.ApiError
import com.frederikberg.mailverdict.kit.net.RawResponse
import com.frederikberg.mailverdict.kit.net.RequestFactory
import com.frederikberg.mailverdict.kit.net.awaitRaw
import kotlinx.coroutines.delay
import kotlinx.serialization.DeserializationStrategy
import okhttp3.OkHttpClient
import java.io.IOException
import java.security.GeneralSecurityException
import java.util.concurrent.TimeUnit

sealed interface UnlockOutcome {
    /** The server has the keys, whether or not it lacked them before; [session] when one was asked for. */
    class Unlocked(
        val session: String? = null,
    ) : UnlockOutcome {
        override fun toString(): String = "Unlocked"
    }

    /** The server knows this way in no more: removed, or never let in. */
    data object Refused : UnlockOutcome

    /** No answer, or none that says anything about the way in. */
    data object Unavailable : UnlockOutcome
}

/**
 * Unlocks a server with a [DeviceKey]. No sign-in is involved, the secret is the proof, so a push can do it with
 * nothing but what is stored on the phone.
 */
class KeyUnlocker(
    httpClient: OkHttpClient,
    private val deviceName: String,
) {
    private val http =
        httpClient
            .newBuilder()
            .followRedirects(false)
            .followSslRedirects(false)
            .build()

    /**
     * [wantsSession] ends the session before it, so only a caller that keeps the new one asks. [timeoutMs] bounds
     * each of the two requests.
     */
    suspend fun unlock(
        key: DeviceKey,
        wantsSession: Boolean,
        timeoutMs: Long = DEFAULT_TIMEOUT_MS,
    ): UnlockOutcome {
        // The key service may be starting, or restart between the two requests: it is asked again after a pause, or its new
        // key is fetched and the secret sealed again.
        repeat(ATTEMPTS) {
            val asked = send(key.serverUrl, "/unlock/transport", null, timeoutMs) ?: return UnlockOutcome.Unavailable
            if (asked.code != OK) {
                if (!ApiError.from(asked.code, asked.body).isKeyServiceAway) return UnlockOutcome.Unavailable
                delay(PAUSE_MS)
                return@repeat
            }
            val transport = decode(TransportKey.serializer(), asked) ?: return UnlockOutcome.Unavailable
            val sealed =
                try {
                    SecretSealing.seal(key, transport)
                } catch (_: GeneralSecurityException) {
                    return UnlockOutcome.Unavailable
                } catch (_: IllegalArgumentException) {
                    return UnlockOutcome.Unavailable
                }
            val request = UnlockRequest(sealed.openerId, sealed.copy, sealed.secret, sealed.classic, wantsSession)
            val body = ContractJson.encodeToString(UnlockRequest.serializer(), request).toByteArray()
            val answer = send(key.serverUrl, "/unlock", body, timeoutMs) ?: return UnlockOutcome.Unavailable
            if (answer.code == OK) {
                val sessions = decode(UnlockAnswer.serializer(), answer)?.sessions ?: return UnlockOutcome.Unavailable
                val session = sessions.firstOrNull { it.openerId == key.openerId }?.session
                return if (wantsSession &&
                    session == null
                ) {
                    UnlockOutcome.Unavailable
                } else {
                    UnlockOutcome.Unlocked(session)
                }
            }
            // Only the server's own word ends a way in: a proxy in front of it answers 403 too.
            val error = ApiError.from(answer.code, answer.body)
            if (error.isRefusedKey) return UnlockOutcome.Refused
            when {
                error.isKeyServiceAway -> delay(PAUSE_MS)
                !error.isTransportChanged -> return UnlockOutcome.Unavailable
            }
        }
        return UnlockOutcome.Unavailable
    }

    private suspend fun send(
        serverUrl: String,
        path: String,
        body: ByteArray?,
        timeoutMs: Long,
    ): RawResponse? =
        try {
            val request =
                RequestFactory(serverUrl, deviceName) { AuthMode.None }.build(
                    path,
                    method = if (body == null) "GET" else "POST",
                    body = body,
                    contentType = body?.let { RequestFactory.JSON },
                )
            http
                .newBuilder()
                .callTimeout(timeoutMs, TimeUnit.MILLISECONDS)
                .build()
                .newCall(request)
                .awaitRaw()
        } catch (_: IOException) {
            null
        } catch (_: RequestFactory.ConfigurationError) {
            null
        }

    private fun <T> decode(
        strategy: DeserializationStrategy<T>,
        response: RawResponse,
    ): T? = runCatching { ContractJson.decodeFromString(strategy, response.body.decodeToString()) }.getOrNull()

    companion object {
        const val DEFAULT_TIMEOUT_MS = 15_000L
        private const val ATTEMPTS = 4
        internal const val PAUSE_MS = 1_000L
        private const val OK = 200
    }
}
