package com.frederikberg.mailverdict.share

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.frederikberg.mailverdict.FixtureMode
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.contract.PushChannel
import com.frederikberg.mailverdict.kit.share.ShareDestination
import com.frederikberg.mailverdict.kit.share.ShareFailureNotice
import com.frederikberg.mailverdict.push.PushNotifier

/**
 * Tells the person, on the System channel, that a share they left did not fully arrive. A tap opens the
 * share screen again on that share, where Try again sends what is missing.
 */
class ShareFailureNotifier(
    private val context: Context,
    private val fixtureMode: Boolean,
) {
    fun show(
        shareId: String,
        notice: ShareFailureNotice,
    ) {
        val notifier = PushNotifier(context)
        if (!notifier.isAllowed()) return
        notifier.createChannels()
        val title =
            when (val destination = notice.destination) {
                ShareDestination.Orders -> context.getString(R.string.share_failed_orders)
                is ShareDestination.Draft -> context.getString(R.string.share_failed_draft, destination.accountName)
            }
        val missing = context.getString(R.string.share_failed_missing, notice.missing.joinToString(", "))
        val notification =
            NotificationCompat
                .Builder(context, PushNotifier.channelId(PushChannel.System))
                .setSmallIcon(R.drawable.ic_stat_mail)
                .setContentTitle(title)
                .setContentText(missing)
                .setStyle(NotificationCompat.BigTextStyle().bigText("$missing\n\n${notice.message}"))
                .setAutoCancel(true)
                .setContentIntent(reopen(shareId))
                .build()
        try {
            NotificationManagerCompat.from(context).notify(shareId, NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
            // The permission was withdrawn between the check above and now.
        }
    }

    fun cancel(shareId: String) = NotificationManagerCompat.from(context).cancel(shareId, NOTIFICATION_ID)

    private fun reopen(shareId: String): PendingIntent =
        PendingIntent.getActivity(
            context,
            shareId.hashCode(),
            Intent(context, ShareActivity::class.java)
                .setAction(ShareActivity.ACTION_REOPEN)
                .putExtra(ShareActivity.EXTRA_SHARE_ID, shareId)
                .putExtra(FixtureMode.EXTRA, fixtureMode)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    private companion object {
        /** Apart from alert notifications, whose id the read-sync withdrawal looks for. */
        const val NOTIFICATION_ID = 2
    }
}
