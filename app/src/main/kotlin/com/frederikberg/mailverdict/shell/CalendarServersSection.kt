package com.frederikberg.mailverdict.shell

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.frederikberg.mailverdict.AppGraph
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.contacts.largeText
import com.frederikberg.mailverdict.kit.session.Connection
import com.frederikberg.mailverdict.kit.shell.CalendarServerRow
import com.frederikberg.mailverdict.kit.shell.CalendarServersState
import com.frederikberg.mailverdict.kit.shell.CalendarServersStore
import com.frederikberg.mailverdict.ui.FormTextField
import kotlinx.coroutines.launch

object CalendarServersTags {
    const val SCREEN = "calendar-servers"
    const val RETRY = "calendar-servers-retry"

    fun row(id: String) = "calendar-server:$id"

    fun action(id: String) = "calendar-server-action:$id"

    fun password(id: String) = "calendar-server-password:$id"

    fun save(id: String) = "calendar-server-save:$id"
}

/** What the servers' section can do; [onChangePassword] answers null when the password was taken, else why not. */
class CalendarServersCallbacks(
    val onSyncNow: (String) -> Unit,
    val onChangePassword: suspend (id: String, password: String) -> String?,
    val onRetry: () -> Unit,
)

/** [store]'s state and the callbacks that act on it, for a screen that embeds [CalendarServersSection]. */
@Composable
fun rememberCalendarServers(store: CalendarServersStore): Pair<CalendarServersState, CalendarServersCallbacks> {
    LaunchedEffect(store) { store.start() }
    val state by store.state.collectAsState()
    val scope = rememberCoroutineScope()
    val callbacks =
        remember(store) {
            CalendarServersCallbacks(
                onSyncNow = store::syncNow,
                onChangePassword = store::changePassword,
                onRetry = { scope.launch { store.load() } },
            )
        }
    return state to callbacks
}

/**
 * The person's calendar servers with their state, each with the one thing the phone can do about it: Sync now,
 * or Change password when the server says it refused the sign-in (`CalendarServerRow.problem`). Adding, pausing and removing a server happen on the web,
 * which the section's last line says. Drawn as a part of a scrolling settings screen.
 */
@Composable
fun CalendarServersSection(
    state: CalendarServersState,
    rows: List<CalendarServerRow>,
    callbacks: CalendarServersCallbacks,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            stringResource(R.string.calendar_servers_header),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(bottom = 4.dp),
        )
        val failure = state.loadFailure
        when {
            state.servers == null && failure != null ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.calendar_servers_load_failed, failure),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = callbacks.onRetry, modifier = Modifier.testTag(CalendarServersTags.RETRY)) {
                        Text(stringResource(R.string.calendar_servers_retry))
                    }
                }
            state.servers == null ->
                CircularProgressIndicator(Modifier.padding(16.dp).size(24.dp), strokeWidth = 2.dp)
            rows.isEmpty() ->
                Text(
                    stringResource(R.string.calendar_servers_none),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            else ->
                rows.forEachIndexed { index, row ->
                    if (index > 0) HorizontalDivider()
                    ServerRow(row, state.working == row.id, state.actionFailure[row.id], callbacks)
                }
        }
        Text(
            stringResource(R.string.calendar_servers_footer),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

@Composable
private fun ServerRow(
    row: CalendarServerRow,
    working: Boolean,
    failure: String?,
    callbacks: CalendarServersCallbacks,
) {
    // The form stays open with what was typed through a refusal, a rotation and the process ending.
    var changing by rememberSaveable(row.id) { mutableStateOf(false) }
    val remedy: @Composable () -> Unit = {
        when {
            working -> CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            row.action == CalendarServerRow.Action.SyncNow ->
                TextButton(
                    onClick = { callbacks.onSyncNow(row.id) },
                    modifier = Modifier.testTag(CalendarServersTags.action(row.id)),
                ) { Text(stringResource(R.string.calendar_servers_sync_now)) }
            row.action == CalendarServerRow.Action.ChangePassword && !changing ->
                TextButton(
                    onClick = { changing = true },
                    modifier = Modifier.testTag(CalendarServersTags.action(row.id)),
                ) { Text(stringResource(R.string.calendar_servers_change_password)) }
        }
    }
    // The remedy beside the state; at the largest text under it, where two columns would break every word.
    val stacked = largeText()
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp).testTag(CalendarServersTags.row(row.id))) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatusIcon(row.status)
            Column(Modifier.weight(1f)) {
                Text(row.name, style = MaterialTheme.typography.bodyLarge)
                Text(
                    row.detail,
                    style = MaterialTheme.typography.bodyMedium,
                    color = detailColor(row.status),
                )
            }
            if (!stacked) remedy()
        }
        if (stacked) Box(Modifier.padding(start = 24.dp)) { remedy() }
        failure?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(start = 36.dp, top = 4.dp),
            )
        }
        if (changing) {
            PasswordForm(row.id, callbacks.onChangePassword) { changing = false }
        }
    }
}

