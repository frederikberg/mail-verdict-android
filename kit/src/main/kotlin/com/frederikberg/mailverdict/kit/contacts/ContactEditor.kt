package com.frederikberg.mailverdict.kit.contacts

import com.frederikberg.mailverdict.contract.ContactResponse
import com.frederikberg.mailverdict.contract.ContactUpdateRequest
import com.frederikberg.mailverdict.kit.net.ApiError
import com.frederikberg.mailverdict.kit.orders.isUnreachable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** What the contact form was opened for. */
sealed interface ContactFormTarget {
    /** A new contact, filled with what is known: an address and a name from a mail, or a contact to copy. */
    data class New(
        val email: String? = null,
        val name: String? = null,
        val copyOf: String? = null,
    ) : ContactFormTarget

    data class Edit(
        val contactId: String,
    ) : ContactFormTarget
}

/** A form as it opens: what it shows, what counts as unchanged, and the draft it was restored from. */
data class OpenedForm(
    val form: ContactForm,
    /** The form without the draft: a form equal to it has nothing to save or to lose. */
    val base: ContactForm,
    val restored: RestoredDraft?,
    /** The contact an edit is of; null for a new contact. */
    val contact: ContactResponse?,
    /** The contact to edit no longer exists. */
    val gone: Boolean = false,
)

sealed interface SaveOutcome {
    data class Saved(
        val contact: ContactResponse,
    ) : SaveOutcome

    /** The server could not be reached; nothing was written and the form and its draft are kept. */
    data object Offline : SaveOutcome

    /** The server refused, in its own words; the form and its draft are kept. */
    data class Refused(
        val reason: String,
    ) : SaveOutcome
}

/**
 * One contact form from opening to saving: it opens the form (with its draft, by the rule of [ContactDrafts]),
 * keeps a draft of every change the person makes, saves through [store] and removes the draft only once the
 * server accepted the save or the person discarded it.
 */
class ContactEditor(
    private val target: ContactFormTarget,
    private val store: ContactStore,
    private val drafts: ContactDraftStore,
    private val scope: CoroutineScope,
    private val nowMs: () -> Long = System::currentTimeMillis,
) {
    private val key: DraftKey =
        when (target) {
            is ContactFormTarget.Edit -> DraftKey.Edit(target.contactId)
            is ContactFormTarget.New ->
                when {
                    target.copyOf != null -> DraftKey.Copy(target.copyOf)
                    !target.email.isNullOrBlank() -> DraftKey.NewFor(target.email)
                    else -> DraftKey.New
                }
        }

    private val writing = Mutex()
    private var closed = false

    /** The person discarded the restored draft: it stays on the phone until they type again or close the form. */
    @Volatile private var holding = false
    private var contact: ContactResponse? = null
    private var editBase: ContactForm? = null
    private var newBase: ContactForm? = null
    private var began: String? = null

    /** Opens the form once the phone's copy of the book is open. */
    suspend fun open(): OpenedForm {
        val book = store.state.first { it.opened }.book
        val writable = book.addressbooks.filterNot { it.readOnly }.map { it.id }
        val last = drafts.lastAddressbook()?.takeIf { it in writable }
        val defaultBook = last ?: writable.firstOrNull()
        val draft = drafts.read(key)
        return when (target) {
            is ContactFormTarget.New -> {
                val copied = target.copyOf?.let { book.contact(it) }
                // A copy goes to another address book than the one it is copied from.
                val into =
                    if (copied == null) {
                        defaultBook
                    } else {
                        listOfNotNull(last).plus(writable).firstOrNull { it != copied.addressbookId } ?: defaultBook
                    }
                val fresh =
                    (copied?.let { ContactForm.of(it) } ?: ContactForm.forNew(target.email, target.name))
                        .copy(addressbookId = into)
                newBase = fresh
                val restored = draft?.let { ContactDrafts.restoreNew(it) }
                OpenedForm(restored?.form ?: fresh, fresh, restored, null)
            }
            is ContactFormTarget.Edit -> {
                val now = book.contact(target.contactId)
                if (now == null) {
                    // The contact is gone: what was typed for it is offered once as a new contact.
                    draft?.let {
                        if (drafts.read(DraftKey.New) == null) drafts.write(DraftKey.New, ContactDrafts.orphaned(it))
                        drafts.delete(key)
                    }
                    return OpenedForm(ContactForm(), ContactForm(), null, null, gone = true)
                }
                contact = now
                val base = ContactForm.of(now)
                editBase = base
                began = draft?.fingerprint
                val restored = draft?.let { ContactDrafts.restoreEdit(now, it) }
                OpenedForm(restored?.form ?: base, base, restored, now)
            }
        }
    }

    /**
     * The person discarded the draft the form was restored from and sees the form as it was without it. The
     * draft is not removed yet, so [undoDiscard] can bring it back: it goes once the person types something
     * new (which becomes the draft) or closes the form.
     */
    fun discardRestored() {
        holding = true
    }

    /** The discarded draft is back in the form: it is kept as every other change is. */
    fun undoDiscard() {
        holding = false
    }

    /**
     * Keeps [form] as the draft; a form back as it opened (without a draft) keeps none, unless a discarded
     * draft is waiting for its Undo. The latest call wins, and nothing is written after [save] succeeded or
     * [discard].
     */
    fun keep(form: ContactForm) {
        val unchanged = form == (if (target is ContactFormTarget.New) newBase else editBase)
        if (holding && unchanged) return
        holding = false
        scope.launch {
            writing.withLock {
                if (closed) return@withLock
                val draft =
                    when (target) {
                        is ContactFormTarget.New -> ContactDrafts.ofNew(form, nowMs()).takeIf { form != newBase }
                        is ContactFormTarget.Edit -> {
                            val now = contact ?: return@withLock
                            ContactDrafts
                                .ofEdit(now, editBase ?: return@withLock, form, began, nowMs())
                                ?.also { began = it.fingerprint }
                        }
                    }
                if (draft == null) drafts.delete(key) else drafts.write(key, draft)
            }
        }
    }

    /**
     * Saves [form]; on success the draft is gone and the book holds the server's answer. An edit that changes
     * nothing asks nothing of the server, so it is saved offline too.
     */
    suspend fun save(form: ContactForm): SaveOutcome {
        val saved =
            try {
                when (target) {
                    is ContactFormTarget.New -> store.create(form.createRequest())
                    is ContactFormTarget.Edit -> {
                        val opened = requireNotNull(contact)
                        // Measured against the contact the form opened on, so a field changed elsewhere since and
                        // left alone here is not written back.
                        val request = form.updateRequest(opened)
                        if (request == ContactUpdateRequest()) opened else store.update(target.contactId, request)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: ApiError) {
                return if (e.isUnreachable()) SaveOutcome.Offline else SaveOutcome.Refused(refusal(e))
            }
        close()
        if (target is ContactFormTarget.New) form.addressbookId?.let { drafts.setLastAddressbook(it) }
        return SaveOutcome.Saved(saved)
    }

    /**
     * The refusal as part of a sentence: the server's own words, except a 404, whose words name nothing the person
     * knows ("Not Found"): it is what is no longer on the server.
     */
    private fun refusal(e: ApiError): String =
        if (e.statusCode == 404) {
            when (target) {
                is ContactFormTarget.Edit -> "the contact is no longer on the server"
                is ContactFormTarget.New -> "the address book is no longer on the server"
            }
        } else {
            e.userMessage
        }

    /** The person discarded the form: its draft goes. */
    suspend fun discard() = close()

    private suspend fun close() =
        writing.withLock {
            closed = true
            drafts.delete(key)
        }
}
