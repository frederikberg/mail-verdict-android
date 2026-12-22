package com.frederikberg.mailverdict.kit.contacts

import com.frederikberg.mailverdict.contract.AddressbookSummaryResponse
import com.frederikberg.mailverdict.contract.ContactResponse
import com.frederikberg.mailverdict.contract.ContractJson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * A read of the whole book that stopped before its end: where to go on from, which contacts it had seen,
 * and what its first page said (the book's size and the token the read stands for).
 */
@Serializable
data class ContactReadProgress(
    val cursor: String,
    val seen: List<String>,
    val total: Int? = null,
    val syncToken: String? = null,
)

/** The address book as the phone keeps it between launches. */
@Serializable
data class SavedContacts(
    val contacts: List<ContactResponse>,
    val addressbooks: List<AddressbookSummaryResponse> = emptyList(),
    val groupCards: List<ContactGroupCard> = emptyList(),
    /** When a read of the whole book last finished; null until one has. */
    val completeAtMs: Long? = null,
    val progress: ContactReadProgress? = null,
    /** What the next refresh asks the server's changes since; null until a whole read has finished. */
    val syncToken: String? = null,
    /** The contacts last mailed with, most recent first. */
    val recent: List<String> = emptyList(),
)

/** Where the address book is kept on the phone. */
interface ContactCopy {
    suspend fun read(): SavedContacts?

    suspend fun write(saved: SavedContacts)
}

/** Keeps nothing: fixture runs. */
object NoContactCopy : ContactCopy {
    override suspend fun read(): SavedContacts? = null

    override suspend fun write(saved: SavedContacts) = Unit
}

/**
 * One JSON file, written through a temporary file and an atomic move so a reader never sees half of it.
 * A file that cannot be read is deleted, and the book is read from the server again.
 */
class FileContactCopy(
    private val file: File,
) : ContactCopy {
    @Serializable
    private class CopyFile(
        val version: Int,
        val saved: SavedContacts,
    )

    private val lock = Mutex()

    override suspend fun read(): SavedContacts? =
        io {
            if (!file.isFile) return@io null
            val decoded =
                runCatching {
                    ContractJson
                        .decodeFromString(
                            CopyFile.serializer(),
                            file.readText(),
                        ).takeIf { it.version == VERSION }
                }.getOrNull()
            if (decoded == null) file.delete()
            decoded?.saved
        }

    override suspend fun write(saved: SavedContacts) =
        io {
            file.parentFile?.mkdirs()
            val temp = File(file.parentFile, file.name + ".tmp")
            temp.writeText(ContractJson.encodeToString(CopyFile.serializer(), CopyFile(VERSION, saved)))
            Files.move(
                temp.toPath(),
                file.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE,
            )
            Unit
        }

    private suspend fun <T> io(block: () -> T): T = withContext(Dispatchers.IO) { lock.withLock { block() } }

    private companion object {
        const val VERSION = 1
    }
}
