package com.frederikberg.mailverdict.kit.calendar

import com.frederikberg.mailverdict.contract.ContractJson
import com.frederikberg.mailverdict.contract.EventReminder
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
import java.time.LocalDate
import java.util.UUID

/**
 * What the person typed into the event form and has not saved: one per form and event. A new event's draft is
 * the whole form, with the uid its create is sent under, so a create that reached the server before its
 * answer was lost is not made twice. An edit's holds only the fields the person changed and the fingerprint
 * of the event as it was when the draft began, so reopening lays those fields over the event as it is now.
 */
@Serializable
data class EventDraft(
    /** A new event's whole form; null for an edit. */
    val form: EventForm? = null,
    val uid: String? = null,
    /** The edited event; null for a new one. */
    @SerialName("object_id") val objectId: String? = null,
    @SerialName("recurrence_id") val recurrenceId: String? = null,
    val changes: EventForm.Changes? = null,
    val fingerprint: String? = null,
    @SerialName("saved_at_ms") val savedAtMs: Long,
) {
    val key: EventDraftKey get() = objectId?.let { EventDraftKey.Edit(EventKey(it, recurrenceId)) } ?: EventDraftKey.New

    companion object {
        fun new(
            form: EventForm,
            uid: String,
            savedAtMs: Long,
        ) = EventDraft(form = form, uid = uid, savedAtMs = savedAtMs)

        fun edit(
            key: EventKey,
            changes: EventForm.Changes,
            fingerprint: String,
            savedAtMs: Long,
        ) = EventDraft(
            objectId = key.objectId,
            recurrenceId = key.recurrenceId,
            changes = changes,
            fingerprint = fingerprint,
            savedAtMs = savedAtMs,
        )
    }
}

/** Which form a draft belongs to: the new-event form, or the edit of one event. */
sealed interface EventDraftKey {
    data object New : EventDraftKey

    data class Edit(
        val key: EventKey,
    ) : EventDraftKey

    val fileName: String
        get() =
            when (this) {
                New -> "new.json"
                is Edit -> {
                    // Object ids are UUIDs and recurrence ids iCalendar times: kept to letters, digits and dashes.
                    val occurrence = key.recurrenceId?.let { "-" + it.filter(Char::isLetterOrDigit) }.orEmpty()
                    "edit-${key.objectId.filter { it.isLetterOrDigit() || it == '-' }}$occurrence.json"
                }
            }
}

/** What the person picked in the quick sheet's chips rather than typed: each wins over the line for its kind until a newer reading of that kind is typed. */
@Serializable
data class QuickEventChoices(
    @Serializable(with = LocalDateText::class) val day: LocalDate? = null,
    /** A time picked; null leaves the line's. */
    val minute: Int? = null,
    /** "All day" picked: no time, whatever the line says. */
    @SerialName("all_day") val allDay: Boolean = false,
    @SerialName("length_minutes") val lengthMinutes: Int? = null,
    @SerialName("calendar_id") val calendarId: String? = null,
    /** Null keeps the calendar's default. */
    val reminders: List<EventReminder>? = null,
    /** A repeat rule picked ([rrule] null inside: "Never"). */
    @SerialName("repeat_picked") val repeatPicked: Boolean = false,
    val rrule: String? = null,
    val guests: List<EventForm.Guest> = emptyList(),
)

/** The quick sheet's line as the person left it, with everything the line alone does not say. */
@Serializable
data class QuickEventDraft(
    val line: String,
    /** Texts the person took back with the preview's x. */
    @SerialName("taken_back") val takenBack: List<String> = emptyList(),
    val choices: QuickEventChoices = QuickEventChoices(),
    /** The day selected when the sheet opened. */
    @Serializable(with = LocalDateText::class) @SerialName("context_day") val contextDay: LocalDate? = null,
    /** When the line began: words like "tomorrow" are read on that day. */
    @SerialName("read_at_ms") val readAtMs: Long,
    @SerialName("saved_at_ms") val savedAtMs: Long,
)

/** The quick sheet's drafts: the one in the line, and earlier ones a sheet opened with another context set aside, newest first. */
@Serializable
data class QuickEventDrafts(
    val current: QuickEventDraft? = null,
    val earlier: List<QuickEventDraft> = emptyList(),
)

/** Where event drafts are kept: written before anything else can lose them, read when a form or the quick sheet opens. */
interface EventDraftStorage {
    suspend fun load(key: EventDraftKey): EventDraft?

    suspend fun save(draft: EventDraft)

    suspend fun remove(key: EventDraftKey)

    suspend fun loadQuick(): QuickEventDrafts

    suspend fun saveQuick(drafts: QuickEventDrafts)

    /** Drafts of new events set aside when the form opened with something else to show, newest first: offered again, never overwritten. */
    suspend fun loadSetAside(): List<EventDraft>

    suspend fun saveSetAside(drafts: List<EventDraft>)
}

/**
 * The line the quick sheet handed to the full form with More is done with (the form was saved or discarded) where
 * no sheet holds it any more, as after the app's process ended: the next sheet opens empty. Earlier drafts stay.
 */
