package com.frederikberg.mailverdict.kit.push

import com.frederikberg.mailverdict.contract.ContractJson
import com.frederikberg.mailverdict.contract.PushChannel
import com.frederikberg.mailverdict.kit.alerts.AlertKinds
import com.frederikberg.mailverdict.kit.calendar.EventKey
import com.frederikberg.mailverdict.kit.unlock.UnlockWake
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import java.net.URI
import java.time.LocalDate

/**
 * What the server sends with every Web Push: the notification's text, where tapping it leads, and the
 * alert id as its tag. A `read-sync` message has no text: its [type] says so and [resolved] names the
 * alerts whose notifications to withdraw.
 */
@Serializable
data class PushPayload(
    val title: String? = null,
    val body: String? = null,
    val url: String? = null,
    val tag: String? = null,
    val type: String? = null,
    val resolved: List<String> = emptyList(),
    /** The alert's kind; a reminder and an invitation carry their own keys below, every other kind none of them. */
    val kind: String? = null,
    @SerialName("object_id") val objectId: String? = null,
    @SerialName("recurrence_id") val recurrenceId: String? = null,
    val uid: String? = null,
    @SerialName("reminder_id") val reminderId: String? = null,
    @SerialName("fires_at") val firesAt: String? = null,
    val start: String? = null,
    val end: String? = null,
    @SerialName("all_day") val allDay: Boolean? = null,
    val place: String? = null,
    val link: String? = null,
    @SerialName("held_change") val heldChange: String? = null,
    /** `new`, `change` or `cancellation`. */
    val invitation: String? = null,
    val organizer: String? = null,
    val summary: String? = null,
    val overlap: String? = null,
    /** The waiting device a `device_approval` alert is about. */
    @SerialName("approval_id") val approvalId: String? = null,
    /** What a `wake` message asks for, and how far the server's asking has come; see [UnlockWake]. */
    val wake: String? = null,
    val step: String? = null,
) {
    /** The server lost its keys and asks this phone for them; null for every other message. */
    val unlockWake: UnlockWake? get() = if (type == TYPE_WAKE) UnlockWake.of(wake, step) else null

    val isReadSync: Boolean get() = type == TYPE_READ_SYNC

    /** The message a mail alert's link names (`/?message=<id>`); null for any other alert. */
    val messageId: String? get() = messageIdOf(url)

    /** New mail, one by one or summed up, is the mail channel; every other kind of alert is the system one, as in the server's own split. */
    val channel: PushChannel
        get() =
            if (kind == AlertKinds.MAIL_SUMMARY || messageId != null && kind != AlertKinds.RESTORE_LOST) {
                PushChannel.Mail
            } else {
                PushChannel.System
            }

    /** The assistant chat an `assistant_waiting` alert's link names (`/assistant?chat=<id>`); null for any other alert. */
    val chatId: String? get() = chatIdOf(url)

    val target: PushTarget
        get() =
            if (kind == AlertKinds.DEVICE_APPROVAL) {
                PushTarget.WaitingDevice
            } else {
                messageTarget
            }

    private val messageTarget: PushTarget
        get() =
            messageId?.let { PushTarget.Message(it) }
                ?: chatId?.let { PushTarget.Chat(it) }
                ?: pageTarget
                ?: PushTarget.Alerts

    private val isCalendarItem: Boolean
        get() = kind == CalendarPushKeys.REMINDER_KIND || kind == CalendarPushKeys.INVITATION_KIND

    /** Where a link naming no message and no chat leads; null for a path this version does not know. */
    private val pageTarget: PushTarget?
        get() =
            when (pathOf(url)) {
                // A reminder and an invitation are led by their own keys, and by the alert list without a calendar.
                CALENDAR_PATH.takeIf { !isCalendarItem } ->
                    PushTarget.CalendarDay(
                        queryValue(url, "date")?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
                    )
                CONTACTS_PATH -> PushTarget.Contacts
                ACCOUNTS_PATH -> PushTarget.Accounts
                else -> PushTarget.Mailboxes.takeIf { kind == AlertKinds.MAIL_SUMMARY }
            }

    /** A reminder's push, when it carries everything its notification is written from. */
    val reminderFacts: ReminderFacts?
        get() {
            if (kind != CalendarPushKeys.REMINDER_KIND) return null
            return ReminderFacts(
                reminderId = reminderId ?: return null,
                firesAt = PushWireDate.parse(firesAt) ?: return null,
                objectId = objectId?.lowercase(),
                recurrenceId = recurrenceId,
                uid = uid,
                summary = title.orEmpty(),
                start = PushWireDate.parse(start) ?: return null,
                end = PushWireDate.parse(end) ?: return null,
                allDay = allDay == true,
                place = place,
                link = link,
                heldChange = heldChange == "change",
            )
        }

    /** An invitation's push, when its kind is one this version knows. */
    val invitationFacts: InvitationFacts?
        get() {
            if (kind != CalendarPushKeys.INVITATION_KIND) return null
            return InvitationFacts(
                kind = InvitationFacts.Kind.of(invitation) ?: return null,
                organizer = organizer,
                summary = summary.orEmpty(),
                start = PushWireDate.parse(start),
                end = PushWireDate.parse(end),
                allDay = allDay == true,
                overlap = overlap,
                objectId = objectId?.lowercase(),
                recurrenceId = recurrenceId,
                messageId = messageId,
            )
        }

    /** A read-sync withdraws what it names and raises nothing; any other message is shown. */
    fun deliverTo(
        shown: ShownNotifications,
        show: (PushPayload) -> Unit,
    ) {
        if (isReadSync) resolved.forEach(shown::cancel) else show(this)
    }

    companion object {
        const val TYPE_READ_SYNC = "read-sync"
        private const val TYPE_WAKE = "wake"

        /** Anything that is not the expected JSON still shows as a notification, as a bare title. */
        fun parse(content: ByteArray): PushPayload =
            try {
                ContractJson.decodeFromString(serializer(), content.decodeToString())
            } catch (_: SerializationException) {
                PushPayload()
            } catch (_: IllegalArgumentException) {
                PushPayload()
            }

        fun messageIdOf(url: String?): String? = queryValue(url, "message")

        fun chatIdOf(url: String?): String? = if (pathOf(url) == ASSISTANT_PATH) queryValue(url, "chat") else null

        private const val ASSISTANT_PATH = "/assistant"
        private const val CALENDAR_PATH = "/calendar"
        private const val CONTACTS_PATH = "/contacts"
        private const val ACCOUNTS_PATH = "/settings/accounts"

        private fun pathOf(url: String?): String? =
            try {
                URI(url ?: return null).path
            } catch (_: java.net.URISyntaxException) {
                null
            }

        private fun queryValue(
            url: String?,
            name: String,
        ): String? {
            val query =
                try {
                    URI(url ?: return null).rawQuery
                } catch (_: java.net.URISyntaxException) {
                    return null
                } ?: return null
            return query
                .split('&')
                .map { it.substringBefore('=') to it.substringAfter('=', "") }
                .firstOrNull { it.first == name }
                ?.second
                ?.takeIf { it.isNotEmpty() }
        }
    }
}

