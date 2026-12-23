package com.frederikberg.mailverdict.kit.calendar

import com.frederikberg.mailverdict.contract.CalendarResponse
import com.frederikberg.mailverdict.contract.EventInstanceOut
import com.frederikberg.mailverdict.contract.EventOrganizerOut
import com.frederikberg.mailverdict.contract.EventOverlapOut
import com.frederikberg.mailverdict.contract.EventReminder
import com.frederikberg.mailverdict.contract.Partstat
import com.frederikberg.mailverdict.contract.RespondRequest
import com.frederikberg.mailverdict.kit.format.MailFormat
import com.frederikberg.mailverdict.kit.net.ApiError
import java.time.Instant

/**
 * The reply confirmation for answering an invitation from its page: the event it answers, to whom and from
 * which address, which events it applies to, what it overlaps, the reminder the person will get, a note,
 * and whether the invitation mail is marked read. Built once from the event; the sheet only draws it and
 * hands the person's choices back to [request].
 */
data class EventReplyConfirmation(
    val reply: Reply,
    val purpose: Purpose,
    /** "Accept this invitation?"; for the answer on record "Send again?" / "Send your answer?". */
    val title: String,
    /** For the answer on record, what the mail says and to whom: "Accepted · to Mira Klein". */
    val recordLine: String?,
    val eventTitle: String,
    /** "Today · 15:30 – 16:30". */
    val eventTime: String,
    val repeatSentence: String?,
    /** "Overlaps Dentist, 15:00 – 15:45 in Personal." */
    val overlap: String?,
    /** The overlapping events' names, which the sentence sets in bold. */
    val overlapTitles: List<String>,
    /** The organizer's name, else their address: "Reply to". */
    val recipient: String,
    /** "From". */
    val fromAddress: String,
    /** An occurrence of a series: "Applies to" is a switch between this event and the whole series. */
    val offersSeriesChoice: Boolean,
    /** For the answer on record, which events it is for, said instead of the switch. */
    val scopeLine: String?,
    /** The reminder row's first choice: null when declining, and when the answer on record is mailed. */
    val reminder: ReminderChoice?,
    val reminderOptions: List<ReminderOption>,
    val notePlaceholder: String,
    /** "Accept without telling the organizer"; null when the answer on record is mailed. */
    val silentTitle: String?,
    /** The switch "Mark the invitation mail as read": the mail is known and unread, and the answer is a new one. */
    val offersMarkRead: Boolean,
    val objectId: String,
    private val occurrence: String?,
    private val hadReminders: Boolean,
) {
    /** A first answer; the answer on record mailed again after its reply was not delivered; or mailed now, when none was. */
    enum class Purpose {
        Answer,
        SendAgain,
        SendLate,
        ;

        /** Mails the answer on record: nothing about it is chosen again. */
        val mailsRecord: Boolean get() = this != Answer
    }

    /** The reminder the answer writes to the person's copy. */
    sealed interface ReminderChoice {
        /** The reminders the event already carries, left as they are. */
        data class AsInvitation(
            val reminders: List<EventReminder>,
        ) : ReminderChoice

        /** One reminder at this offset from the start (negative = before). */
        data class Offset(
            val minutes: Int,
        ) : ReminderChoice

        data object None : ReminderChoice
    }

    data class ReminderOption(
        val choice: ReminderChoice,
        val title: String,
    )

    /**
     * The answer as sent: to the occurrence or the series, with the reminder choice (left alone when it is the
     * event's own, cleared for None only where there is something to clear) and whether the organizer is
     * told. The note travels only in a reply that is mailed: an answer that tells nobody would carry it to
     * nobody.
     */
    fun request(
        identityId: String,
        note: String,
        reminder: ReminderChoice?,
        sendReply: Boolean,
        wholeSeries: Boolean,
    ): RespondRequest {
        val trimmed = note.trim()
        val reminders =
            when (reminder) {
                null, is ReminderChoice.AsInvitation -> null
                is ReminderChoice.Offset -> listOf(EventReminder(offsetMinutes = reminder.minutes))
                ReminderChoice.None -> if (hadReminders) emptyList() else null
            }
        return RespondRequest(
            identityId = identityId,
            partstat = reply.partstat,
            comment = trimmed.takeIf { sendReply && it.isNotEmpty() },
            recurrenceId = occurrence.takeUnless { it == null || wholeSeries },
            sendReply = sendReply,
            reminders = reminders,
        )
    }

    companion object {
        const val SEND_TITLE = "Send reply"

        /** Under the silent answer while a note is typed. */
        const val SILENT_NOTE_LINE = "Your note goes only with “Send reply”."

        /** Offline nothing can be answered: the buttons wait and this line says why. */
        const val NEEDS_CONNECTION = "Answering needs a connection. Your note stays here."

        /** [wholeSeries] is, for the answer on record, which events it is for. */
        fun make(
            event: EventInstanceOut,
            calendar: CalendarResponse?,
            calendars: List<CalendarResponse>,
            fromAddress: String,
            reply: Reply,
            mailUnread: Boolean,
            now: Instant,
            clock: CalendarClock,
            purpose: Purpose = Purpose.Answer,
            wholeSeries: Boolean = true,
        ): EventReplyConfirmation {
            val recipient = event.organizer?.let(::name).orEmpty()
            val word = answerWord(reply)
            val start = MailFormat.parseInstant(event.dtstart) ?: now
            val end = MailFormat.parseInstant(event.dtend) ?: start
            val today = now.atZone(clock.zone).toLocalDate()
            val isOccurrence = event.isRecurring && event.recurrenceId != null
            val answered = event.partstat != null && event.partstat != Partstat.NeedsAction
            val initial = if (purpose.mailsRecord) null else initialReminder(event, calendar, reply)
            val firstName =
                event.organizer
                    ?.cn
                    ?.trim()
                    ?.split(' ')
                    ?.firstOrNull()
                    ?.takeIf { it.isNotEmpty() }
            return EventReplyConfirmation(
                reply = reply,
                purpose = purpose,
                // A sentence naming the answer and the person does not fit a title on one line: the title asks,
                // the line under it says what goes out.
                title =
                    when (purpose) {
                        Purpose.SendAgain -> "Send again?"
                        Purpose.SendLate -> "Send your answer?"
                        Purpose.Answer ->
                            when (reply) {
                                Reply.Accepted -> "Accept this invitation?"
                                Reply.Tentative -> "Answer Tentative?"
                                Reply.Declined -> "Decline this invitation?"
                            }
                    },
                recordLine = if (purpose.mailsRecord) "$word · to $recipient" else null,
                eventTitle = EventPage.title(event.summary),
                eventTime = EventPage.time(start, end, event.allDay, now, clock),
                repeatSentence =
                    if (event.isRecurring) RecurrenceSentence.describe(event.rrule, start, clock.zone) else null,
                overlap = OverlapSentence.text(event.overlaps.orEmpty(), calendars, now, clock),
                overlapTitles = event.overlaps.orEmpty().map { EventPage.title(it.summary) },
                recipient = recipient,
                fromAddress = fromAddress,
                offersSeriesChoice = isOccurrence && !purpose.mailsRecord,
                scopeLine =
                    if (isOccurrence && purpose.mailsRecord) {
                        if (wholeSeries) {
                            "For the whole series"
                        } else {
                            "For this event, ${clock.shortDay(start.atZone(clock.zone).toLocalDate(), today)}"
                        }
                    } else {
                        null
                    },
                reminder = initial,
                reminderOptions =
                    if (initial ==
                        null
                    ) {
                        emptyList()
                    } else {
                        reminderOptions(event, initial, answered, clock, today)
                    },
                notePlaceholder = "Add a note for ${firstName ?: recipient} (optional)",
                silentTitle =
                    if (purpose.mailsRecord) {
                        null
                    } else {
                        when (reply) {
                            Reply.Accepted -> "Accept without telling the organizer"
                            Reply.Tentative -> "Answer Tentative without telling the organizer"
                            Reply.Declined -> "Decline without telling the organizer"
                        }
                    },
                offersMarkRead = !purpose.mailsRecord && mailUnread,
                objectId = event.objectId,
                occurrence = event.recurrenceId,
                hadReminders = event.reminders.isNotEmpty(),
            )
        }

        /**
         * An accepted meeting reminds: the reminders the event already has, else for a timed event the
         * calendar's usual reminder, else none. An all-day event never starts from the usual reminder, which
         * counts minutes before its midnight and would ring the evening before. Declining reminds of nothing,
         * so it asks nothing.
         */
        fun initialReminder(
            event: EventInstanceOut,
            calendar: CalendarResponse?,
            reply: Reply,
        ): ReminderChoice? {
            if (reply == Reply.Declined) return null
            if (event.reminders.isNotEmpty()) return ReminderChoice.AsInvitation(event.reminders)
            val minutes = calendar?.resolvedDefaultReminderMinutes
            if (!event.allDay && minutes != null) return ReminderChoice.Offset(-minutes)
            return ReminderChoice.None
        }

        /** The presets that fit the event, the event's own reminders first when it has some, the prefilled one wherever it is not a preset, and None last. */
        private fun reminderOptions(
            event: EventInstanceOut,
            initial: ReminderChoice,
            answered: Boolean,
            clock: CalendarClock,
            today: java.time.LocalDate,
        ): List<ReminderOption> {
            val choices = mutableListOf<ReminderChoice>()
            if (event.reminders.isNotEmpty()) choices += ReminderChoice.AsInvitation(event.reminders)
            var offsets = ReminderPresets.offsets(event.allDay)
            if (initial is ReminderChoice.Offset && initial.minutes !in offsets) {
                // Both preset lists run from the nearest reminder to the earliest.
                offsets = (offsets + initial.minutes).sortedDescending()
            }
            choices += offsets.map { ReminderChoice.Offset(it) }
            choices += ReminderChoice.None
            return choices.map { ReminderOption(it, text(it, event.allDay, answered, clock, today)) }
        }

        /**
         * "15 min before", "On the day at 09:00", "None". The event's own reminders are "As in the invitation:
         * 15 min before" before the person answered, "Keep: 15 min before" once they have: by then the
         * reminders may be ones they chose themselves.
         */
        fun text(
            choice: ReminderChoice,
            allDay: Boolean,
            answered: Boolean,
            clock: CalendarClock,
            today: java.time.LocalDate,
        ): String =
            when (choice) {
                ReminderChoice.None -> "None"
                is ReminderChoice.Offset ->
                    ReminderPresets.text(EventReminder(offsetMinutes = choice.minutes), allDay, clock, today)
                is ReminderChoice.AsInvitation -> {
                    val words = choice.reminders.joinToString(", ") { ReminderPresets.text(it, allDay, clock, today) }
                    "${if (answered) "Keep" else "As in the invitation"}: $words"
                }
            }

        /**
         * What the sheet says over Send reply when the server did not take the answer: nothing was sent, and
         * what the person entered is still in the sheet. The server's reason stands as its own sentence: it
         * can start with a calendar's name.
         */
        fun failureText(error: ApiError): String {
            if (error is ApiError.Transport) {
                return "Not sent. The server cannot be reached. Your answer and note are still here."
            }
            val reason = error.userMessage.trim()
            val sentence = if (reason.endsWith(".")) reason else "$reason."
            return "Not sent. $sentence Your answer and note are still here."
        }

        fun name(organizer: EventOrganizerOut): String =
            organizer.cn?.trim()?.takeIf { it.isNotEmpty() } ?: organizer.email

        fun answerWord(reply: Reply): String =
            when (reply) {
                Reply.Accepted -> "Accepted"
                Reply.Tentative -> "Tentative"
                Reply.Declined -> "Declined"
            }

        fun reply(partstat: Partstat?): Reply? = Reply.entries.firstOrNull { it.partstat == partstat }
    }
}

