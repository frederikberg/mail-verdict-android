package com.frederikberg.mailverdict

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.frederikberg.mailverdict.calendar.calendarLeftFront
import com.frederikberg.mailverdict.calendar.calendarToFront
import com.frederikberg.mailverdict.contacts.rememberConnections
import com.frederikberg.mailverdict.kit.session.SessionState
import com.frederikberg.mailverdict.launch.AreaShortcuts
import com.frederikberg.mailverdict.launch.ExternalLaunch
import com.frederikberg.mailverdict.nav.AppNavigation
import com.frederikberg.mailverdict.security.DeviceSetupRoute
import com.frederikberg.mailverdict.signin.SignInRoute
import com.frederikberg.mailverdict.ui.theme.MailVerdictTheme
import com.frederikberg.mailverdict.ui.theme.isDark
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private lateinit var graph: AppGraph

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        graph =
            (application as MailVerdictApp).graphFor(
                FixtureMode.requested(intent),
                freshRun = savedInstanceState == null,
            )
        graph.presence.attach(this)
        // A recreated activity (rotation, process death) gets its launch intent again; it was acted on once.
        if (savedInstanceState == null) graph.deepLinks.offer(ExternalLaunch.targetOf(intent))
        setContent {
            // Published while the areas are reachable, and followed: the first start that learns of a calendar
            // server offers the shortcut then, not only from the next start on.
            val areasOn = graph.rememberConnections().areasOn
            LaunchedEffect(areasOn) { AreaShortcuts.publish(this@MainActivity, areasOn) }
            val theme by graph.preferences.theme.collectAsState()
            val sessionState by graph.session.state.collectAsState()
            MailVerdictTheme(darkTheme = theme.isDark()) {
                when (val state = sessionState) {
                    is SessionState.SignedOut ->
                        SignInRoute(
                            session = graph.session,
                            rejection = state.rejection,
                            fixtureMode = graph.fixtureMode,
                            openBrowser = ::openBrowser,
                            launch = { block -> graph.appScope.launch { block() } },
                        )
                    is SessionState.SettingUp ->
                        DeviceSetupRoute(graph = graph, setup = state.setup, serverUrl = state.serverUrl)
                    is SessionState.SignedIn ->
                        AppNavigation(
                            graph = graph,
                            connection = state.connection,
                            versionName = BuildConfig.VERSION_NAME,
                            onSignOut = graph.session::signOut,
                        )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        graph.deepLinks.offer(ExternalLaunch.targetOf(intent))
    }

    /** The stream runs only while the app is on screen; coming back reconnects at once and replays what was missed. */
    override fun onStart() {
        super.onStart()
        graph.session.onForeground()
        graph.readSyncOnForeground()
        graph.calendarToFront()
    }

    override fun onStop() {
        // A rotation stops the activity without the app leaving the front: an Undo on show stays.
        if (!isChangingConfigurations) graph.calendarLeftFront()
        graph.session.onBackground()
        super.onStop()
    }

    /** Called from the sign-in coroutine, which runs off the main thread. */
    private fun openBrowser(url: String) {
        runOnUiThread {
            try {
                CustomTabsIntent.Builder().build().launchUrl(this, Uri.parse(url))
            } catch (_: ActivityNotFoundException) {
                graph.session.reportBrowserUnavailable()
            }
        }
    }
}
