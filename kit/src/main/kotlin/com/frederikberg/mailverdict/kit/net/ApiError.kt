package com.frederikberg.mailverdict.kit.net

import com.frederikberg.mailverdict.contract.ContractJson
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * What went wrong with a request, classified by what the caller must do about it.
 *
 * The server's own refusals are JSON with a `detail`. Anything in front of it (the login proxy)
 * answers without one, which is what separates a refused credential from a refused request: an
 * invalid bearer gets a bare non-JSON 403 from the proxy, a missing one a 401, while the app's own
 * 403s always carry a `detail`.
 */
sealed class ApiError(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause) {
    /** The server answered with a JSON body carrying `detail`. */
    class Detail(
        val detail: String,
        override val statusCode: Int,
        /** The words of an upstream service that refused what the request carried, where the answer names them. */
        val providerSaid: String? = null,
    ) : ApiError(detail)

    /** The server answered with a body that is not JSON, or has no `detail`; the status line is all there is. */
    class Http(
        override val statusCode: Int,
        val reason: String,
    ) : ApiError("HTTP $statusCode: $reason")

    /** The request never got an answer: no network, a timeout, a dropped connection. */
    class Transport(
        message: String,
        cause: Throwable? = null,
    ) : ApiError(message, cause)

    /** The answer arrived but is not the shape the app expected. */
    class Decoding(
        val technicalDetail: String,
        cause: Throwable? = null,
    ) : ApiError("The server's response could not be read.", cause)

    /**
     * A 3xx, or an HTML body, on an API call: a login page came back instead of JSON, most commonly a
     * cookie-only single sign-on redirecting a request it does not recognise.
     */
    class ProxyRequiresBrowserLogin :
        ApiError(
            "This server's login proxy wants a browser sign-in and does not accept an access token " +
                "for API requests.",
        )

    /** The HTTP status the server answered with, when it answered at all. */
    open val statusCode: Int? get() = null

    /**
     * The server or the proxy in front of it refused the credential rather than the request: a 401, or
     * a 403 that is not the app's own. Asked of the error so no call site has to remember the rule.
     */
    val isAuthenticationFailure: Boolean
        get() =
            when (this) {
                is Detail -> statusCode == 401
                is Http -> statusCode == 401 || statusCode == 403
                else -> false
            }

    /** The app itself refused this one request (a JSON 403): the credential is fine, the request is not theirs to make. */
    val isForbidden: Boolean get() = this is Detail && statusCode == 403

    /** The app refused because the signed-in user was disabled: nothing the user does makes the next request succeed. */
    val isDisabled: Boolean get() = this is Detail && statusCode == 403 && detail == DISABLED_DETAIL

    /**
     * The server removed this device from the user's list of signed-in devices, or does not recognise it
     * (`device_unrecognised`, which fails closed the same way). Renewing the token
     * would only mint another one for the same device, so nothing is retried.
     */
    val isDeviceRevoked: Boolean get() = this is Detail && detail in DEVICE_REMOVED_DETAILS

    /**
     * The server holds no keys of this person until one of their devices unlocks it, which this app does by itself
     * (`DeviceAccess`). Nothing is lost and nothing was refused.
     */
    val isLocked: Boolean get() = this is Detail && statusCode == 423 && detail == LOCKED_DETAIL

    /** The sign-in is fine, but the request carried no device session that counts. */
    val isDeviceRequired: Boolean get() = this is Detail && statusCode == 403 && detail == DEVICE_REQUIRED_DETAIL

    /** The server's own word that a way in or a Mail Key opens nothing. A proxy's 403 never says it. */
    val isRefusedKey: Boolean get() = this is Detail && statusCode == 403 && detail == REFUSED_DETAIL

    /** The key service restarted between fetching its key and using it: seal again. */
    val isTransportChanged: Boolean get() = this is Detail && detail == TRANSPORT_CHANGED_DETAIL

    /** No copy of the key service answers, for a second or two while a server that runs a single one is updated. */
    val isKeyServiceAway: Boolean get() = this is Detail && statusCode == 503 && detail == KEY_SERVICE_AWAY_DETAIL

    /** Nothing was asked of a working mailbox: no connection, or a server that is catching up. The same request later is worth it. */
    val isNotReached: Boolean get() = this is Transport || isLocked

    /**
     * No working server answered: no network, a timeout, a gateway in front saying the server is down, or a server that
     * is catching up. It is what a saved copy stands in for, never for a refusal or a missing thing.
     */
    val isServerUnreachable: Boolean
        get() = isNotReached || isKeyServiceAway || (this is Http && statusCode in setOf(502, 503, 504))

    /** Whether a refused request is worth sending again under a renewed token. */
    val canBeRenewed: Boolean get() = isAuthenticationFailure && !isDeviceRevoked

    /** Whether the session is over: a rejected credential, a disabled user or a revoked device. */
    val endsSession: Boolean get() = isAuthenticationFailure || isDisabled || isDeviceRevoked

    /** What the person should see; never empty. */
    val userMessage: String
        get() =
            when {
                isLocked -> "MailVerdict is catching up. This continues by itself in a moment."
                isDeviceRequired -> "Open MailVerdict on this phone to go on."
                else -> message.orEmpty().ifBlank { "Something went wrong." }
            }

    companion object {
        /** The `detail` the server's auth layer answers a disabled user with. */
        const val DISABLED_DETAIL = "user_disabled"

        /** The `detail` of the 401 a revoked device gets. */
        const val DEVICE_REVOKED_DETAIL = "device_revoked"

        /** The `detail` of the 401 a device the server does not recognise gets. */
        const val DEVICE_UNRECOGNISED_DETAIL = "device_unrecognised"

        private const val LOCKED_DETAIL = "locked"
        private const val DEVICE_REQUIRED_DETAIL = "device_required"
        private const val REFUSED_DETAIL = "refused"
        private const val KEY_SERVICE_AWAY_DETAIL = "unreachable"
        private const val TRANSPORT_CHANGED_DETAIL = "transport_changed"

        /** Stands for a server that could not be unlocked just now. */
        fun catchingUp(): ApiError = Detail(LOCKED_DETAIL, 423)

        private val DEVICE_REMOVED_DETAILS = setOf(DEVICE_REVOKED_DETAIL, DEVICE_UNRECOGNISED_DETAIL)

        /** Classifies a non-2xx answer the transport already has in hand. */
        fun from(
            statusCode: Int,
            body: ByteArray,
        ): ApiError {
            val json = runCatching { ContractJson.parseToJsonElement(body.decodeToString()) }.getOrNull() as? JsonObject
            val detail = json?.string("detail")
            return if (detail != null) {
                Detail(detail, statusCode, json.string("provider_said"))
            } else {
                Http(statusCode, reasonPhrase(statusCode))
            }
        }

        private fun JsonObject.string(name: String): String? =
            (get(name) as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull?.takeIf { it.isNotEmpty() }

        private fun reasonPhrase(statusCode: Int): String =
            when (statusCode) {
                400 -> "Bad Request"
                401 -> "Unauthorized"
                403 -> "Forbidden"
                404 -> "Not Found"
                409 -> "Conflict"
                413 -> "Payload Too Large"
                422 -> "Unprocessable Entity"
                429 -> "Too Many Requests"
                500 -> "Internal Server Error"
                501 -> "Not Implemented"
                502 -> "Bad Gateway"
                503 -> "Service Unavailable"
                504 -> "Gateway Timeout"
                else -> "Error"
            }
    }
}
