package com.frederikberg.mailverdict.kit.avatars

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * Photos by source, fetched once and kept: a bounded cache of decoded images ([T] is a bitmap in the
 * app), the least recently drawn dropped first. A source being fetched is fetched once however many
 * rows ask for it, and the fetch belongs to [scope], not to a row that scrolled away. A source that
 * could not be read is not asked for again for [failureTtlMs].
 */
class AvatarPhotoLoader<T : Any>(
    private val scope: CoroutineScope,
    private val fetch: suspend (AvatarPhotoSource) -> ByteArray?,
    private val decode: (ByteArray) -> T?,
    private val weigh: (T) -> Int,
    private val maxWeight: Int = DEFAULT_MAX_WEIGHT,
    private val failureTtlMs: Long = FAILURE_TTL_MS,
    private val nowMs: () -> Long = System::currentTimeMillis,
    maxConcurrent: Int = MAX_CONCURRENT,
) {
    private val lock = Any()
    private val cache = LinkedHashMap<AvatarPhotoSource, T>(16, 0.75f, true)
    private var weight = 0
    private val failedAt = HashMap<AvatarPhotoSource, Long>()
    private val inFlight = HashMap<AvatarPhotoSource, Deferred<T?>>()
    private val slots = Semaphore(maxConcurrent)

    /** The image if it is already here: what a row that scrolls back draws in its first frame. */
    fun cached(source: AvatarPhotoSource): T? = synchronized(lock) { cache[source] }

    /** The image, fetched if it is not here yet; null when the source cannot be read. */
    suspend fun load(source: AvatarPhotoSource): T? {
        val job =
            synchronized(lock) {
                cache[source]?.let { return it }
                if (failedAt[source]?.let { nowMs() - it < failureTtlMs } == true) return null
                inFlight.getOrPut(source) { scope.async(start = CoroutineStart.LAZY) { read(source) } }
            }
        job.start()
        return job.await()
    }

    private suspend fun read(source: AvatarPhotoSource): T? {
        val image =
            try {
                slots.withPermit { fetch(source)?.let(decode) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        synchronized(lock) {
            inFlight.remove(source)
            if (image == null) {
                failedAt[source] = nowMs()
            } else {
                failedAt.remove(source)
                cache.put(source, image)?.let { weight -= weigh(it) }
                weight += weigh(image)
                val oldest = cache.entries.iterator()
                while (weight > maxWeight && cache.size > 1 && oldest.hasNext()) {
                    val entry = oldest.next()
                    if (entry.key == source) continue
                    weight -= weigh(entry.value)
                    oldest.remove()
                }
            }
        }
        return image
    }

    companion object {
        const val DEFAULT_MAX_WEIGHT = 8 * 1024 * 1024
        const val FAILURE_TTL_MS = 5 * 60 * 1000L
        const val MAX_CONCURRENT = 4
        const val MAX_PHOTO_BYTES = 4 * 1024 * 1024
    }
}
