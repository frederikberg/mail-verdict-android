package com.frederikberg.mailverdict.kit.cache

import com.frederikberg.mailverdict.contract.ContractJson
import com.frederikberg.mailverdict.contract.OrderDetail
import com.frederikberg.mailverdict.contract.OrderListItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** An order as it was last read: everything a ticket shows at a gate without reception. */
data class SavedOrder(
    val detail: OrderDetail,
    val savedAtMs: Long,
)

/** The first page of one orders view as it was last read. */
data class SavedOrderList(
    val items: List<OrderListItem>,
    val savedAtMs: Long,
)

/**
 * Orders and tickets kept on the device for when the server cannot be reached: recent order details,
 * the first page of each view, and the PNG of every code. Nothing reads it while the server answers.
 */
interface OrderOfflineCache {
    suspend fun saveOrder(detail: OrderDetail)

    suspend fun order(orderId: String): SavedOrder?

    /** [key] names the view; only one page is kept. */
    suspend fun saveOrderList(
        key: String,
        items: List<OrderListItem>,
    )

    suspend fun orderList(key: String): SavedOrderList?

    /** A fact id names one code for as long as the fact exists, so it is the key. */
    suspend fun saveCode(
        factId: String,
        png: ByteArray,
    )

    suspend fun code(factId: String): ByteArray?
}

/** Keeps nothing: fixture runs and tests that do not exercise offline tickets. */
object NoOrderOfflineCache : OrderOfflineCache {
    override suspend fun saveOrder(detail: OrderDetail) = Unit

    override suspend fun order(orderId: String): SavedOrder? = null

    override suspend fun saveOrderList(
        key: String,
        items: List<OrderListItem>,
    ) = Unit

    override suspend fun orderList(key: String): SavedOrderList? = null

    override suspend fun saveCode(
        factId: String,
        png: ByteArray,
    ) = Unit

    override suspend fun code(factId: String): ByteArray? = null
}

/**
 * One JSON file per order and per view, one PNG per code, under [directory]. Each kind is bounded by
 * [Budget] and evicted least recently used first by modification time, which every save and read sets.
 * A file that cannot be read is deleted: the next read from the server writes it again.
 */
class FileOrderOfflineCache(
    private val directory: File,
    private val budget: Budget = Budget(),
    private val nowMs: () -> Long = System::currentTimeMillis,
) : OrderOfflineCache {
    data class Budget(
        val orders: Int = 100,
        val lists: Int = 12,
        val codes: Int = 150,
        val codeBytes: Long = 30L * 1024 * 1024,
    )

    @Serializable
    private class OrderFile(
        val version: Int,
        val savedAtMs: Long,
        val detail: OrderDetail,
    )

    @Serializable
    private class ListFile(
        val version: Int,
        val savedAtMs: Long,
        val items: List<OrderListItem>,
    )

    private val lock = Mutex()
    private val orders = File(directory, "orders")
    private val lists = File(directory, "order-lists")
    private val codes = File(directory, "order-codes")

    override suspend fun saveOrder(detail: OrderDetail) =
        io {
            val file = OrderFile(VERSION, nowMs(), detail)
            write(
                File(orders, safeName(detail.id) + ".json"),
                ContractJson.encodeToString(OrderFile.serializer(), file),
            )
            prune(orders, budget.orders)
        }

    override suspend fun order(orderId: String): SavedOrder? =
        io {
            readJson(File(orders, safeName(orderId) + ".json")) { text ->
                ContractJson.decodeFromString(OrderFile.serializer(), text).takeIf { it.version == VERSION }?.let {
                    SavedOrder(it.detail, it.savedAtMs)
                }
            }
        }

    override suspend fun saveOrderList(
        key: String,
        items: List<OrderListItem>,
    ) = io {
        val file = ListFile(VERSION, nowMs(), items)
        write(File(lists, safeName(key) + ".json"), ContractJson.encodeToString(ListFile.serializer(), file))
        prune(lists, budget.lists)
    }

    override suspend fun orderList(key: String): SavedOrderList? =
        io {
            readJson(File(lists, safeName(key) + ".json")) { text ->
                ContractJson.decodeFromString(ListFile.serializer(), text).takeIf { it.version == VERSION }?.let {
                    SavedOrderList(it.items, it.savedAtMs)
                }
            }
        }

    override suspend fun saveCode(
        factId: String,
        png: ByteArray,
    ) = io {
        write(File(codes, safeName(factId) + ".png"), png)
        prune(codes, budget.codes, budget.codeBytes)
    }

    override suspend fun code(factId: String): ByteArray? =
        io {
            val file = File(codes, safeName(factId) + ".png")
            if (!file.isFile) return@io null
            runCatching { file.readBytes() }.getOrNull()?.also { file.setLastModified(nowMs()) }
        }

    private suspend fun <T> io(block: () -> T): T = withContext(Dispatchers.IO) { lock.withLock { block() } }

    private fun <T : Any> readJson(
        file: File,
        decode: (String) -> T?,
    ): T? {
        if (!file.isFile) return null
        val decoded = runCatching { decode(file.readText()) }.getOrNull()
        if (decoded == null) {
            file.delete()
            return null
        }
        file.setLastModified(nowMs())
        return decoded
    }

    private fun write(
        target: File,
        text: String,
    ) = write(target, text.toByteArray())

    /** Through a temporary file and an atomic move, so a reader never sees half a file. */
    private fun write(
        target: File,
        bytes: ByteArray,
    ) {
        target.parentFile.mkdirs()
        val temp = File(target.parentFile, target.name + ".tmp")
        temp.writeBytes(bytes)
        Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        target.setLastModified(nowMs())
    }

    private fun prune(
        dir: File,
        maxFiles: Int,
        maxBytes: Long = Long.MAX_VALUE,
    ) {
        val files =
            dir.listFiles { f -> f.isFile && !f.name.endsWith(".tmp") }?.sortedByDescending { it.lastModified() }
                ?: return
        var bytes = 0L
        files.forEachIndexed { index, file ->
            bytes += file.length()
            if (index >= maxFiles || bytes > maxBytes) file.delete()
        }
    }

    private fun safeName(key: String): String = key.replace(Regex("[^A-Za-z0-9._-]"), "_")

    private companion object {
        const val VERSION = 1
    }
}
