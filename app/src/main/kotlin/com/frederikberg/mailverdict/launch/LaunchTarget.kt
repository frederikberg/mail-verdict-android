package com.frederikberg.mailverdict.launch

import com.frederikberg.mailverdict.kit.push.PushTarget
import com.frederikberg.mailverdict.kit.shell.RootArea

/** Where something outside the app asked it to land. */
sealed interface LaunchTarget {
    /** A tap on a notification. */
    data class Notification(
        val target: PushTarget,
    ) : LaunchTarget

    /** A `mailto:` link, written as the composer reads it. */
    data class Mailto(
        val url: String,
    ) : LaunchTarget

    data object NewMessage : LaunchTarget

    /** The tickets still open, on the timeline at today. */
    data object OpenTickets : LaunchTarget

    /** A new, empty assistant chat with the keyboard up. */
    data object NewAssistantChat : LaunchTarget

    /** The new-contact form, where the contacts area is part of the app; elsewhere the app opens where it was. */
    data object NewContact : LaunchTarget

    /** The quick sheet for a new event, where the calendar area is part of the app; elsewhere the app opens where it was. */
    data object NewEvent : LaunchTarget
}

/** The area a target opens in; a new kind of target has to say where it lands. */
val LaunchTarget.area: RootArea
    get() =
        when (this) {
            is LaunchTarget.Notification ->
                when (target) {
                    is PushTarget.CalendarEvent, is PushTarget.CalendarDay, is PushTarget.CalendarInvitations ->
                        RootArea.Calendar
                    PushTarget.Contacts -> RootArea.Contacts
                    else -> RootArea.Mail
                }
            is LaunchTarget.Mailto,
            LaunchTarget.NewMessage,
            LaunchTarget.OpenTickets,
            LaunchTarget.NewAssistantChat,
            -> RootArea.Mail
            LaunchTarget.NewContact -> RootArea.Contacts
            LaunchTarget.NewEvent -> RootArea.Calendar
        }