/** The new password typed in place; it is emptied only once the server took it, and a refusal keeps it beside the reason. */
@Composable
private fun PasswordForm(
    id: String,
    onChange: suspend (id: String, password: String) -> String?,
    onDone: () -> Unit,
) {
    // A password is kept in memory only, never in the saved state the system holds for the activity.
    var password by remember(id) { mutableStateOf("") }
    var problem by rememberSaveable(id) { mutableStateOf<String?>(null) }
    var sending by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val save = {
        if (!sending) {
            sending = true
            scope.launch {
                problem = onChange(id, password)
                sending = false
                if (problem == null) {
                    password = ""
                    onDone()
                }
            }
        }
    }
    Column(Modifier.padding(start = 36.dp, top = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        FormTextField(
            value = password,
            onValueChange = { password = it },
            label = stringResource(R.string.calendar_servers_new_password),
            tag = CalendarServersTags.password(id),
            error = problem,
            secret = true,
            enabled = !sending,
            onDone = { save() },
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onDone, enabled = !sending) { Text(stringResource(R.string.calendar_servers_cancel)) }
            TextButton(
                onClick = { save() },
                enabled = !sending && password.isNotEmpty(),
                modifier = Modifier.testTag(CalendarServersTags.save(id)),
            ) { Text(stringResource(R.string.calendar_servers_save)) }
        }
    }
}

@Composable
private fun StatusIcon(status: CalendarServerRow.Status) {
    val modifier = Modifier.size(24.dp)
    when (status) {
        CalendarServerRow.Status.Healthy ->
            Icon(Icons.Default.CheckCircle, contentDescription = null, tint = healthyColor(), modifier = modifier)
        // Synced and listing nothing: no green, since a server that stopped letting MailVerdict in looks the same.
        CalendarServerRow.Status.Empty ->
            Icon(
                Icons.Outlined.Info,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = modifier,
            )
        CalendarServerRow.Status.Syncing ->
            Icon(
                Icons.Default.Refresh,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = modifier,
            )
        CalendarServerRow.Status.Retrying, CalendarServerRow.Status.Failing ->
            Icon(
                Icons.Default.Warning,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = modifier,
            )
        CalendarServerRow.Status.Paused ->
            Icon(
                painterResource(R.drawable.ic_calendar_waiting),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = modifier,
            )
    }
}

@Composable
private fun detailColor(status: CalendarServerRow.Status): Color =
    when (status) {
        CalendarServerRow.Status.Retrying, CalendarServerRow.Status.Failing -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

/** Green for a server that is fine: the one place the app says "all well" with a colour. */
@Composable
private fun healthyColor(): Color =
    if (MaterialTheme.colorScheme.surface.luminance() < 0.5f) Color(0xFF81C995) else Color(0xFF1E8E3E)

/**
 * The servers on a page of their own: the way to them until the calendar's settings screen embeds the section,
 * reached from "Calendar and contacts" in Settings.
 */
@Composable
fun CalendarServersRoute(
    graph: AppGraph,
    connection: Connection,
    onBack: () -> Unit,
) {
    val store = remember(connection) { graph.calendarServersStore(connection) }
    val (state, callbacks) = rememberCalendarServers(store)
    CalendarServersScreen(state, state.rows(System.currentTimeMillis()), callbacks, onBack)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CalendarServersScreen(
    state: CalendarServersState,
    rows: List<CalendarServerRow>,
    callbacks: CalendarServersCallbacks,
    onBack: () -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.areas_setup_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
            )
        },
        modifier = Modifier.testTag(CalendarServersTags.SCREEN),
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
        ) {
            CalendarServersSection(state, rows, callbacks)
        }
    }
}
