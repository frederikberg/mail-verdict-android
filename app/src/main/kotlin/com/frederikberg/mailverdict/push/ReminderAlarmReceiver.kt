package com.frederikberg.mailverdict.push

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import com.frederikberg.mailverdict.MailVerdictApp
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber

/**
 * A reminder's alarm going off, and Remind in 10 min pressed on its notification. Declared off in the manifest
 * and turned on with the calendar's notifications; the process may have been started for this call alone.
 */
class ReminderAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        val calendar = (context.applicationContext as MailVerdictApp).currentGraph().calendarNotifications ?: return
        val name = intent.data?.schemeSpecificPart ?: return
        val done = goAsync()
        calendar.scope.launch {
            try {
                when (intent.action) {
                    ACTION_FIRE -> calendar.alarmFired(name)
                    ACTION_SNOOZE -> calendar.snooze(name, CalendarNotifier.extrasOf(intent.extras))
                }
            } finally {
                done.finish()
            }
        }
    }

    companion object {
        const val ACTION_FIRE = "com.frederikberg.mailverdict.REMINDER_ALARM"
        const val ACTION_SNOOZE = "com.frederikberg.mailverdict.REMINDER_SNOOZE"
    }
}

/**
 * What cancels or moves every alarm the phone set: a restart, an update of the app, a new time zone, the
 * exact-alarm permission given. The kept alarms are set again at once, then the window is read again where
 * the person is signed in. Declared off in the manifest like the alarm receiver.
 */
class ReminderBootReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        val calendar = (context.applicationContext as MailVerdictApp).currentGraph().calendarNotifications ?: return
        Timber.i("reminders re-armed after %s", intent.action)
        val done = goAsync()
        calendar.scope.launch {
            try {
                calendar.rearm()
                withTimeoutOrNull(REBUILD_TIMEOUT_MS) { calendar.refresh(readServer = true) }
            } finally {
                done.finish()
            }
        }
    }

    private companion object {
        /** A receiver has about ten seconds; reading the window again is the part that may be cut short. */
        const val REBUILD_TIMEOUT_MS = 8_000L
    }
}

/**
 * Every few hours, with a network: the calendar is read again and the reminders of the next two days follow
 * it, for a phone that is rarely opened and hears of changes from no push.
 */
class ReminderRefreshJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        val calendar = (applicationContext as MailVerdictApp).currentGraph().calendarNotifications ?: return false
        calendar.scope.launch {
            try {
                withTimeoutOrNull(JOB_TIMEOUT_MS) { calendar.refresh(readServer = true) }
            } finally {
                jobFinished(params, false)
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean = false

    companion object {
        private const val JOB_ID = 761_037_100
        private const val INTERVAL_MS = 4L * 3600 * 1000
        private const val JOB_TIMEOUT_MS = 60_000L

        /** Asks for the job while reminders are on; cancels it otherwise. */
        fun schedule(
            context: Context,
            on: Boolean,
        ) {
            val jobs = context.getSystemService(JobScheduler::class.java)
            if (!on) return jobs.cancel(JOB_ID)
            if (jobs.getPendingJob(JOB_ID) != null) return
            jobs.schedule(
                JobInfo
                    .Builder(JOB_ID, ComponentName(context, ReminderRefreshJob::class.java))
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setPeriodic(INTERVAL_MS)
                    .setPersisted(true)
                    .build(),
            )
        }
    }
}