suspend fun EventDraftStorage.dropQuickLine() {
    val stored = loadQuick()
    if (stored.current != null) saveQuick(stored.copy(current = null))
}

/**
 * The event an edit's draft belongs to no longer exists: the draft is offered once as a new event (the event as
 * it was, with the person's changes over it, without guests nobody chose to invite), unless a new-event draft
 * already waits, which is never overwritten.
 */
suspend fun EventDraftStorage.eventRemoved(
    key: EventKey,
    lastKnown: EventForm?,
    nowMs: Long,
) {
    val draft = load(EventDraftKey.Edit(key)) ?: return
    val changes = draft.changes ?: return
    if (load(EventDraftKey.New) == null && lastKnown != null) {
        save(
            EventDraft.new(lastKnown.applying(changes).copy(guests = emptyList()), UUID.randomUUID().toString(), nowMs),
        )
    }
    remove(EventDraftKey.Edit(key))
}

/**
 * One server's event drafts as files under [directory] (`<the server's calendar directory>/drafts`), each
 * written whole to a temporary file and moved into place. They are the person's own unsaved text, not a cache:
 * a file this build cannot read is set aside (renamed `.unreadable`), never deleted or overwritten. Signing out
 * removes the calendar's directory, these with it.
 */
class FileEventDrafts(
    private val directory: File,
) : EventDraftStorage {
    private val lock = Mutex()

    override suspend fun load(key: EventDraftKey): EventDraft? = read(key.fileName, EventDraft.serializer())

    override suspend fun save(draft: EventDraft) = write(draft.key.fileName, EventDraft.serializer(), draft)

    override suspend fun remove(key: EventDraftKey) = delete(key.fileName)

    override suspend fun loadQuick(): QuickEventDrafts =
        read(QUICK, QuickEventDrafts.serializer()) ?: QuickEventDrafts()

    override suspend fun saveQuick(drafts: QuickEventDrafts) {
        if (drafts.current == null &&
            drafts.earlier.isEmpty()
        ) {
            delete(QUICK)
        } else {
            write(QUICK, QuickEventDrafts.serializer(), drafts)
        }
    }

    override suspend fun loadSetAside(): List<EventDraft> =
        read(
            SET_ASIDE,
            ListSerializer(EventDraft.serializer()),
        ).orEmpty()

    override suspend fun saveSetAside(drafts: List<EventDraft>) {
        if (drafts.isEmpty()) delete(SET_ASIDE) else write(SET_ASIDE, ListSerializer(EventDraft.serializer()), drafts)
    }

    private suspend fun <T> read(
        name: String,
        serializer: KSerializer<T>,
    ): T? =
        lock.withLock {
            withContext(Dispatchers.IO) {
                val file = File(directory, name)
                if (!file.exists()) return@withContext null
                runCatching { ContractJson.decodeFromString(serializer, file.readText()) }.getOrElse {
                    val aside = File(directory, "$name.unreadable")
                    aside.delete()
                    file.renameTo(aside)
                    null
                }
            }
        }

    private suspend fun <T> write(
        name: String,
        serializer: KSerializer<T>,
        value: T,
    ) = lock.withLock {
        withContext(Dispatchers.IO) {
            // Nothing else holds this text: a failed write leaves it on screen, and the next write tries again.
            runCatching {
                directory.mkdirs()
                val file = File(directory, name)
                val temp = File(directory, "$name.tmp")
                temp.writeText(ContractJson.encodeToString(serializer, value))
                Files.move(
                    temp.toPath(),
                    file.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE,
                )
            }
            Unit
        }
    }

    private suspend fun delete(name: String) =
        lock.withLock {
            withContext(Dispatchers.IO) {
                File(directory, name).delete()
                Unit
            }
        }

    private companion object {
        const val QUICK = "quick.json"
        const val SET_ASIDE = "new-set-aside.json"
    }
}

/** Drafts kept in memory only: tests and fixture runs. */
class MemoryEventDrafts(
    drafts: List<EventDraft> = emptyList(),
    private var quick: QuickEventDrafts = QuickEventDrafts(),
) : EventDraftStorage {
    private val drafts = drafts.associateBy { it.key }.toMutableMap()
    private var setAside: List<EventDraft> = emptyList()

    override suspend fun load(key: EventDraftKey): EventDraft? = synchronized(this) { drafts[key] }

    override suspend fun save(draft: EventDraft) = synchronized(this) { drafts[draft.key] = draft }

    override suspend fun remove(key: EventDraftKey) {
        synchronized(this) { drafts.remove(key) }
    }

    override suspend fun loadQuick(): QuickEventDrafts = synchronized(this) { quick }

    override suspend fun saveQuick(drafts: QuickEventDrafts) = synchronized(this) { quick = drafts }

    override suspend fun loadSetAside(): List<EventDraft> = synchronized(this) { setAside }

    override suspend fun saveSetAside(drafts: List<EventDraft>) = synchronized(this) { setAside = drafts }
}
