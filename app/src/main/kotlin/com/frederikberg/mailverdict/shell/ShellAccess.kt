package com.frederikberg.mailverdict.shell

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.core.content.edit
import com.frederikberg.mailverdict.AppGraph
import com.frederikberg.mailverdict.kit.calendar.ApiCalendarBackend
import com.frederikberg.mailverdict.kit.session.Connection
import com.frederikberg.mailverdict.kit.shell.ApiCalendarServersBackend
import com.frederikberg.mailverdict.kit.shell.CalendarServersStore
import com.frederikberg.mailverdict.kit.shell.InvitationBadge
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
 * What the shell remembers on this phone, in a file of its own. A fixture run starts from nothing each time,
 * so the first-time announcement and the set-up row show in every run.
 */
class AndroidShellMemoryStore(
    context: Context,
    fixtureMode: Boolean,
) : ShellMemoryStore {
    private val prefs =
        context.getSharedPreferences(if (fixtureMode) FIXTURE_FILE else FILE, Context.MODE_PRIVATE).also {
            if (fixtureMode) it.edit { clear() }
        }

    override fun read(): ShellMemory =
        ShellMemory(
            area = RootArea.entries.firstOrNull { it.name == prefs.getString(AREA, null) } ?: RootArea.Mail,
            hasCalendarServer = if (prefs.contains(HAS_SERVER)) prefs.getBoolean(HAS_SERVER, false) else null,
            setupRowDismissed = prefs.getBoolean(SETUP_DISMISSED, false),
            barAnnounced = prefs.getBoolean(ANNOUNCED, false),
        )

    override fun write(memory: ShellMemory) {
        prefs.edit {
            putString(AREA, memory.area.name)
            memory.hasCalendarServer?.let { putBoolean(HAS_SERVER, it) } ?: remove(HAS_SERVER)
            putBoolean(SETUP_DISMISSED, memory.setupRowDismissed)
            putBoolean(ANNOUNCED, memory.barAnnounced)
        }
    }

    private companion object {
        const val FILE = "shell"
        const val FIXTURE_FILE = "shell-fixture"
        const val AREA = "area"
        const val HAS_SERVER = "has_calendar_server"
        const val SETUP_DISMISSED = "setup_row_dismissed"
        const val ANNOUNCED = "bar_announced"
    }
}

/** The waiting invitations of [connection]'s person, kept for the Calendar tab's badge. */
fun AppGraph.invitationBadge(connection: Connection): InvitationBadge =
    connectionStores.get(connection, InvitationBadge::class) { scope ->
        InvitationBadge({ ApiCalendarBackend(connection.api).invitationCount() }, scope).also {
            it.follow(connection.liveEventHub.events)
        }
    }

/** The Calendar tab's number, read once the bar shows; null until the server has answered. */
@Composable
fun rememberInvitationBadge(
    graph: AppGraph,
    connection: Connection,
): Int? {
    val badge = remember(connection) { graph.invitationBadge(connection) }
    LaunchedEffect(badge) { badge.start() }
    return badge.count.collectAsState().value
}
