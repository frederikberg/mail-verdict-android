package com.frederikberg.mailverdict.kit.calendar

import com.frederikberg.mailverdict.contract.CalendarResponse
import com.frederikberg.mailverdict.contract.ContractJson
import com.frederikberg.mailverdict.contract.EventInstanceOut
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.YearMonth

/** One month as it was last read from the server. */
@Serializable
data class SavedMonth(
    val events: List<EventInstanceOut>,
    val truncated: Boolean,
    @SerialName("saved_at_ms") val savedAtMs: Long,
)

/** The calendars, the person's own addresses and what a new event starts from, as they were last read. */
@Serializable
data class SavedDirectory(
    val calendars: List<CalendarResponse>,
    @SerialName("own_addresses") val ownAddresses: Set<String>,
    /** Each mail identity's address by its id; empty in a copy saved before it was kept. */
    @SerialName("identity_addresses") val identityAddresses: Map<String, String> = emptyMap(),
    /** The address of the identity each calendar is linked to, by calendar id, lower-cased. */
    @SerialName("calendar_addresses") val calendarAddresses: Map<String, String> = emptyMap(),
    /** The person's new-event settings; null until read once, so a sheet opened offline knows the length. */
    val settings: NewEventSettings? = null,
    /** The calendar a new event went to last on this phone. */
    @SerialName("last_calendar") val lastCalendar: LastCalendar? = null,
    /**
     * The server's last count of invitations that wait: the List's line and the tab's badge are drawn from it at a
     * cold start, so neither appears seconds later over rows already read; null until the server answered once.
     */
    val invitations: Int? = null,
)

/** Everything the phone kept of the calendar. */
data class SavedCalendar(
    val months: Map<YearMonth, SavedMonth>,
    val directory: SavedDirectory?,
    val queue: List<QueuedCreate>,
    val heldDeletes: List<HeldDelete> = emptyList(),
)

/**
 * The calendar kept on the phone: every month read, the calendars, the events created on the phone that the
 * server has not taken yet, and the deletes waiting to be sent. It lives where the system does not clear it on
 * its own, because the queue and the held deletes are things that exist nowhere else.
 */
interface CalendarCopy {
    suspend fun read(): SavedCalendar

    suspend fun saveMonth(
        month: YearMonth,
        saved: SavedMonth,
    )

    suspend fun saveDirectory(directory: SavedDirectory)

    suspend fun saveQueue(queue: List<QueuedCreate>)

    suspend fun saveHeldDeletes(deletes: List<HeldDelete>)
}

/** Keeps nothing: a fixture run, and the tests that do not look at the copy. */
object NoCalendarCopy : CalendarCopy {
    override suspend fun read() = SavedCalendar(emptyMap(), null, emptyList())

    override suspend fun saveMonth(
        month: YearMonth,
        saved: SavedMonth,
    ) = Unit

    override suspend fun saveDirectory(directory: SavedDirectory) = Unit

    override suspend fun saveQueue(queue: List<QueuedCreate>) = Unit

    override suspend fun saveHeldDeletes(deletes: List<HeldDelete>) = Unit
}

/**
 * The copy as files under [root], one per month, one each for the calendars, the queue and the held deletes. Each is
 * written whole to a temporary file and moved into place, so a process ending mid-write leaves the
 * previous version. A file that cannot be read counts as absent.
 */
class FileCalendarCopy(
    private val root: File,
) : CalendarCopy {
    private val lock = Mutex()
    private val monthsDir get() = File(root, "months")

    override suspend fun read(): SavedCalendar =
        lock.withLock {
            withContext(Dispatchers.IO) {
                val months =
                    monthsDir
                        .listFiles { file -> file.name.endsWith(".json") }
                        .orEmpty()
                        .mapNotNull { file ->
                            val month = runCatching { YearMonth.parse(file.name.removeSuffix(".json")) }.getOrNull()
                            val saved = load(file, SavedMonth.serializer())
                            if (month != null && saved != null) month to saved else null
                        }.toMap()
                SavedCalendar(
                    months,
                    load(File(root, DIRECTORY), SavedDirectory.serializer()),
                    load(File(root, QUEUE), ListSerializer(QueuedCreate.serializer())).orEmpty(),
                    load(File(root, HELD_DELETES), ListSerializer(HeldDelete.serializer())).orEmpty(),
                )
            }
        }

    override suspend fun saveMonth(
        month: YearMonth,
        saved: SavedMonth,
    ) = write(File(monthsDir, "$month.json"), SavedMonth.serializer(), saved)

    override suspend fun saveDirectory(directory: SavedDirectory) =
        write(File(root, DIRECTORY), SavedDirectory.serializer(), directory)

    override suspend fun saveQueue(queue: List<QueuedCreate>) =
        write(File(root, QUEUE), ListSerializer(QueuedCreate.serializer()), queue)

    override suspend fun saveHeldDeletes(deletes: List<HeldDelete>) =
        write(File(root, HELD_DELETES), ListSerializer(HeldDelete.serializer()), deletes)

    private fun <T> load(
        file: File,
        serializer: KSerializer<T>,
    ): T? = runCatching { ContractJson.decodeFromString(serializer, file.readText()) }.getOrNull()

    private suspend fun <T> write(
        file: File,
        serializer: KSerializer<T>,
        value: T,
    ) {
        lock.withLock {
            withContext(Dispatchers.IO) {
                file.parentFile.mkdirs()
                val temp = File(file.parentFile, "${file.name}.tmp")
                temp.writeText(ContractJson.encodeToString(serializer, value))
                Files.move(
                    temp.toPath(),
                    file.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE,
                )
            }
        }
    }

    private companion object {
        const val DIRECTORY = "calendars.json"
        const val QUEUE = "queue.json"
        const val HELD_DELETES = "held-deletes.json"
    }
}