/** Where tapping a notification leads. */
sealed interface PushTarget {
    data class Message(
        val messageId: String,
    ) : PushTarget

    /** A chat of the assistant that waits for the person's answer. */
    data class Chat(
        val chatId: String,
    ) : PushTarget

    /** The line for the mail that came in while the server was catching up: it names none. */
    data object Mailboxes : PushTarget

    data object Contacts : PushTarget

    /** The accounts screen, where a calendar server's sign-in is put right. */
    data object Accounts : PushTarget

    /** A device asks to be let in: the question about it, over wherever the person was. */
    data object WaitingDevice : PushTarget

    /** An alert that names no message: the alerts list shows it with its context. */
    data object Alerts : PushTarget

    /**
     * A reminder, or an invitation that reached a calendar: the event's page over the calendar, which shows
     * [day] when the person goes back. [answer] is Accept (true) or Decline (false) pressed on the
     * notification; [messageId] is an invitation's mail, where it leads on a phone that does not show the
     * calendar.
     */
    data class CalendarEvent(
        val key: EventKey,
        val day: LocalDate?,
        val messageId: String? = null,
        val answer: Boolean? = null,
    ) : PushTarget

    /** An invitation that reached no calendar: the invitations list on its row; on a phone without the calendar, its mail. */
    data class CalendarInvitations(
        val messageId: String,
    ) : PushTarget

    /** The queue's notice: the calendar on the day of the event that waits. */
    data class CalendarDay(
        val day: LocalDate?,
    ) : PushTarget
}
