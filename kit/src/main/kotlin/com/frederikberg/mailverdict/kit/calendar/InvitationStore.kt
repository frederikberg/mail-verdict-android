package com.frederikberg.mailverdict.kit.calendar

import com.frederikberg.mailverdict.contract.AttachmentSummary
import com.frederikberg.mailverdict.contract.CalendarResponse
import com.frederikberg.mailverdict.contract.EventInstanceOut
import com.frederikberg.mailverdict.contract.IdentityResponse
import com.frederikberg.mailverdict.contract.ImportInvitationRequest
import com.frederikberg.mailverdict.contract.InvitationResponse
import com.frederikberg.mailverdict.contract.RespondRequest
import com.frederikberg.mailverdict.kit.api.getEvent
import com.frederikberg.mailverdict.kit.api.getInvitation
import com.frederikberg.mailverdict.kit.api.importInvitation
import com.frederikberg.mailverdict.kit.api.listCalendars
import com.frederikberg.mailverdict.kit.api.listIdentities
import com.frederikberg.mailverdict.kit.api.respondToEvent
import com.frederikberg.mailverdict.kit.net.ApiClient
import com.frederikberg.mailverdict.kit.net.ApiError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Every call the invitation card makes. */
interface InvitationBackend {
    suspend fun invitation(messageId: String): InvitationResponse

    suspend fun calendars(): List<CalendarResponse>

    suspend fun identities(): List<IdentityResponse>

    suspend fun event(objectId: String): EventInstanceOut

    suspend fun import(
        messageId: String,
        request: ImportInvitationRequest,
    ): InvitationResponse

    suspend fun respond(
        objectId: String,
        request: RespondRequest,
    ): EventInstanceOut
}

class ApiInvitationBackend(
    private val api: ApiClient,
) : InvitationBackend {
    override suspend fun invitation(messageId: String) = api.getInvitation(messageId)

    override suspend fun calendars() = api.listCalendars()

    override suspend fun identities() = api.listIdentities()

    override suspend fun event(objectId: String) = api.getEvent(objectId)

    override suspend fun import(
        messageId: String,
        request: ImportInvitationRequest,
    ) = api.importInvitation(messageId, request)

    override suspend fun respond(
        objectId: String,
        request: RespondRequest,
    ) = api.respondToEvent(objectId, request)
}

/**
 * One message's invitation card: loading it, adding the event to a calendar and answering it, as the
 * web's card does. After any request settles the card reads its state again, so what it shows is
 * always the server's. Every write returns the server's error text, or null on success, for the
 * caller to show.
 */
