package com.frederikberg.mailverdict.kit.avatars

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class AvatarPhotoLoaderTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val fetches = AtomicInteger()
    private var now = 0L

    @After
    fun stop() = scope.cancel()

    private fun source(n: Int) = AvatarPhotoSource.Embedded("c$n")

    private fun loader(
        maxWeight: Int = 100,
        gate: CompletableDeferred<Unit>? = null,
        bytes: (AvatarPhotoSource) -> ByteArray? = { ByteArray(10) },
    ) = AvatarPhotoLoader<String>(
        scope,
        fetch = {
            fetches.incrementAndGet()
            gate?.await()
            bytes(it)
        },
        decode = { "img${it.size}" },
        weigh = { 10 },
        maxWeight = maxWeight,
        failureTtlMs = 1000,
        nowMs = { now },
    )

    private fun <T> eventually(block: suspend CoroutineScope.() -> T): T =
        runBlocking { withTimeout(10_000) { block() } }

    /** A cache by contact alone would keep drawing the old picture after the person changed it. */
    @Test
    fun aPhotoWhoseVersionChangedIsFetchedAgain() =
        eventually {
            val loader = loader()
            loader.load(AvatarPhotoSource.Embedded("c1", "v1"))
            loader.load(AvatarPhotoSource.Embedded("c1", "v1"))
            assertEquals(1, fetches.get())

            loader.load(AvatarPhotoSource.Embedded("c1", "v2"))
            assertEquals(2, fetches.get())
        }

    @Test
    fun manyRowsAskingForOneSourceFetchItOnceAndALaterRowGetsItAtOnce() =
        eventually {
            val gate = CompletableDeferred<Unit>()
            val loader = loader(gate = gate)
            val rows = List(5) { async { loader.load(source(1)) } }
            while (fetches.get() == 0) delay(5)
            gate.complete(Unit)
            assertEquals(List(5) { "img10" }, rows.map { it.await() })
            assertEquals(1, fetches.get())
            assertEquals("img10", loader.cached(source(1)))
        }

    @Test
    fun aRowThatScrolledAwayDoesNotCancelTheFetchOthersWaitOn() =
        eventually {
            val gate = CompletableDeferred<Unit>()
            val loader = loader(gate = gate)
            val leaving = async { loader.load(source(1)) }
            val staying = async { loader.load(source(1)) }
            while (fetches.get() == 0) delay(5)
            leaving.cancel()
            gate.complete(Unit)
            assertEquals("img10", staying.await())
        }

    @Test
    fun theLeastRecentlyDrawnImageLeavesFirstWhenTheCacheIsFull() =
        eventually {
            val loader = loader(maxWeight = 30)
            for (n in 1..3) loader.load(source(n))
            loader.cached(source(1)) // drawn again: now the newest
            loader.load(source(4))
            assertEquals("img10", loader.cached(source(1)))
            assertNull(loader.cached(source(2)))
            assertEquals("img10", loader.cached(source(4)))
        }

    @Test
    fun aSourceThatCannotBeReadIsNotAskedForAgainUntilItsWaitIsOver() =
        eventually {
            val loader = loader(bytes = { null })
            assertNull(loader.load(source(1)))
            assertNull(loader.load(source(1)))
            assertEquals(1, fetches.get())
            now += 1001
            assertNull(loader.load(source(1)))
            assertEquals(2, fetches.get())
        }
}
