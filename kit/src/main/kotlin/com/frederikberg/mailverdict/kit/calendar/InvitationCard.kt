package com.frederikberg.mailverdict.kit.calendar

import com.frederikberg.mailverdict.contract.CalendarResponse
import com.frederikberg.mailverdict.contract.EventInstanceOut
import com.frederikberg.mailverdict.contract.EventOrganizerOut
import com.frederikberg.mailverdict.contract.IdentityResponse
import com.frederikberg.mailverdict.contract.InvitationMethod
import com.frederikberg.mailverdict.contract.InvitationResponse
import com.frederikberg.mailverdict.contract.InvitationStatus
import com.frederikberg.mailverdict.contract.OwnReplyOut
import com.frederikberg.mailverdict.contract.Partstat
import com.frederikberg.mailverdict.kit.format.MailFormat
import java.time.Instant
import java.time.ZoneId

/** The three answers an attendee can send; `needs-action` is only ever received. */
enum class Reply(
    val partstat: Partstat,
    val label: String,
) {
    Accepted(Partstat.Accepted, "Accept"),
    Tentative(Partstat.Tentative, "Tentative"),
    Declined(Partstat.Declined, "Decline"),
}

/** The card control whose request is in flight: it shows progress, and every other control waits until it settles. */
sealed interface CardBusy {
    data object Adding : CardBusy

    data class Responding(
        val reply: Reply,
    ) : CardBusy

    data object SendingAgain : CardBusy

    data object Confirming : CardBusy

    data object Retrying : CardBusy
}

/** Everything the invitation card shows, and the card's own transient state. */
data class InvitationCardModel(
    val invitation: InvitationResponse,
    val calendars: List<CalendarResponse> = emptyList(),
    val identities: List<IdentityResponse> = emptyList(),
    /** Read only once the invitation is in a calendar: its answer and last reply drive the answer row. */
    val event: EventInstanceOut? = null,
    /** The answer just tapped, shown before the server answers: the server records it at once, even while the reply mail is still going out. */
    val optimisticPartstat: Partstat? = null,
    /** A note for the organizer, sent as the comment of the next answer. */
    val comment: String = "",
    /** "Always use this calendar for …", sent as `link` with the next add. */
    val alwaysUseCalendar: Boolean = false,
    val busy: CardBusy? = null,
) {
    val calendar: CalendarResponse? get() = calendars.firstOrNull { it.id == invitation.calendarId }

    /** The calendars the web offers an invitation to. */
    val writableCalendars: List<CalendarResponse> get() = calendars.filter { !it.readOnly }

    /** The calendars an answer can be mailed from; every writable one where none has an address to answer with. */
    val answeringCalendars: List<CalendarResponse>
        get() = writableCalendars.filter { identityOf(it) != null }.ifEmpty { writableCalendars }

    /** A request that never named one of the account's own addresses: forwarded to it, so there is no attendee to answer as. */
    val isForwarded: Boolean get() = invitation.ownAddress == null && invitation.method == InvitationMethod.Request

    val isInCalendar: Boolean
        get() = invitation.status == InvitationStatus.Imported || invitation.status == InvitationStatus.Updated

    /** The identity an answer is sent from: the one attached to the event's own calendar. */
    val replyIdentity: IdentityResponse?
        get() {
            val event = event ?: return null
            val identityId = calendars.firstOrNull { it.id == event.calendarId }?.identityId ?: return null
            return identities.firstOrNull { it.id == identityId }
        }

    /** The calendar the event sits in; null until the event is read or when the calendar list lacks it. */
    val eventCalendar: CalendarResponse? get() = calendars.firstOrNull { it.id == event?.calendarId }

    /** The server refuses an answer in a read-only calendar, so the card does not offer one. */
    val isReadOnly: Boolean get() = event?.let { eventCalendar?.readOnly ?: it.readOnly } ?: false

    val displayedPartstat: Partstat? get() = optimisticPartstat ?: event?.partstat

    val showsAnswers: Boolean get() = isInCalendar && event?.partstat != null

    /** An invitation to this person that is in no calendar yet: answering puts it in one on the way. */
    val answersOnAdding: Boolean
        get() = invitation.status == InvitationStatus.Unlinked && !isForwarded && writableCalendars.isNotEmpty()

    private fun identityOf(calendar: CalendarResponse): IdentityResponse? =
        identities.firstOrNull { it.id == calendar.identityId }

    /** What answering [reply] from [calendar], which the event goes into first, would mail; null when nothing would be. */
    fun confirmationFrom(
        calendar: CalendarResponse,
        reply: Reply,
        comment: String = this.comment,
    ): ReplyConfirmation? {
        val organizer = invitation.organizer ?: return null
        val identity = identityOf(calendar) ?: return null
        return ReplyConfirmation(
            reply,
            invitation.summary,
            organizer,
            identity.address,
            answersSeries = false,
            comment,
            addsTo = calendar.displayName,
        )
    }

    /** The last mailed reply speaks for the answer shown only while it carries that answer. */
    val ownReply: OwnReplyOut?
        get() = event?.ownReply?.takeIf { it.partstat == event.partstat }

    /** An answer recorded after the last mailed reply, without a mail of its own. */
    val answeredSilently: Boolean
        get() {
            val event = event ?: return false
            if (event.ownReply == null || ownReply != null || event.partstat == null) return false
            return busy !is CardBusy.Responding
        }

    /** What answering [reply] would mail, or null when nothing would be: no organizer, or no identity to answer from. */
    fun confirmation(
        reply: Reply,
        comment: String = this.comment,
    ): ReplyConfirmation? {
        val event = event ?: return null
        val organizer = event.organizer ?: return null
        val identity = replyIdentity ?: return null
        return ReplyConfirmation(reply, event.summary, organizer, identity.address, event.isRecurring, comment)
    }

    companion object {
        const val NO_IDENTITY = "This calendar has no identity to reply from."
    }
}

