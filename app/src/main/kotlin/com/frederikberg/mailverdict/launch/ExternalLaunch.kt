package com.frederikberg.mailverdict.launch

import android.content.Context
import android.content.Intent
import com.frederikberg.mailverdict.MainActivity
import com.frederikberg.mailverdict.kit.compose.MailtoLink
import com.frederikberg.mailverdict.push.PushNotifier

/**
 * How the activity's launch intent maps to a [LaunchTarget] and back. The shortcut actions are also
 * written in `res/xml/shortcuts.xml`, which a test reads against [targetOf].
 */
object ExternalLaunch {
    const val ACTION_NEW_MESSAGE = "com.frederikberg.mailverdict.NEW_MESSAGE"
    const val ACTION_OPEN_TICKETS = "com.frederikberg.mailverdict.OPEN_TICKETS"
    const val ACTION_NEW_ASSISTANT_CHAT = "com.frederikberg.mailverdict.NEW_ASSISTANT_CHAT"

    /** Published by [AreaShortcuts] only while the contacts area is part of the app. */
    const val ACTION_NEW_CONTACT = "com.frederikberg.mailverdict.NEW_CONTACT"

    /** Published by [AreaShortcuts] only while the calendar area is part of the app. */
    const val ACTION_NEW_EVENT = "com.frederikberg.mailverdict.NEW_EVENT"

    /** The intent a shortcut or tile fires: the activity, on top of whatever task it already has. */
    fun intentFor(
        context: Context,
        action: String,
    ): Intent =
        Intent(context, MainActivity::class.java)
            .setAction(action)
            .addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP,
            )

    /** Where [intent] leads; null for a plain launch, or one Android replays when the app comes back from recents. */
    fun targetOf(intent: Intent?): LaunchTarget? {
        if (intent == null || intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return null
        return when (intent.action) {
            PushNotifier.ACTION_OPEN -> PushNotifier.targetOf(intent)?.let(LaunchTarget::Notification)
            ACTION_NEW_MESSAGE -> LaunchTarget.NewMessage
            ACTION_OPEN_TICKETS -> LaunchTarget.OpenTickets
            ACTION_NEW_ASSISTANT_CHAT -> LaunchTarget.NewAssistantChat
            ACTION_NEW_CONTACT -> LaunchTarget.NewContact
            ACTION_NEW_EVENT -> LaunchTarget.NewEvent
            Intent.ACTION_SENDTO, Intent.ACTION_VIEW -> mailtoOf(intent)
            else -> null
        }
    }

    /**
     * What the sender wrote in the link, completed by the extras many apps put beside it (and by a bare
     * `mailto:` whose whole content is in them).
     */
    private fun mailtoOf(intent: Intent): LaunchTarget.Mailto? {
        val data = intent.data?.takeIf { it.scheme.equals("mailto", ignoreCase = true) } ?: return null
        val extras =
            MailtoLink(
                to = intent.getStringArrayExtra(Intent.EXTRA_EMAIL).orEmpty().toList(),
                cc = intent.getStringArrayExtra(Intent.EXTRA_CC).orEmpty().toList(),
                bcc = intent.getStringArrayExtra(Intent.EXTRA_BCC).orEmpty().toList(),
                subject = intent.getStringExtra(Intent.EXTRA_SUBJECT)?.ifEmpty { null },
                body = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()?.ifEmpty { null },
            )
        val link = (MailtoLink.parse(data.toString()) ?: MailtoLink()).filledFrom(extras)
        return LaunchTarget.Mailto(link.toUrl())
    }
}
