package com.frederikberg.mailverdict.push

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.frederikberg.mailverdict.MainActivity
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.contract.PushChannel
import com.frederikberg.mailverdict.kit.push.CalendarPushRouting
import com.frederikberg.mailverdict.kit.push.OnScreenChat
import com.frederikberg.mailverdict.kit.push.PushPayload
import com.frederikberg.mailverdict.kit.push.PushTarget
import com.frederikberg.mailverdict.kit.push.ShownNotifications
import com.frederikberg.mailverdict.kit.unlock.UnlockNotice
import com.frederikberg.mailverdict.kit.unlock.UnlockWake
import java.time.ZoneId

/**
 * Turns a push payload into a system notification, and a tap on it back into a [PushTarget]. A reminder and an
 * invitation are the calendar's to show ([calendar], present only in a build that shows the calendar); with
 * none, every alert is shown as it always was.
 */
class PushNotifier(
    private val context: Context,
    private val calendar: () -> CalendarNotifications? = { null },
) : ShownNotifications {
    private val manager = NotificationManagerCompat.from(context)

    fun createChannels() {
        val system = context.getSystemService(NotificationManager::class.java)
        system.createNotificationChannel(
            NotificationChannel(
                channelId(PushChannel.Mail),
                context.getString(R.string.push_channel_mail),
                NotificationManager.IMPORTANCE_HIGH,
            ),
        )
        system.createNotificationChannel(
            NotificationChannel(
                channelId(PushChannel.System),
                context.getString(R.string.push_channel_system),
                NotificationManager.IMPORTANCE_DEFAULT,
            ),
        )
    }

    /** False when the person (or Android 13's default) has not allowed this app to post notifications. */
    fun isAllowed(): Boolean = manager.areNotificationsEnabled()

    /** Whether the runtime permission still has to be asked for: Android 13 and later, not yet granted. */
    fun needsPermissionRequest(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED

    fun show(payload: PushPayload) {
        if (calendar()?.show(payload) == true) return
        if (!isAllowed()) return
        // The chat a push is about is open on this phone: the banner would only repeat the screen.
        if (payload.chatId?.let(OnScreenChat::isShowing) == true) return
        createChannels()
        val notification =
            NotificationCompat
                .Builder(context, channelId(payload.channel))
                .setSmallIcon(R.drawable.ic_stat_mail)
                .setContentTitle(payload.title ?: context.getString(R.string.app_name))
                .setContentText(payload.body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(payload.body))
                .setAutoCancel(true)
                .setContentIntent(tapIntent(payload))
                .apply { markReadIntent(payload)?.let { addAction(0, context.getString(R.string.push_mark_read), it) } }
                .build()
        // The tag is the alert id, so a second push for the same alert replaces the first.
        try {
            manager.notify(payload.tag ?: payload.url, NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
            // The permission was withdrawn between the check above and now.
        }
    }

    /** How this phone's unlocking of the server went, one notification for the whole outage; a tap opens the app. */
    fun showUnlockNotice(notice: UnlockNotice) {
        if (!isAllowed()) return
        createChannels()
        val open =
            Intent(context, MainActivity::class.java)
                .setAction(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val notification =
            NotificationCompat
                .Builder(context, channelId(PushChannel.System))
                .setSmallIcon(R.drawable.ic_stat_mail)
                .setContentTitle(context.getString(R.string.app_name))
                .setContentText(notice.body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(notice.body))
                .setSilent(notice.isQuiet)
                .setAutoCancel(true)
                .setContentIntent(PendingIntent.getActivity(context, 0, open, PendingIntent.FLAG_IMMUTABLE))
                .build()
        try {
            manager.notify(UnlockWake.TAG, NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
            // The permission was withdrawn between the check above and now.
        }
    }

    /**
     * Withdraws the notification of an alert that was read in the app, or dismissed elsewhere; a reminder the
     * server names by its reminder id takes the phone's own copy of that firing with it.
     */
    override fun cancel(alertId: String) {
        manager.cancel(alertId, NOTIFICATION_ID)
        calendar()?.withdraw(alertId)
    }

    /** The tags of the notifications on screen, which for an alert are its id, and the alert ids pushed reminders carry. */
    override fun shownTags(): List<String> =
        context
            .getSystemService(NotificationManager::class.java)
            .activeNotifications
            .filter { it.id == NOTIFICATION_ID }
            .mapNotNull { it.tag } + calendar()?.alertIdsShown().orEmpty()

    private fun tapIntent(payload: PushPayload): PendingIntent {
        val intent =
            Intent(context, MainActivity::class.java)
                .setAction(ACTION_OPEN)
                .addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP,
                ).putExtra(EXTRA_MESSAGE_ID, payload.messageId)
                .putExtra(EXTRA_CHAT_ID, payload.chatId)
                .putExtra(EXTRA_WAITING_DEVICE, payload.target == PushTarget.WaitingDevice)
                // For a link naming neither: where it leads is read from it on the tap.
                .putExtra(EXTRA_URL, payload.url)
                .putExtra(EXTRA_KIND, payload.kind)
        val code = (payload.tag ?: payload.url ?: "").hashCode()
        return PendingIntent.getActivity(
            context,
            code,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    /** The Mark as read button of a mail notification; none for an alert that names no message. */
    private fun markReadIntent(payload: PushPayload): PendingIntent? {
        val messageId = payload.messageId?.takeIf { payload.channel == PushChannel.Mail } ?: return null
        val tag = payload.tag ?: payload.url ?: return null
        val intent =
            Intent(context, MarkReadReceiver::class.java)
                .putExtra(EXTRA_MESSAGE_ID, messageId)
                .putExtra(EXTRA_TAG, tag)
        return PendingIntent.getBroadcast(
            context,
            tag.hashCode(),
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    companion object {
        const val ACTION_OPEN = "com.frederikberg.mailverdict.OPEN_NOTIFICATION"
        const val EXTRA_MESSAGE_ID = "message_id"
        const val EXTRA_TAG = "notification_tag"
        const val EXTRA_CHAT_ID = "chat_id"
        private const val EXTRA_WAITING_DEVICE = "waiting_device"
        private const val EXTRA_URL = "alert_url"
        private const val EXTRA_KIND = "alert_kind"
        private const val NOTIFICATION_ID = 1

        fun channelId(channel: PushChannel) = "alerts-${channel.raw}"

        /** Where a launch intent from a notification leads; null for any other launch. */
        fun targetOf(intent: Intent?): PushTarget? {
            if (intent?.action != ACTION_OPEN) return null
            val answer =
                if (intent.hasExtra(
                        CalendarNotifier.EXTRA_ANSWER,
                    )
                ) {
                    intent.getBooleanExtra(CalendarNotifier.EXTRA_ANSWER, true)
                } else {
                    null
                }
            CalendarPushRouting
                .target(
                    CalendarNotifier.extrasOf(intent.extras),
                    ZoneId.systemDefault(),
                    answer,
                )?.let { return it }
            if (intent.getBooleanExtra(EXTRA_WAITING_DEVICE, false)) return PushTarget.WaitingDevice
            return intent.getStringExtra(EXTRA_MESSAGE_ID)?.let { PushTarget.Message(it) }
                ?: intent.getStringExtra(EXTRA_CHAT_ID)?.let { PushTarget.Chat(it) }
                ?: PushPayload(url = intent.getStringExtra(EXTRA_URL), kind = intent.getStringExtra(EXTRA_KIND)).target
        }
    }
}