/** What an answer mails, shown before it goes out: to whom, from which address, the subject and the exact text. */
data class ReplyConfirmation(
    val reply: Reply,
    val summary: String,
    val organizer: EventOrganizerOut,
    val fromAddress: String,
    val answersSeries: Boolean,
    val comment: String,
    /** The calendar the event is put into with the answer. */
    val addsTo: String? = null,
) {
    val title: String
        get() {
            val lead =
                when (reply) {
                    Reply.Accepted -> "Accept"
                    Reply.Tentative -> "Answer tentatively to"
                    Reply.Declined -> "Decline"
                }
            return "$lead “${summary.ifEmpty { "(no title)" }}”?"
        }

    val recipient: String get() = organizer.cn?.let { "$it <${organizer.email}>" } ?: organizer.email

    val subject: String get() = "${reply.partstat.raw.replaceFirstChar { it.uppercase() }}: $summary"

    /** The mail's text part, the note included. */
    val text: String
        get() {
            val line = "$fromAddress has ${reply.partstat.raw} the invitation."
            val note = comment.trim()
            return if (note.isEmpty()) line else "$line\n\n$note"
        }

    val attachmentNote: String
        get() = "With a calendar reply attached, which updates your answer in the organizer's calendar."

    val routing: String
        get() =
            "Your answer is mailed to $recipient from $fromAddress" +
                (if (answersSeries) ", and answers every occurrence of the series." else ".") +
                addsTo?.let { " The event goes into $it." }.orEmpty()
}

/** One control of the card that sends a request. */
data class CardButton(
    val label: String,
    val enabled: Boolean,
    /** Its own request is in flight. */
    val busy: Boolean,
    val prominent: Boolean = false,
)

