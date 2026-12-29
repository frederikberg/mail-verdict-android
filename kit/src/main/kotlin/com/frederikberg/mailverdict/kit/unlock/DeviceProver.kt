package com.frederikberg.mailverdict.kit.unlock

import com.frederikberg.mailverdict.contract.SealedFields
import com.frederikberg.mailverdict.kit.api.getTransportKey
import com.frederikberg.mailverdict.kit.net.ApiClient
import com.frederikberg.mailverdict.kit.net.ApiError
import kotlinx.coroutines.delay

/** The person did not confirm with their fingerprint, face or screen lock. Nothing was sent. */
class NotConfirmed : Exception("not confirmed")

/** Asks the person to confirm with their fingerprint, face or screen lock; [invoke]'s reason is the title they see. */
fun interface PresenceConfirmation {
    suspend operator fun invoke(reason: String): Boolean
}

/**
 * Shows this phone's secret again, for the steps that could let somebody else in.
 *
 * The secret has to be readable while the phone is locked, so that a push can unlock the server. What stands
 * between somebody holding this unlocked phone and those steps is therefore asked here: the person confirms before
 * the secret is read.
 */
class DeviceProver(
    private val api: ApiClient,
    private val store: DeviceKeyStore,
    private val serverOrigin: String,
    private val confirm: PresenceConfirmation,
) {
    /**
     * [reason] is what the person is asked to confirm; null for the monthly check, which lets nobody in and runs
     * without them. [copy] is the copy of the key service both secrets have to reach, when the request takes part in
     * one another device began.
     */
    suspend fun <T> prove(
        reason: String?,
        copy: String? = null,
        step: suspend (SealedFields) -> T,
    ): T {
        if (reason != null && !confirm(reason)) throw NotConfirmed()
        val key = store.ring(serverOrigin).current ?: throw ApiError.Detail("device_required", 403)
        return api.sealing(key, copy, step)
    }
}

/**
 * Seals the secret freshly and runs [step] with it; again when the key service restarted in between or is just starting,
 * which costs the server nothing and the person no question.
 */
internal suspend fun <T> ApiClient.sealing(
    key: DeviceKey,
    copy: String? = null,
    step: suspend (SealedFields) -> T,
): T {
    var attempt = 1
    while (true) {
        try {
            return step(SecretSealing.seal(key, getTransportKey(copy)))
        } catch (e: ApiError) {
            val again = e.isKeyServiceAway || (copy == null && e.isTransportChanged)
            if (!again || attempt++ >= SEALING_ATTEMPTS) throw e
            if (e.isKeyServiceAway) delay(KeyUnlocker.PAUSE_MS)
        }
    }
}

private const val SEALING_ATTEMPTS = 3
