package com.frederikberg.mailverdict.kit.avatars

import com.frederikberg.mailverdict.contract.ContactPhotoIndexEntry
import com.frederikberg.mailverdict.contract.ContactPhotoIndexResponse
import com.frederikberg.mailverdict.kit.net.ApiError
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AvatarDirectoryTest {
    private var now = 1_000_000L
    private val reads = mutableListOf<String>()
    private var failing = false

    private val entry = ContactPhotoIndexEntry("c1", "/api/contacts/c1/photo")
    private val directory =
        AvatarDirectory(
            loadIndex = { account ->
                reads += account
                if (failing) throw ApiError.Transport("offline")
                ContactPhotoIndexResponse(
                    mapOf(
                        "Ada@Example.com" to entry,
                        "bad@example.com" to ContactPhotoIndexEntry("c2", "ftp://example.com/p.png"),
                        "remote@example.com" to ContactPhotoIndexEntry("c3", "https://img.example.net/p.png"),
                    ),
                )
            },
            nowMs = { now },
            maxAgeMs = 1000,
            retryAfterFailureMs = 100,
        )

    @Test
    fun anIndexIsReadOncePerAccountAndKeyedByLowerCasedAddress() =
        runBlocking {
            directory.ensure(listOf("a1", "a2"))
            directory.ensure(listOf("a1"))
            assertEquals(listOf("a1", "a2"), reads)
            val photos = directory.photos.value
            assertEquals(AvatarPhotoSource.Embedded("c1"), photos["a1"]?.get("ada@example.com"))
            assertEquals(
                AvatarPhotoSource.Remote("https://img.example.net/p.png"),
                photos["a2"]?.get("remote@example.com"),
            )
            assertNull("neither http(s) nor a path of the server", photos["a1"]?.get("bad@example.com"))
        }

    @Test
    fun anOldIndexIsReadAgainAndAFailureKeepsWhatWasKnown() =
        runBlocking {
            directory.ensure(listOf("a1"))
            now += 1001
            failing = true
            directory.ensure(listOf("a1"))
            assertEquals(2, reads.size)
            assertEquals(AvatarPhotoSource.Embedded("c1"), directory.photos.value["a1"]?.get("ada@example.com"))
            // A failed read is not retried at once, and is after a short wait.
            directory.ensure(listOf("a1"))
            assertEquals(2, reads.size)
            now += 101
            failing = false
            directory.ensure(listOf("a1"))
            assertEquals(3, reads.size)
        }
}
