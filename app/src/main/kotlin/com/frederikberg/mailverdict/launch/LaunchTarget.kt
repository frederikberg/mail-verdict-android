package com.frederikberg.mailverdict.launch

import com.frederikberg.mailverdict.kit.push.PushTarget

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
