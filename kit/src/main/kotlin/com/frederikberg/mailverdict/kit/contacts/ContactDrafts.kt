package com.frederikberg.mailverdict.kit.contacts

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
import java.security.MessageDigest

/**
 * What the person had typed into a contact form. A new contact's draft is the whole form. An edit's draft
 * holds only the fields the person changed ([changed], their values in [form]) and a [fingerprint] of the
 * contact as it was when the draft began, so it is laid over the contact as it is now and never writes back
 * what another device changed since.
 */
@Serializable
data class ContactDraft(
    val form: ContactForm,
    val savedAtMs: Long,
    val changed: Set<ContactField>? = null,
    val fingerprint: String? = null,
)

/** A draft brought back into a form: the form to show, when it was typed, and whether the contact changed since. */
data class RestoredDraft(
    val form: ContactForm,
    val savedAtMs: Long,
    val contactChangedSince: Boolean,
)

/**
 * Which form a draft belongs to: the empty new-contact form, a new contact for one mail address, a copy of
 * one contact, or the edit of one. Each new contact that starts from someone keeps a draft of its own, so
 * adding one person never opens, or overwrites, what was typed for another.
 */
sealed interface DraftKey {
    val name: String

    data object New : DraftKey {
        override val name = "new"
    }

    /** A new contact filled in from [email]; one draft per address, whatever case it is written in. */
    data class NewFor(
        val email: String,
    ) : DraftKey {
        override val name get() = "new-for-" + digest(email.trim().lowercase())
    }

    data class Copy(
        val contactId: String,
    ) : DraftKey {
        override val name get() = "copy-$contactId"
    }

    data class Edit(
        val contactId: String,
    ) : DraftKey {
        override val name get() = "edit-$contactId"
    }
}

/** A file name for a mail address: its hash, since an address may hold characters a file name cannot. */
private fun digest(text: String): String =
    MessageDigest
        .getInstance("SHA-256")
        .digest(text.toByteArray())
        .take(DIGEST_BYTES)
        .joinToString("") { "%02x".format(it) }

private const val DIGEST_BYTES = 12

/** Where drafts are kept on the phone, one per form. */
interface ContactDraftStore {
    suspend fun read(key: DraftKey): ContactDraft?

    suspend fun write(
        key: DraftKey,
        draft: ContactDraft,
    )

    suspend fun delete(key: DraftKey)

    /** The address book a new contact was last saved to. */
    suspend fun lastAddressbook(): String?

    suspend fun setLastAddressbook(id: String)
}

/** The one rule for a contact form's draft: whole for a new contact, the changed fields and a fingerprint for an edit. */
object ContactDrafts {
    /** The draft of a new contact's form. */
    fun ofNew(
        form: ContactForm,
        nowMs: Long,
    ): ContactDraft = ContactDraft(form, nowMs)

    /**
     * The draft of the edit of [contact], whose form opened as [opened]: the fields [form] changed from it,
     * and the fingerprint the edit began from ([began], or the contact's own when this is the first draft).
     * Null when nothing differs, so there is nothing to keep.
     */
    fun ofEdit(
        contact: ContactResponse,
        opened: ContactForm,
        form: ContactForm,
        began: String?,
        nowMs: Long,
    ): ContactDraft? {
        val changed = form.changedFrom(opened)
        if (changed.isEmpty()) return null
        return ContactDraft(
            ContactForm().with(form, changed),
            nowMs,
            changed,
            began ?: ContactForm.fingerprint(contact),
        )
    }

    /** A new contact's draft as the form shows it. */
    fun restoreNew(draft: ContactDraft): RestoredDraft = RestoredDraft(draft.form, draft.savedAtMs, false)

    /**
     * An edit's draft laid over [contact] as it is now: the changed fields carry the person's values, every
     * other field the contact's current one.
     */
    fun restoreEdit(
        contact: ContactResponse,
        draft: ContactDraft,
    ): RestoredDraft {
        val fields = draft.changed ?: ContactField.entries.toSet()
        return RestoredDraft(
            ContactForm.of(contact).with(draft.form, fields),
            draft.savedAtMs,
            draft.fingerprint != ContactForm.fingerprint(contact),
        )
    }

    /** The draft of an edit whose contact no longer exists, offered once as a new contact's draft. */
    fun orphaned(draft: ContactDraft): ContactDraft = ContactDraft(draft.form.copy(photo = null), draft.savedAtMs)
}

/** Keeps nothing: fixture runs. */
object NoContactDrafts : ContactDraftStore {
    override suspend fun read(key: DraftKey): ContactDraft? = null

    override suspend fun write(
        key: DraftKey,
        draft: ContactDraft,
    ) = Unit

    override suspend fun delete(key: DraftKey) = Unit

    override suspend fun lastAddressbook(): String? = null

    override suspend fun setLastAddressbook(id: String) = Unit
}

/** One JSON file per draft in [directory], written through a temporary file and an atomic move. */
class FileContactDrafts(
    private val directory: File,
) : ContactDraftStore {
    private val lock = Mutex()

    private fun file(name: String) = File(directory, "$name.json")

    override suspend fun read(key: DraftKey): ContactDraft? =
        io {
            val file = file(key.name)
            if (!file.isFile) return@io null
            runCatching { ContractJson.decodeFromString(ContactDraft.serializer(), file.readText()) }
                .onFailure { file.delete() }
                .getOrNull()
        }

    override suspend fun write(
        key: DraftKey,
        draft: ContactDraft,
    ) = io { put(key.name, ContractJson.encodeToString(ContactDraft.serializer(), draft)) }

    override suspend fun delete(key: DraftKey) = io { file(key.name).delete().let { } }

    override suspend fun lastAddressbook(): String? =
        io {
            file(LAST_ADDRESSBOOK)
                .takeIf { it.isFile }
                ?.readText()
                ?.trim()
                ?.ifEmpty { null }
        }

    override suspend fun setLastAddressbook(id: String) = io { put(LAST_ADDRESSBOOK, id) }

    private fun put(
        name: String,
        text: String,
    ) {
        directory.mkdirs()
        val temp = File(directory, "$name.json.tmp")
        temp.writeText(text)
        Files.move(
            temp.toPath(),
            file(name).toPath(),
            StandardCopyOption.REPLACE_EXISTING,
            StandardCopyOption.ATOMIC_MOVE,
        )
    }

    private suspend fun <T> io(block: () -> T): T = withContext(Dispatchers.IO) { lock.withLock { block() } }

    private companion object {
        const val LAST_ADDRESSBOOK = "last-addressbook"
    }
}
