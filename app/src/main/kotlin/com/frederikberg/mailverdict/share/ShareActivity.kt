package com.frederikberg.mailverdict.share

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.frederikberg.mailverdict.AppGraph
import com.frederikberg.mailverdict.FixtureMode
import com.frederikberg.mailverdict.MailVerdictApp
import com.frederikberg.mailverdict.MainActivity
import com.frederikberg.mailverdict.kit.session.SessionState
import com.frederikberg.mailverdict.ui.theme.MailVerdictTheme
import com.frederikberg.mailverdict.ui.theme.isDark
import java.util.UUID

/**
 * What another app's share sheet opens: the files go to Orders, or into a new draft in a chosen
 * account, without opening the app. It runs in the sharing app's task and hands back to it when done.
 */
class ShareActivity : ComponentActivity() {
    private lateinit var graph: AppGraph

    /** Names this share's store and copies, so a recreated screen finds the share it was showing. */
    private lateinit var shareId: String

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        graph = (application as MailVerdictApp).graphFor(FixtureMode.requested(intent))
        val reopened = savedInstanceState == null && intent.action == ACTION_REOPEN
        shareId =
            savedInstanceState?.getString(SHARE_ID)
                ?: intent.getStringExtra(EXTRA_SHARE_ID)?.takeIf { reopened }
                ?: UUID.randomUUID().toString()
        val notifier = ShareFailureNotifier(applicationContext, graph.fixtureMode)
        if (reopened) notifier.cancel(shareId)
        val shared = Intent(intent)
        val reader = SharedItemReader(applicationContext, SharedItemReader.directoryFor(applicationContext, shareId))
        setContent {
            val theme by graph.preferences.theme.collectAsState()
            val sessionState by graph.session.state.collectAsState()
            MailVerdictTheme(darkTheme = theme.isDark()) {
                when (val state = sessionState) {
                    is SessionState.SignedOut, is SessionState.SettingUp ->
                        ShareNotSignedInScreen(onOpenApp = ::openApp, onClose = ::finish)
                    is SessionState.SignedIn ->
                        ShareRoute(
                            graph,
                            state.connection,
                            shareId,
                            reopened,
                            notifier,
                            read = { reader.read(shared) },
                            onGone = ::openApp,
                            onClose = ::finish,
                        )
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(SHARE_ID, shareId)
    }

    private fun openApp() {
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
    }

    companion object {
        /** A tap on a share's failure notification: the same share again, by [EXTRA_SHARE_ID]. */
        const val ACTION_REOPEN = "com.frederikberg.mailverdict.REOPEN_SHARE"
        const val EXTRA_SHARE_ID = "share_id"
        private const val SHARE_ID = "share_id"
    }
}
