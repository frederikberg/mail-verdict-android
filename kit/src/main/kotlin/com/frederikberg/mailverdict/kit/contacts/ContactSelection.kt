package com.frederikberg.mailverdict.kit.contacts

import com.frederikberg.mailverdict.contract.ContactResponse
import com.frederikberg.mailverdict.contract.ContactUpdateRequest
import com.frederikberg.mailverdict.kit.net.ApiError
import kotlinx.coroutines.CancellationException

/** A question before an action: its title and the sentence under it. */
data class Question(
    val title: String,
    val text: String,
)

/** What became of an action on several contacts: how many it reached, and each one it did not with the server's reason. */
data class BulkOutcome(
    val done: Int,
    val failed: List<Pair<ContactResponse, String>>,
) {
    val total: Int get() = done + failed.size
}

/** Several contacts at once: Mail, Add to group and Delete, with the words of the delete question and of a partial failure. */
object ContactSelection {
    /** How many names the delete question lists before it counts the rest. */
    private const val NAMED = 5

    /** The first mail address of each selected contact, in the list's order; a contact without one is left out. */
    fun recipients(contacts: List<ContactResponse>): List<String> =
        contacts
            .mapNotNull { c ->
                c.emails
                    .firstOrNull { it.email.isNotBlank() }
                    ?.email
                    ?.trim()
            }.distinct()

    /** "Delete 3 contacts?" with whom it removes and that it removes them on every device. */
    fun deleteQuestion(contacts: List<ContactResponse>): Question {
        val names = contacts.map { ContactNames.shown(it) }
        val listed =
            if (names.size > NAMED) {
                names.take(NAMED).joinToString(", ") + " and ${names.size - NAMED} more"
            } else {
                names.joinToString(", ")
            }
        return if (contacts.size == 1) {
            Question("Delete ${names.single()}?", "This removes them from your address book on every device.")
        } else {
            Question(
                "Delete ${contacts.size} contacts?",
                "$listed. This removes them from your address book on every device.",
            )
        }
    }

    /** "Deleted 3 contacts", or "Deleted 2 of 3; Felix Brandt could not be deleted: <reason>". */
    fun deleteOutcome(outcome: BulkOutcome): String = outcome("Deleted", "deleted", outcome)

    /** "Added 3 contacts to Climbing", or "Added 2 of 3 to Climbing; ... could not be changed: <reason>". */
    fun groupOutcome(
        group: String,
        outcome: BulkOutcome,
    ): String = outcome("Added", "changed", outcome, " to $group")

    private fun outcome(
        verb: String,
        participle: String,
        outcome: BulkOutcome,
        target: String = "",
    ): String {
        if (outcome.failed.isEmpty()) {
            val what = if (outcome.done == 1) "1 contact" else "${outcome.done} contacts"
            return "$verb $what$target"
        }
        val failures =
            outcome.failed.joinToString("; ") { (contact, reason) ->
                "${ContactNames.shown(contact)} could not be $participle: $reason"
            }
        return "$verb ${outcome.done} of ${outcome.total}$target; $failures"
    }

    /** Deletes each contact in turn; one that fails does not stop the others. */
    suspend fun delete(
        store: ContactStore,
        contacts: List<ContactResponse>,
    ): BulkOutcome = each(contacts) { store.delete(it.id) }

    /**
     * Adds [group] to each contact that does not carry it yet. A read-only contact is not asked for: it fails
     * with the reason the person can act on.
     */
    suspend fun addToGroup(
        store: ContactStore,
        contacts: List<ContactResponse>,
        group: String,
        readOnlyReason: String,
    ): BulkOutcome {
        val name = group.trim()
        val (locked, open) = contacts.partition { it.readOnly }
        val result =
            each(open.filterNot { name in it.categories }) {
                store.update(it.id, ContactUpdateRequest(categories = it.categories + name))
            }
        return BulkOutcome(
            result.done + open.count { name in it.categories },
            locked.map { it to readOnlyReason } + result.failed,
        )
    }

    private suspend fun each(
        contacts: List<ContactResponse>,
        act: suspend (ContactResponse) -> Unit,
    ): BulkOutcome {
        var done = 0
        val failed = mutableListOf<Pair<ContactResponse, String>>()
        for (contact in contacts) {
            try {
                act(contact)
                done++
            } catch (e: CancellationException) {
                throw e
            } catch (e: ApiError) {
                failed += contact to e.userMessage
            }
        }
        return BulkOutcome(done, failed)
    }
}