/** What the card draws, top to bottom, derived once from the model so the view only lays it out. */
data class InvitationCard(
    val title: String,
    val time: String,
    val location: String?,
    val organizer: String?,
    val attendees: String?,
    val cancelled: Boolean,
    /** The calendar's colour as `#rrggbb`, or null for the neutral bar. */
    val barColor: String?,
    val sections: List<Section>,
) {
    enum class Tone { Normal, Danger }

    sealed interface Section {
        /** "Added to Personal", "Updated in Work (version 3)". */
        data class InCalendar(
            val lead: String,
            val calendar: String,
            val version: String,
        ) : Section

        data class Answers(
            val buttons: List<Pair<Reply, CardButton>>,
            val notes: List<String>,
            /** A reply mail is on its way. */
            val sending: String?,
            /** The reply could not be delivered: the reason and Send Again. */
            val dead: Pair<String, CardButton>?,
            val comment: String?,
            val noteLabel: String,
            val noteEnabled: Boolean,
        ) : Section

        data class Line(
            val text: String,
            val tone: Tone = Tone.Normal,
        ) : Section

        data class Details(
            val label: String,
        ) : Section

        data class AddToCalendar(
            val button: CardButton,
        ) : Section

        data class Retry(
            val button: CardButton,
        ) : Section

        /** A cancellation or change that claims to come from the organizer, held until the person accepts it. */
        data class Review(
            val warning: String,
            val claimedSender: String,
            val actualSender: String,
            val consequence: String,
            val confirm: CardButton,
            val destructive: Boolean,
            val detailsLabel: String?,
        ) : Section

        /** The answers a REPLY reports, by attendee. */
        data class Attendees(
            val rows: List<Pair<String, String>>,
        ) : Section
    }

    companion object {
        /** What the card says where the answer buttons are disabled because the event's calendar is read-only. */
        const val READ_ONLY_NOTE = "This calendar is read-only."

        fun from(
            model: InvitationCardModel,
            zone: ZoneId,
            clock24: Boolean,
            now: Instant = Instant.now(),
        ): InvitationCard {
            val invitation = model.invitation
            val cancelled = invitation.status == InvitationStatus.Cancelled
            val count = invitation.attendees.size
            return InvitationCard(
                title = invitation.summary.ifEmpty { "(no title)" },
                time =
                    eventTime(
                        invitation.dtstart,
                        invitation.dtend,
                        invitation.allDay,
                        CalendarClock(zone, clock24),
                        now,
                    ),
                location = invitation.location?.takeIf { it.isNotEmpty() },
                organizer =
                    invitation.organizer?.let {
                        "Invitation from ${it.cn?.takeIf(
                            String::isNotEmpty,
                        ) ?: it.email}"
                    },
                attendees =
                    if (count == 0) {
                        null
                    } else {
                        "$count attendee${if (count == 1) "" else "s"}" +
                            (invitation.ownAddress?.let { " — you, as $it" } ?: "")
                    },
                cancelled = cancelled,
                barColor = if (cancelled) null else model.calendar?.let(CalendarColor::resolve),
                sections = sections(model),
            )
        }

        /**
         * "Sat 26 Dec · 9:55 PM – 10:55 PM", "Today · all-day": the card's and the event sheet's one time format, the
         * calendar's own, so an event reads the same in the mail and on its page (day first, the phone's clock).
         */
        fun eventTime(
            start: String,
            end: String,
            allDay: Boolean,
            clock: CalendarClock,
            now: Instant = Instant.now(),
        ): String {
            val from = MailFormat.parseInstant(start) ?: Instant.EPOCH
            val to = MailFormat.parseInstant(end) ?: from
            return EventPage.time(from, to, allDay, now, clock)
        }

        private fun sections(model: InvitationCardModel): List<Section> {
            val invitation = model.invitation
            val sections = mutableListOf<Section>()
            val idle = model.busy == null
            val calendar = model.calendar
            if (model.isInCalendar && calendar != null) {
                val updated = invitation.status == InvitationStatus.Updated
                sections +=
                    Section.InCalendar(
                        if (updated) "Updated in" else "Added to",
                        calendar.displayName,
                        if (updated) " (version ${invitation.sequence})" else "",
                    )
            }
            if (model.showsAnswers) sections += answers(model)
            if (model.isInCalendar) details("Event Details", model)?.let(sections::add)

            when (invitation.status) {
                InvitationStatus.Unlinked ->
                    if (model.isForwarded) {
                        sections += Section.Line("You were not invited directly, so a reply cannot be sent.")
                        sections += addToCalendar(model)
                    } else {
                        if (model.answersOnAdding) {
                            sections += answers(model)
                        } else {
                            sections += Section.Line("Not in a calendar yet")
                        }
                        sections += addToCalendar(model)
                    }
                InvitationStatus.Cancelled ->
                    sections += Section.Line("This event was cancelled by the organizer.", Tone.Danger)
                InvitationStatus.PendingReview -> sections += review(model)
                InvitationStatus.Unauthorized -> {
                    sections +=
                        Section.Line(
                            "This reply claims to be from an attendee but was not sent by them, so it was not applied.",
                            Tone.Danger,
                        )
                    details("View the Event", model)?.let(sections::add)
                }
                InvitationStatus.IgnoredStale -> {
                    sections += Section.Line("Outdated — a newer version of this invitation has already been applied.")
                    details("View the Event", model)?.let(sections::add)
                }
                InvitationStatus.Failed -> {
                    val target = calendar?.displayName ?: "the calendar"
                    val reason = invitation.error?.let { ": $it" } ?: "."
                    sections += Section.Line("Could not add to $target$reason", Tone.Danger)
                    sections +=
                        Section.Retry(
                            CardButton(
                                "Retry",
                                enabled = idle && invitation.calendarId != null,
                                busy = model.busy == CardBusy.Retrying,
                            ),
                        )
                }
            }

            if (invitation.method == InvitationMethod.Reply) {
                sections +=
                    Section.Attendees(
                        invitation.attendees.map { (it.cn?.takeIf(String::isNotEmpty) ?: it.email) to it.partstat.raw },
                    )
                details("Open Event", model)?.let(sections::add)
            }
            return sections
        }

        private fun details(
            label: String,
            model: InvitationCardModel,
        ): Section.Details? = model.invitation.objectId?.let { Section.Details(label) }

        private fun addToCalendar(model: InvitationCardModel) =
            Section.AddToCalendar(
                CardButton(
                    "Add to Calendar…",
                    enabled = model.busy == null && model.writableCalendars.isNotEmpty(),
                    busy = model.busy == CardBusy.Adding,
                ),
            )

        private fun review(model: InvitationCardModel): Section.Review {
            val invitation = model.invitation
            val isCancel = invitation.method == InvitationMethod.Cancel
            val summary = invitation.summary.ifEmpty { "this event" }
            val inCalendar = model.calendar?.let { " in ${it.displayName}" } ?: ""
            return Section.Review(
                warning =
                    "This message claims to ${if (isCancel) "cancel" else "update"} an event already in your " +
                        "calendar. Nothing has changed yet — review it before accepting.",
                claimedSender =
                    invitation.organizer?.let {
                        it.cn?.takeIf(
                            String::isNotEmpty,
                        ) ?: it.email
                    } ?: "unknown",
                actualSender = invitation.fromAddr ?: "unknown",
                consequence =
                    if (isCancel) {
                        "Accepting will cancel \"$summary\"$inCalendar."
                    } else {
                        "Accepting will change \"$summary\"$inCalendar to the details shown above."
                    },
                confirm =
                    CardButton(
                        if (isCancel) "Confirm Cancellation" else "Accept Change",
                        enabled = model.busy == null,
                        busy = model.busy == CardBusy.Confirming,
                        prominent = true,
                    ),
                destructive = isCancel,
                detailsLabel = invitation.objectId?.let { "View Current Event" },
            )
        }

        private fun answers(model: InvitationCardModel): Section.Answers {
            val adding = model.answersOnAdding
            val identity = model.replyIdentity
            val idle = model.busy == null
            val buttons =
                Reply.entries.map { reply ->
                    reply to
                        CardButton(
                            reply.label,
                            enabled = idle && (adding || (identity != null && !model.isReadOnly)),
                            busy = model.busy == CardBusy.Responding(reply),
                            prominent = model.displayedPartstat == reply.partstat,
                        )
                }
            val notes = mutableListOf<String>()
            if (model.isReadOnly) notes += READ_ONLY_NOTE
            if (identity == null && !adding) notes += InvitationCardModel.NO_IDENTITY
            if (model.answeredSilently) notes += "Not sent to the organizer"
            var sending: String? = null
            var dead: Pair<String, CardButton>? = null
            val reply = model.ownReply
            when (reply?.outboxStatus) {
                "pending", "processing" -> sending = identity?.let { "Sending reply from ${it.address}…" }
                "unknown" -> notes += "Reply status unknown"
                "sent" -> notes += "Reply sent"
                "failed" -> notes += "Retrying…"
                "dead" -> {
                    val verb = if (model.displayedPartstat == Partstat.Accepted) "accepted" else "responded"
                    val reason = reply.error?.let { ": $it" } ?: "."
                    dead =
                        "You $verb, but the organizer has not been told. The reply could not be sent$reason" to
                        CardButton("Send Again", enabled = idle, busy = model.busy == CardBusy.SendingAgain)
                }
            }
            val comment = model.comment.trim()
            return Section.Answers(
                buttons = buttons,
                notes = notes,
                sending = sending,
                dead = dead,
                comment = comment.takeIf { it.isNotEmpty() },
                noteLabel = if (comment.isEmpty()) "Add a note to the organizer" else "Edit note",
                noteEnabled = idle,
            )
        }
    }
}
