package com.frederikberg.mailverdict.kit.push

import com.frederikberg.mailverdict.kit.calendar.EventKey
import com.frederikberg.mailverdict.kit.net.ApiClient
import com.frederikberg.mailverdict.kit.reader.MessagePlaceResolver
import com.frederikberg.mailverdict.kit.search.MessagePlace
import com.frederikberg.mailverdict.kit.search.place
import java.time.LocalDate

/** The screen a notification tap ends up on. */
sealed interface PushDestination {
    data class Message(
        val place: MessagePlace,
    ) : PushDestination

    data class Chat(
        val chatId: String,
    ) : PushDestination

    data object Alerts : PushDestination

    data object Mailboxes : PushDestination

    data object Contacts : PushDestination

    data object Accounts : PushDestination

    /** The question whether to let a waiting device in. */
    data object WaitingDevice : PushDestination

    /** An event's page over the calendar on [day]; [answer] opens its reply confirmation for Accept or Decline. */
    data class CalendarEvent(
        val key: EventKey,
        val day: LocalDate?,
        val answer: Boolean? = null,
    ) : PushDestination

    data class CalendarDay(
        val day: LocalDate?,
    ) : PushDestination

    /** The invitations list with the invitation that came in [messageId] in view. */
    data class CalendarInvitations(
        val messageId: String,
    ) : PushDestination
}

/**
 * A notification names only the message; where it lives now (it may have moved since the push was
 * sent) comes from the server. A message that cannot be found any more, or a server that cannot be
 * reached, lands on the alert list, which says what is going on.
 *
 * A calendar notification on a phone that does not show the calendar ([calendarShown] false; it was set to
 * notify while it did) opens an invitation's mail, and anything else on the alert list, as an alert of a kind
 * the app did not know always did.
 */
suspend fun PushTarget.resolve(
    resolver: MessagePlaceResolver,
    api: ApiClient,
    calendarShown: Boolean = false,
): PushDestination =
    when (this) {
        PushTarget.Alerts -> PushDestination.Alerts
        PushTarget.Mailboxes -> PushDestination.Mailboxes
        PushTarget.Accounts -> PushDestination.Accounts
        PushTarget.Contacts -> if (calendarShown) PushDestination.Contacts else PushDestination.Alerts
        PushTarget.WaitingDevice -> PushDestination.WaitingDevice
        is PushTarget.Chat -> PushDestination.Chat(chatId)
        is PushTarget.Message ->
            resolver.place(api, messageId)?.let { PushDestination.Message(it) }
                ?: PushDestination.Alerts
        is PushTarget.CalendarEvent ->
            when {
                calendarShown -> PushDestination.CalendarEvent(key, day, answer)
                messageId != null -> PushTarget.Message(messageId).resolve(resolver, api)
                else -> PushDestination.Alerts
            }
        is PushTarget.CalendarDay -> if (calendarShown) PushDestination.CalendarDay(day) else PushDestination.Alerts
        is PushTarget.CalendarInvitations ->
            if (calendarShown) {
                PushDestination.CalendarInvitations(messageId)
            } else {
                PushTarget.Message(messageId).resolve(resolver, api)
            }
    }