class InvitationStore(
    val messageId: String,
    private val backend: InvitationBackend,
) {
    private val _model = MutableStateFlow<InvitationCardModel?>(null)

    /** Null until the invitation first loads, and while it never does: the card is then absent, as on the web. */
    val model: StateFlow<InvitationCardModel?> = _model.asStateFlow()

    /** Loads or refreshes the card. A failure leaves whatever was shown. */
    suspend fun load() {
        val invitation =
            try {
                backend.invitation(messageId)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                return
            }
        val calendars = quietly { backend.calendars() }.orEmpty()
        val identities = quietly { backend.identities() }.orEmpty()
        val inCalendar = InvitationCardModel(invitation).isInCalendar
        val event = invitation.objectId?.takeIf { inCalendar }?.let { quietly { backend.event(it) } }
        _model.update { current ->
            (current ?: InvitationCardModel(invitation)).let {
                it.copy(
                    invitation = invitation,
                    calendars = calendars,
                    identities = identities,
                    event = event,
                    optimisticPartstat = if (it.busy == null) null else it.optimisticPartstat,
                )
            }
        }
    }

    /** Adds the event to [calendarId]; with "Always use" on, the organizer's later invitations go there too. */
    suspend fun add(calendarId: String): String? {
        val model = _model.value ?: return null
        val link = model.alwaysUseCalendar && !model.isForwarded
        return import(ImportInvitationRequest(calendarId, link), CardBusy.Adding)
    }

    /** Puts the event into [calendarId] and answers it there. The event stays in the calendar when only the answer fails. */
    suspend fun addAndRespond(
        calendarId: String,
        reply: Reply,
        sendReply: Boolean,
    ): String? {
        val model = _model.value ?: return null
        val link = model.alwaysUseCalendar && !model.isForwarded
        import(ImportInvitationRequest(calendarId, link), CardBusy.Responding(reply))?.let { return it }
        val added = _model.value ?: return null
        if (added.event == null) return "The event is in your calendar, but the answer was not sent. Answer it again."
        if (added.replyIdentity == null) return InvitationCardModel.NO_IDENTITY
        return respond(reply, sendReply)?.let { "The event is in your calendar, but the answer was not sent: $it" }
    }

    /** Confirm Cancellation or Accept Change on a card awaiting review. */
    suspend fun confirmChange(): String? = import(ImportInvitationRequest(), CardBusy.Confirming)

    suspend fun retry(): String? {
        val calendarId = _model.value?.invitation?.calendarId ?: return null
        return import(ImportInvitationRequest(calendarId), CardBusy.Retrying)
    }

    /** Answers the invitation; [sendReply] false records the answer without mailing the organizer. */
    suspend fun respond(
        reply: Reply,
        sendReply: Boolean = true,
    ): String? = send(reply, sendReply, CardBusy.Responding(reply))

    /** Mails the answer shown once more after its reply could not be delivered. */
    suspend fun sendAgain(): String? {
        val current = Reply.entries.firstOrNull { it.partstat == _model.value?.displayedPartstat } ?: Reply.Accepted
        return send(current, sendReply = true, busy = CardBusy.SendingAgain)
    }

    fun toggleAlwaysUse() {
        _model.update { it?.copy(alwaysUseCalendar = !it.alwaysUseCalendar) }
    }

    fun setComment(comment: String) {
        _model.update { it?.copy(comment = comment) }
    }

    private suspend fun import(
        request: ImportInvitationRequest,
        busy: CardBusy,
    ): String? {
        if (!begin(busy)) return null
        val failure =
            attempt {
                val result = backend.import(messageId, request)
                _model.update { it?.copy(invitation = result) }
            }
        finish()
        load()
        return failure
    }

    private suspend fun send(
        reply: Reply,
        sendReply: Boolean,
        busy: CardBusy,
    ): String? {
        val current = _model.value ?: return null
        val event = current.event ?: return null
        val identity = current.replyIdentity ?: return null
        if (current.isReadOnly) return InvitationCard.READ_ONLY_NOTE
        if (!begin(busy)) return null
        _model.update { it?.copy(optimisticPartstat = reply.partstat) }
        val note = current.comment.trim()
        val request =
            RespondRequest(
                identityId = identity.id,
                partstat = reply.partstat,
                comment = note.ifEmpty { null },
                recurrenceId = event.recurrenceId,
                sendReply = sendReply,
            )
        val failure =
            attempt {
                val answered = backend.respond(event.objectId, request)
                _model.update { it?.copy(event = answered, comment = "") }
            }
        _model.update { it?.copy(optimisticPartstat = null) }
        finish()
        load()
        return failure
    }

    /** Claims the card for one request; false while another is in flight. */
    private fun begin(busy: CardBusy): Boolean {
        var claimed = false
        _model.update {
            if (it == null || it.busy != null) {
                it
            } else {
                claimed = true
                it.copy(busy = busy)
            }
        }
        return claimed
    }

    private fun finish() {
        _model.update { it?.copy(busy = null) }
    }

    private suspend fun attempt(block: suspend () -> Unit): String? =
        try {
            block()
            null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            (e as? ApiError)?.userMessage ?: e.message.orEmpty().ifBlank { "Something went wrong." }
        }

    private suspend fun <T> quietly(block: suspend () -> T): T? =
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }

    companion object {
        private val calendarTypes = setOf("text/calendar", "application/ics")

        /** A message carries an invitation the card can show when one of its attachments is a calendar part. */
        fun carriesInvitation(attachments: List<AttachmentSummary>): Boolean =
            attachments.any {
                it.contentType
                    ?.substringBefore(";")
                    ?.trim()
                    ?.lowercase() in calendarTypes
            }
    }
}
