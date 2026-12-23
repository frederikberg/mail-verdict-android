package com.frederikberg.mailverdict.kit.push

import com.frederikberg.mailverdict.kit.calendar.EventKey
import com.frederikberg.mailverdict.kit.calendar.QueuedCreate
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

/** Where a calendar notification leads, from the extras it carries. */
object CalendarPushRouting {
    /**
     * A reminder or an invitation in a calendar opens the event's page over the calendar on the event's day
     * in [zone] (an all-day event's own day); the phone's own copy of an event not saved yet opens it from the
     * queue. An invitation that reached no calendar opens the invitations list on its row, where it can be added
     * (its mail on a phone that does not show the calendar); the queue's notice
     * opens the calendar on the waiting event's day. Null for anything that is not a calendar notification.
     */
    fun target(
        extras: Map<String, String>,
        zone: ZoneId,
        answer: Boolean? = null,
    ): PushTarget? {
        val kind = extras[CalendarPushKeys.KIND]
        return when (kind) {
            CalendarPushKeys.REMINDER_KIND, CalendarPushKeys.INVITATION_KIND -> {
                val dayZone = if (extras[CalendarPushKeys.ALL_DAY] == "true") ZoneOffset.UTC else zone
                val day = PushWireDate.parse(extras[CalendarPushKeys.START])?.atZone(dayZone)?.toLocalDate()
                val messageId = extras[CalendarPushKeys.MESSAGE_ID]
                val objectId = extras[CalendarPushKeys.OBJECT_ID]
                val uid = extras[CalendarPushKeys.UID]
                when {
                    objectId != null ->
                        PushTarget.CalendarEvent(
                            EventKey(objectId.lowercase(), extras[CalendarPushKeys.RECURRENCE_ID]),
                            day,
                            messageId,
                            answer,
                        )
                    kind == CalendarPushKeys.REMINDER_KIND && uid != null ->
                        PushTarget.CalendarEvent(EventKey(QueuedCreate.LOCAL_PREFIX + uid.lowercase(), null), day)
                    kind == CalendarPushKeys.INVITATION_KIND && messageId != null ->
                        PushTarget.CalendarInvitations(messageId)
                    else -> PushTarget.Alerts
                }
            }
            CalendarPushKeys.QUEUE_KIND ->
                PushTarget.CalendarDay(
                    extras[CalendarPushKeys.DAY]?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
                )
            else -> null
        }
    }
}
