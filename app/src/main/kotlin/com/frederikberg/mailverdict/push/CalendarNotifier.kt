package com.frederikberg.mailverdict.push

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.frederikberg.mailverdict.MainActivity
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.contract.ContractJson
import com.frederikberg.mailverdict.contract.PushChannel
import com.frederikberg.mailverdict.kit.calendar.EventPage
import com.frederikberg.mailverdict.kit.push.CalendarPushKeys
import com.frederikberg.mailverdict.kit.push.InvitationFacts
import com.frederikberg.mailverdict.kit.push.LocalReminder
import com.frederikberg.mailverdict.kit.push.ReminderAction
import com.frederikberg.mailverdict.kit.push.ReminderCenter
import com.frederikberg.mailverdict.kit.push.ShownNotification
import com.frederikberg.mailverdict.kit.push.ShownReminder
import kotlinx.serialization.builtins.ListSerializer
import java.io.File

/**
 * The calendar's notifications as Android shows them: two channels of their own, a reminder posted under its
 * reminder id (so the phone's own copy and the push are one notification, whichever came first), an
 * invitation under its alert id like the mail alert it stands in for, and the buttons on both.
 */
class CalendarNotifier(
    private val context: Context,
) {
    private val manager = NotificationManagerCompat.from(context)

    fun createChannels() {
        val system = context.getSystemService(NotificationManager::class.java)
        system.createNotificationChannel(
            NotificationChannel(
                REMINDERS_CHANNEL,
                context.getString(R.string.notify_channel_reminders),
                NotificationManager.IMPORTANCE_HIGH,
            ),
        )
        system.createNotificationChannel(
            NotificationChannel(
                INVITATIONS_CHANNEL,
                context.getString(R.string.notify_channel_invitations),
                NotificationManager.IMPORTANCE_HIGH,
            ),
        )
    }

    /** Notifications are allowed for the app, and its reminders' channel is not switched off. */
    fun remindersAllowed(): Boolean {
        if (!manager.areNotificationsEnabled()) return false
        val channel =
            context
                .getSystemService(
                    NotificationManager::class.java,
                ).getNotificationChannel(REMINDERS_CHANNEL)
        return channel == null || channel.importance != NotificationManager.IMPORTANCE_NONE
    }

    /** A reminder, from its alarm or its push ([alertId] for a push, which the server's clearing then reaches too). */
    fun showReminder(
        reminder: LocalReminder,
        alertId: String? = null,
    ) {
        if (!manager.areNotificationsEnabled()) return
        if (reminder.isQueueNotice) return showQueueNotice(reminder)
        createChannels()
        val extras = reminder.extras + listOfNotNull(alertId?.let { CalendarPushKeys.ALERT_ID to it })
        val builder =
            NotificationCompat
                .Builder(context, REMINDERS_CHANNEL)
                .setSmallIcon(R.drawable.ic_shell_calendar)
                .setContentTitle(reminder.title)
                .setContentText(reminder.body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(reminder.body))
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setWhen(reminder.deliverAtMs)
                .setShowWhen(true)
                .setAutoCancel(true)
                .setExtras(bundle(extras))
                .setContentIntent(openIntent(reminder.identifier, extras, null))
        when (reminder.action) {
            ReminderAction.Join ->
                extras[CalendarPushKeys.LINK]?.let { link ->
                    builder.addAction(
                        0,
                        context.getString(R.string.notify_join),
                        viewIntent(reminder.identifier, "join", Uri.parse(link)),
                    )
                }
            ReminderAction.Directions ->
                EventPage.place(extras[CalendarPushKeys.PLACE])?.let { place ->
                    builder.addAction(
                        0,
                        context.getString(R.string.notify_directions),
                        viewIntent(reminder.identifier, "directions", Uri.parse(place.mapsUri)),
                    )
                }
            ReminderAction.None -> Unit
        }
        builder.addAction(0, context.getString(R.string.notify_remind_later), snoozeIntent(reminder.identifier, extras))
        post(reminder.identifier, REMINDER_ID, builder)
    }

    private fun showQueueNotice(reminder: LocalReminder) {
        PushNotifier(context).createChannels()
        val builder =
            NotificationCompat
                .Builder(context, PushNotifier.channelId(PushChannel.System))
                .setSmallIcon(R.drawable.ic_shell_calendar)
                .setContentTitle(reminder.title)
                .setContentText(reminder.body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(reminder.body))
                .setAutoCancel(true)
                .setExtras(bundle(reminder.extras))
                .setContentIntent(openIntent(reminder.identifier, reminder.extras, null))
        post(reminder.identifier, REMINDER_ID, builder)
    }

    /**
     * An invitation, in place of its mail's alert: under the alert's id, so mail read elsewhere and the
     * server's clearing withdraw it as they withdraw a mail alert.
     */
    fun showInvitation(
        invitation: InvitationFacts,
        alertId: String,
        title: String,
        body: String,
    ) {
        if (!manager.areNotificationsEnabled()) return
        createChannels()
        val extras = invitation.extras + (CalendarPushKeys.ALERT_ID to alertId)
        val builder =
            NotificationCompat
                .Builder(context, INVITATIONS_CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_mail)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setCategory(NotificationCompat.CATEGORY_EVENT)
                .setAutoCancel(true)
                .setExtras(bundle(extras))
                .setContentIntent(openIntent(alertId, extras, null))
        if (invitation.offersAnswers) {
            builder
                .addAction(0, context.getString(R.string.notify_accept), openIntent(alertId, extras, answer = true))
                .addAction(0, context.getString(R.string.notify_decline), openIntent(alertId, extras, answer = false))
                .addAction(0, context.getString(R.string.notify_open), openIntent(alertId, extras, null, "open"))
        }
        post(alertId, INVITATION_ID, builder)
    }

    private fun post(
        tag: String,
        id: Int,
        builder: NotificationCompat.Builder,
    ) {
        try {
            manager.notify(tag, id, builder.build())
        } catch (_: SecurityException) {
            // The permission was withdrawn between the check and now.
        }
    }

    /** The reminders and the queue's notice on screen. */
    fun delivered(): List<ShownNotification> =
        context
            .getSystemService(NotificationManager::class.java)
            .activeNotifications
            .filter { it.id == REMINDER_ID && it.tag != null }
            .map { ShownNotification(it.tag, extrasOf(it.notification.extras)) }

    fun cancelReminder(tag: String) = manager.cancel(tag, REMINDER_ID)

    /** The alert ids pushed reminders on screen carry, for the server's clearing. */
    fun alertIdsShown(): List<String> = delivered().mapNotNull { it.extras[CalendarPushKeys.ALERT_ID] }

    /** Withdraws a pushed reminder by the alert id it came with. */
    fun cancelByAlertId(alertId: String) {
        delivered().filter { it.extras[CalendarPushKeys.ALERT_ID] == alertId }.forEach { cancelReminder(it.tag) }
    }

    private fun openIntent(
        tag: String,
        extras: Map<String, String>,
        answer: Boolean?,
        purpose: String = answer?.let { if (it) "accept" else "decline" } ?: "tap",
    ): PendingIntent {
        val intent =
            Intent(context, MainActivity::class.java)
                .setAction(PushNotifier.ACTION_OPEN)
                .addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP,
                ).putExtras(bundle(extras))
        if (answer != null) intent.putExtra(EXTRA_ANSWER, answer)
        return PendingIntent.getActivity(
            context,
            "$tag|$purpose".hashCode(),
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    /** A link or the maps app, straight from the notification. */
    private fun viewIntent(
        tag: String,
        purpose: String,
        uri: Uri,
    ): PendingIntent =
        PendingIntent.getActivity(
            context,
            "$tag|$purpose".hashCode(),
            Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE,
        )

    private fun snoozeIntent(
        tag: String,
        extras: Map<String, String>,
    ): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            "$tag|snooze".hashCode(),
            Intent(context, ReminderAlarmReceiver::class.java)
                .setAction(ReminderAlarmReceiver.ACTION_SNOOZE)
                .setData(Uri.fromParts(URI_SCHEME, tag, "snooze"))
                .putExtras(bundle(extras)),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    companion object {
        /** Fresh ids: a channel's importance cannot be raised once it exists. */
        const val REMINDERS_CHANNEL = "calendar-reminders"
        const val INVITATIONS_CHANNEL = "calendar-invitations"

        /** Reminders' own notification id, apart from the alerts' 1 that the server's clearing looks at. */
        const val REMINDER_ID = 2

        /** An invitation stands in for a mail alert and shares its id. */
        const val INVITATION_ID = 1

        const val EXTRA_ANSWER = "mv.answer"
        private const val PREFIX = "mv."
        const val URI_SCHEME = "mvreminder"

        fun bundle(extras: Map<String, String>): Bundle =
            Bundle().apply {
                extras.forEach { (k, v) ->
                    putString(
                        PREFIX + k,
                        v,
                    )
                }
            }

        fun extrasOf(bundle: Bundle?): Map<String, String> {
            bundle ?: return emptyMap()
            return bundle
                .keySet()
                .filter { it.startsWith(PREFIX) && it != EXTRA_ANSWER }
                .mapNotNull { key -> bundle.getString(key)?.let { key.removePrefix(PREFIX) to it } }
                .toMap()
        }
    }
}

/**
 * The phone's own reminder alarms. Android cannot list the alarms an app set, so each is kept in a file
 * beside the alarm, with everything its notification shows; the list of reminders that have shown is a
 * second file. Both live in the app's private files and are read by the alarm and boot receivers in a
 * process started just for them.
 */
class AlarmReminderCenter(
    private val context: Context,
    private val notifier: CalendarNotifier = CalendarNotifier(context),
) : ReminderCenter {
    private val directory = File(context.filesDir, "reminders")
    private val pendingFile = File(directory, "pending.json")
    private val shownFile = File(directory, "shown.json")
    private val alarms = context.getSystemService(AlarmManager::class.java)

    override fun pending(): List<LocalReminder> = synchronized(LOCK) { read(pendingFile, LocalReminder.serializer()) }

    override fun add(reminder: LocalReminder) =
        synchronized(LOCK) {
            write(
                pendingFile,
                LocalReminder.serializer(),
                pending().filter { it.identifier != reminder.identifier } + reminder,
            )
            arm(reminder)
        }

    override fun removePending(identifiers: Collection<String>) =
        synchronized(LOCK) {
            if (identifiers.isEmpty()) return@synchronized
            val names = identifiers.toSet()
            names.forEach { name -> alarmIntent(name, PendingIntent.FLAG_NO_CREATE)?.let(alarms::cancel) }
            write(pendingFile, LocalReminder.serializer(), pending().filter { it.identifier !in names })
        }

    override fun delivered(): List<ShownNotification> = notifier.delivered()

    override fun removeDelivered(identifiers: Collection<String>) = identifiers.forEach(notifier::cancelReminder)

    override fun shown(): List<ShownReminder> = synchronized(LOCK) { read(shownFile, ShownReminder.serializer()) }

    override fun saveShown(entries: List<ShownReminder>) =
        synchronized(LOCK) {
            write(shownFile, ShownReminder.serializer(), entries)
        }

    /** Sets every kept alarm again: a restart cancels them all. One whose time passed fires at once. */
    fun rearm() = synchronized(LOCK) { pending().forEach(::arm) }

    /** Alarms to the minute where the phone allows them, else the closest the system offers while it sleeps. */
    private fun arm(reminder: LocalReminder) {
        val intent = alarmIntent(reminder.identifier, PendingIntent.FLAG_UPDATE_CURRENT) ?: return
        try {
            if (exactAlarms(context)) {
                alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, reminder.deliverAtMs, intent)
            } else {
                alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, reminder.deliverAtMs, intent)
            }
        } catch (_: SecurityException) {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, reminder.deliverAtMs, intent)
        }
    }

    private fun alarmIntent(
        identifier: String,
        flags: Int,
    ): PendingIntent? =
        PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, ReminderAlarmReceiver::class.java)
                .setAction(ReminderAlarmReceiver.ACTION_FIRE)
                .setData(Uri.fromParts(CalendarNotifier.URI_SCHEME, identifier, null)),
            flags or PendingIntent.FLAG_IMMUTABLE,
        )

    private fun <T> read(
        file: File,
        serializer: kotlinx.serialization.KSerializer<T>,
    ): List<T> =
        runCatching {
            ContractJson.decodeFromString(
                ListSerializer(serializer),
                file.readText(),
            )
        }.getOrDefault(emptyList())

    private fun <T> write(
        file: File,
        serializer: kotlinx.serialization.KSerializer<T>,
        items: List<T>,
    ) {
        directory.mkdirs()
        val temporary = File(directory, file.name + ".tmp")
        temporary.writeText(ContractJson.encodeToString(ListSerializer(serializer), items))
        temporary.renameTo(file)
    }

    companion object {
        /** One process, several callers (the alarm, a push, a rebuild): the files change one at a time. */
        private val LOCK = Any()

        fun exactAlarms(context: Context): Boolean =
            Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
                context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

        /**
         * The receivers and the job that carry reminders while the app is closed, declared off in the manifest:
         * turned on only once the calendar's notifications act, so with the calendar switched off they never run.
         */
        val components =
            listOf(ReminderAlarmReceiver::class.java, ReminderBootReceiver::class.java, ReminderRefreshJob::class.java)

        fun setComponentsEnabled(
            context: Context,
            enabled: Boolean,
        ) {
            val state =
                if (enabled) {
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                } else {
                    PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
                }
            for (component in components) {
                val name = ComponentName(context, component)
                if (context.packageManager.getComponentEnabledSetting(name) == state) continue
                context.packageManager.setComponentEnabledSetting(name, state, PackageManager.DONT_KILL_APP)
            }
        }
    }
}
