package com.frederikberg.mailverdict.shell

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.core.content.edit
import com.frederikberg.mailverdict.AppGraph
import com.frederikberg.mailverdict.calendar.calendarStore
import com.frederikberg.mailverdict.kit.session.Connection
import com.frederikberg.mailverdict.kit.shell.ApiCalendarServersBackend
import com.frederikberg.mailverdict.kit.shell.CalendarServersStore
import com.frederikberg.mailverdict.kit.shell.RootArea
import com.frederikberg.mailverdict.kit.shell.ShellMemory
import com.frederikberg.mailverdict.kit.shell.ShellMemoryStore

/** The calendar servers of [connection]'s person, read once and kept current from the live stream. */
fun AppGraph.calendarServersStore(connection: Connection): CalendarServersStore =
    connectionStores.get(connection, CalendarServersStore::class) { scope ->
        CalendarServersStore(ApiCalendarServersBackend(connection.api), scope).also {
            it.follow(connection.liveEventHub.events, connection.liveEventHub.pathRestored)
        }
    }

/**
 * What the shell remembers on this phone, in a file of its own. A fixture run started afresh starts from nothing,
 * so the first-time announcement and the set-up row show in every run; the same run brought back after its
 * process ended ([freshRun] false) keeps what it remembered, as a phone does.
 */
class AndroidShellMemoryStore(
    context: Context,
    fixtureMode: Boolean,
    freshRun: Boolean = true,
) : ShellMemoryStore {
    private val prefs =
        context.getSharedPreferences(if (fixtureMode) FIXTURE_FILE else FILE, Context.MODE_PRIVATE).also {
            if (fixtureMode && freshRun) it.edit { clear() }
        }

    override fun read(): ShellMemory =
        ShellMemory(
            area = RootArea.entries.firstOrNull { it.name == prefs.getString(AREA, null) } ?: RootArea.Mail,
            hasCalendarServer = if (prefs.contains(HAS_SERVER)) prefs.getBoolean(HAS_SERVER, false) else null,
            setupRowDismissed = prefs.getBoolean(SETUP_DISMISSED, false),
            barAnnounced = prefs.getBoolean(ANNOUNCED, false),
            serverFeatures = prefs.getStringSet(FEATURES, null).orEmpty().toSet(),
            bellCount = if (prefs.contains(BELL_COUNT)) prefs.getInt(BELL_COUNT, 0) else null,
        )

    override fun write(memory: ShellMemory) {
        prefs.edit {
            putString(AREA, memory.area.name)
            memory.hasCalendarServer?.let { putBoolean(HAS_SERVER, it) } ?: remove(HAS_SERVER)
            putBoolean(SETUP_DISMISSED, memory.setupRowDismissed)
            putBoolean(ANNOUNCED, memory.barAnnounced)
            putStringSet(FEATURES, memory.serverFeatures)
            memory.bellCount?.let { putInt(BELL_COUNT, it) } ?: remove(BELL_COUNT)
        }
    }

    private companion object {
        const val FILE = "shell"
        const val FIXTURE_FILE = "shell-fixture"
        const val AREA = "area"
        const val HAS_SERVER = "has_calendar_server"
        const val SETUP_DISMISSED = "setup_row_dismissed"
        const val ANNOUNCED = "bar_announced"
        const val FEATURES = "server_features"
        const val BELL_COUNT = "bell_count"
    }
}

/**
 * The Calendar tab's number: the calendar's own count of what waits, asked for once the bar shows, so the tab
 * and the List's line are one reading. Null until the server has answered.
 */
@Composable
fun rememberInvitationBadge(
    graph: AppGraph,
    connection: Connection,
): Int? {
    val store = remember(connection) { graph.calendarStore(connection) }
    LaunchedEffect(store) { store.refreshInvitations() }
    return store.state
        .collectAsState()
        .value.invitations
}