/**
 * "Overlaps Dentist, 15:00 – 15:45 in Personal." The server works out what overlaps; this only says it. A
 * time on another day than today carries its day.
 */
object OverlapSentence {
    fun text(
        overlaps: List<EventOverlapOut>,
        calendars: List<CalendarResponse>,
        now: Instant,
        clock: CalendarClock,
    ): String? {
        if (overlaps.isEmpty()) return null
        val today = now.atZone(clock.zone).toLocalDate()
        val names = calendars.associate { it.id to it.displayName }
        val parts =
            overlaps.map { overlap ->
                val title = EventPage.title(overlap.summary)
                val start = MailFormat.parseInstant(overlap.start)
                val end = MailFormat.parseInstant(overlap.end) ?: start
                val time =
                    if (start == null || end == null) {
                        null
                    } else {
                        val day = start.atZone(clock.zone).toLocalDate()
                        val span = "${clock.time(start)} – ${clock.time(end)}"
                        if (day == today) span else "${clock.shortDay(day, today)}, $span"
                    }
                val where = names[overlap.calendarId]?.let { " in $it" }.orEmpty()
                if (time == null) "$title$where" else "$title, $time$where"
            }
        val joined = if (parts.size == 1) parts[0] else "${parts.dropLast(1).joinToString("; ")} and ${parts.last()}"
        return "Overlaps $joined."
    }
}

