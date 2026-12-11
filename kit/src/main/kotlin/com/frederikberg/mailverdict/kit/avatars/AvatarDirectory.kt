package com.frederikberg.mailverdict.kit.avatars

import com.frederikberg.mailverdict.contract.ContactPhotoIndexResponse
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Which senders have a photo, per account: one request for an account's whole address book, kept
 * for [maxAgeMs], never a request per row. The index is per account because a third-party photo is
 * listed only for a sender that account allowlists.
 */
class AvatarDirectory(
    private val loadIndex: suspend (accountId: String) -> ContactPhotoIndexResponse,
    private val nowMs: () -> Long = System::currentTimeMillis,
    private val maxAgeMs: Long = MAX_AGE_MS,
    private val retryAfterFailureMs: Long = RETRY_AFTER_FAILURE_MS,
) {
    private val lock = Mutex()
    private val readAt = HashMap<String, Long>()
    private val failedAt = HashMap<String, Long>()
    private val _photos = MutableStateFlow<Map<String, Map<String, AvatarPhotoSource>>>(emptyMap())

    /** Photo source by account id, then by lower-cased sender address. */
    val photos: StateFlow<Map<String, Map<String, AvatarPhotoSource>>> = _photos.asStateFlow()

    /** Reads the index of every account in [accountIds] whose last read is missing or too old; an index that cannot be read leaves what was known. */
    suspend fun ensure(accountIds: Collection<String>) {
        lock.withLock {
            for (accountId in accountIds) {
                val now = nowMs()
                val fresh = readAt[accountId]?.let { now - it < maxAgeMs } == true
                val waiting = failedAt[accountId]?.let { now - it < retryAfterFailureMs } == true
                if (fresh || waiting) continue
                try {
                    val index = loadIndex(accountId)
                    val sources =
                        index.byEmail.entries
                            .mapNotNull { (email, entry) ->
                                AvatarPhotoSource.of(entry)?.let { email.lowercase() to it }
                            }.toMap()
                    readAt[accountId] = now
                    failedAt.remove(accountId)
                    _photos.value = _photos.value + (accountId to sources)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    failedAt[accountId] = now
                }
            }
        }
    }

    companion object {
        const val MAX_AGE_MS = 10 * 60 * 1000L
        const val RETRY_AFTER_FAILURE_MS = 60 * 1000L
    }
}
