package com.frederikberg.mailverdict.push

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.frederikberg.mailverdict.MailVerdictApp
import com.frederikberg.mailverdict.R
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The Mark as read button of a mail notification: the mail is read in the background, with the stored
 * sign-in, without opening the app. The process may have been started for just this call, so
 * everything goes through the app's long-lived graph.
 */
class MarkReadReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        val messageId = intent.getStringExtra(PushNotifier.EXTRA_MESSAGE_ID) ?: return
        val tag = intent.getStringExtra(PushNotifier.EXTRA_TAG) ?: return
        val appContext = context.applicationContext
        val graph = (appContext as MailVerdictApp).currentGraph()
        val pending = goAsync()
        graph.appScope.launch {
            try {
                val done =
                    withTimeoutOrNull(
                        BUDGET_MS,
                    ) { graph.markNotificationRead(PushNotifier(appContext), messageId, tag) }
                if (done != true) {
                    // The button already took the notification away, so nothing else says the mail is still unread.
                    ContextCompat.getMainExecutor(appContext).execute {
                        Toast.makeText(appContext, R.string.push_mark_read_failed, Toast.LENGTH_LONG).show()
                    }
                }
            } finally {
                pending.finish()
            }
        }
    }

    private companion object {
        /** A receiver may hold the process for about ten seconds. */
        const val BUDGET_MS = 8_000L
    }
}
