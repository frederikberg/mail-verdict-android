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
}

/** The area a target opens in. Every one of them is mail's today; a new kind of target has to say where it lands. */
val LaunchTarget.area: RootArea
    get() =
        when (this) {
            is LaunchTarget.Notification,
            is LaunchTarget.Mailto,
            LaunchTarget.NewMessage,
            LaunchTarget.OpenTickets,
            LaunchTarget.NewAssistantChat,
            -> RootArea.Mail
        }