/**
 * What became of the person's reply to the organizer, from the server's outbox state: the line under the
 * answer bar, and the word their own row in the guest list carries beside the answer.
 */
data class AnswerStatus(
    val text: String,
    /** Waits for the person: amber. */
    val waits: Boolean = false,
    /** Send again, offered only while the server can be reached. */
    val offersSendAgain: Boolean = false,
    /** "Send one": no reply was mailed for the answer on record, and the server can be reached. */
    val offersSendOne: Boolean = false,
    /** Beside the answer on the person's own row: "sending", "not sent", "not mailed". */
    val rowNote: String? = null,
) {
    companion object {
        /**
         * [sending] while the answer is on its way from this phone; [silent] when the person's last answer here
         * told nobody; [offline] while the server cannot be reached. Says nothing for an event without someone
         * else organizing it, which has nobody to tell.
         */
        fun make(
            event: EventInstanceOut,
            sending: Boolean,
            silent: Boolean,
            offline: Boolean,
            ownAddress: String?,
            now: Instant,
            clock: CalendarClock,
        ): AnswerStatus? {
            val organizer = event.organizer ?: return null
            if (organizer.email.lowercase() == ownAddress?.lowercase()) return null
            val name = EventReplyConfirmation.name(organizer)
            if (sending) return AnswerStatus("Sending to $name…", rowNote = "sending")
            val partstat = event.partstat
            if (partstat == null || partstat == Partstat.NeedsAction) return null
            val reply = event.ownReply
            if (reply != null && reply.partstat == partstat && !silent) {
                return when (reply.outboxStatus) {
                    "pending", "processing", "failed" -> AnswerStatus("Sending to $name…", rowNote = "sending")
                    "sent" -> {
                        val at = MailFormat.parseInstant(reply.updatedAt)
                        val today = now.atZone(clock.zone).toLocalDate()
                        val time =
                            at?.let {
                                val day = it.atZone(clock.zone).toLocalDate()
                                if (day == today) clock.time(it) else "${clock.shortDay(day, today)}, ${clock.time(it)}"
                            }
                        AnswerStatus(listOfNotNull("Reply sent to $name", time).joinToString(" "))
                    }
                    "dead" ->
                        if (offline) {
                            AnswerStatus(
                                "Your answer was not sent to $name. Send it again once you are online.",
                                waits = true,
                                rowNote = "not sent",
                            )
                        } else {
                            AnswerStatus(
                                "Your answer was not sent to $name.",
                                waits = true,
                                offersSendAgain = true,
                                rowNote = "not sent",
                            )
                        }
                    else -> AnswerStatus("Reply status unknown")
                }
            }
            // Nobody was told of this answer by this app: Send one mails it now.
            if (silent) {
                return AnswerStatus(
                    "$name was not told: no reply was mailed.",
                    offersSendOne = !offline,
                    rowNote = "not mailed",
                )
            }
            // Answered, and the reply on record is for another answer, or there is none: whether another app
            // mailed one is not known here, so only MailVerdict's own part is said.
            if (reply != null && reply.partstat != Partstat.NeedsAction) {
                val told = EventPage.answer(reply.partstat).title
                return AnswerStatus(
                    "No reply was mailed for this answer: $name was last told “$told”.",
                    offersSendOne = !offline,
                )
            }
            return AnswerStatus("No reply to $name was mailed from MailVerdict.", offersSendOne = !offline)
        }
    }
}
