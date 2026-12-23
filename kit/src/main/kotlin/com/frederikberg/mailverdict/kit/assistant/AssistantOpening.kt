package com.frederikberg.mailverdict.kit.assistant

import com.frederikberg.mailverdict.contract.ChatStarter
import com.frederikberg.mailverdict.contract.ChatStarterIntent
import com.frederikberg.mailverdict.contract.ChatStarterKind

/**
 * The first message a chat opened from a mail starts with, shown as the person's own: the entries that ask
 * for something specific start the assistant at once. Null where the person writes the first message
 * (asking about the mail, a rule, a blank chat); the server turns the starter itself into the instruction.
 */
val ChatStarter.openingText: String?
    get() =
        if (kind != ChatStarterKind.Mail) {
            null
        } else {
            when (intent) {
                ChatStarterIntent.Summarise -> "Summarise this mail."
                ChatStarterIntent.DraftReply -> "Draft a reply to this mail."
                ChatStarterIntent.AddToCalendar -> "Add this to my calendar."
                ChatStarterIntent.AddToContacts -> "Add the sender to my contacts."
                else -> null
            }
        }
