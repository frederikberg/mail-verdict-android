package com.frederikberg.mailverdict.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.contract.CalendarResponse
import com.frederikberg.mailverdict.kit.calendar.CalendarColor
import com.frederikberg.mailverdict.kit.calendar.CalendarSettingsStore
import com.frederikberg.mailverdict.kit.push.CalendarNotificationSettings
import com.frederikberg.mailverdict.kit.shell.CalendarServerRow
import com.frederikberg.mailverdict.kit.shell.CalendarServersState
import com.frederikberg.mailverdict.push.CalendarNotificationCallbacks
import com.frederikberg.mailverdict.push.CalendarNotificationsSection
import com.frederikberg.mailverdict.push.CalendarNotificationsWarning
import com.frederikberg.mailverdict.shell.CalendarServersCallbacks
import com.frederikberg.mailverdict.shell.CalendarServersSection

object CalendarSettingsTags {
    const val SCREEN = "calendar-settings"
    const val CALENDAR = "calendar-settings-calendar"
    const val LENGTH = "calendar-settings-length"
    const val REMINDER = "calendar-settings-reminder"
    const val FAILURE = "calendar-settings-failure"
    const val DECLINED = "calendar-settings-declined"
    const val WEEK_NUMBERS = "calendar-settings-week-numbers"
    const val CALENDARS = "calendar-settings-calendars"
    const val CONNECT = "calendar-settings-connect"

    fun choice(
        row: String,
        value: String,
    ) = "$row:$value"
}

/** What the calendar's settings show at one moment; a part left null is not there and its section is left out. */
data class CalendarSettingsScreenState(
    val defaults: CalendarSettingsStore.State = CalendarSettingsStore.State(),
    /** Where a new event goes: what the quick sheet, the form and the calendars list say too. */
    val calendar: CalendarResponse? = null,
    /** The calendar the setting names, when this phone's last pick outranks it; null when they are one. */
    val settingCalendar: CalendarResponse? = null,
    val calendars: List<CalendarResponse> = emptyList(),
    val notifications: CalendarNotificationSettings.State? = null,
    val showsDeclined: Boolean = false,
    val showsWeekNumbers: Boolean = true,
    val servers: CalendarServersState? = null,
    val serverRows: List<CalendarServerRow> = emptyList(),
)

class CalendarSettingsCallbacks(
    val onBack: () -> Unit,
    val onCalendar: (String) -> Unit,
    val onLength: (Int) -> Unit,
    val onReminder: (Int?) -> Unit,
    val onShowDeclined: (Boolean) -> Unit,
    val onShowWeekNumbers: (Boolean) -> Unit,
    val onConnectServer: () -> Unit,
    /** The calendars list; null while it is not there. */
    val onOpenCalendars: (() -> Unit)? = null,
    val notifications: CalendarNotificationCallbacks? = null,
    val servers: CalendarServersCallbacks? = null,
)

/**
 * The calendar's settings on one screen: on top, when something keeps reminders or invitations from showing, the
 * card that says so; what new events start with (the person's server settings, the same on the web and every phone);
 * what this phone shows, its two notification switches first; the calendars; the calendar servers with their state.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CalendarSettingsScreen(
    state: CalendarSettingsScreenState,
    callbacks: CalendarSettingsCallbacks,
    snackbar: SnackbarHostState = remember { SnackbarHostState() },
) {
    Scaffold(
        modifier = Modifier.testTag(CalendarSettingsTags.SCREEN),
        snackbarHost = { SnackbarHost(snackbar, Modifier.navigationBarsPadding()) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.calendar_settings_title)) },
                navigationIcon = {
                    IconButton(onClick = callbacks.onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(vertical = 8.dp),
        ) {
            val notifications = state.notifications
            val notificationCallbacks = callbacks.notifications
            NewEvents(state, callbacks)
            if (notifications != null && notificationCallbacks != null) {
                SectionHeader(stringResource(R.string.calendar_settings_notifications))
                CalendarNotificationsSection(
                    notifications,
                    notificationCallbacks,
                    Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
                // Under the switches, so a card that comes or grows with a switch turned moves nothing under the
                // finger that turned it.
                CalendarNotificationsWarning(
                    notifications,
                    notificationCallbacks.onWarningAction,
                    Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            SectionHeader(stringResource(R.string.calendar_settings_display))
            SwitchRow(
                stringResource(R.string.calendar_settings_week_numbers),
                null,
                state.showsWeekNumbers,
                CalendarSettingsTags.WEEK_NUMBERS,
                callbacks.onShowWeekNumbers,
            )
            SwitchRow(
                stringResource(R.string.calendar_settings_declined),
                stringResource(R.string.calendar_settings_declined_line),
                state.showsDeclined,
                CalendarSettingsTags.DECLINED,
                callbacks.onShowDeclined,
            )
            Footer(stringResource(R.string.calendar_settings_region))
            SectionHeader(stringResource(R.string.calendar_settings_calendars_and_servers))
            callbacks.onOpenCalendars?.let {
                LinkRow(
                    stringResource(R.string.calendar_menu_calendars),
                    stringResource(R.string.calendar_settings_calendars_line),
                    CalendarSettingsTags.CALENDARS,
                    it,
                )
            }
            LinkRow(
                stringResource(R.string.calendar_settings_connect),
                null,
                CalendarSettingsTags.CONNECT,
                callbacks.onConnectServer,
            )
            val servers = state.servers
            val serverCallbacks = callbacks.servers
            if (servers != null && serverCallbacks != null) {
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                CalendarServersSection(servers, state.serverRows, serverCallbacks, Modifier.padding(horizontal = 16.dp))
            }
        }
    }
}

/** "New events": the calendar, the length and the reminder a new event starts with, each written at once. */
@Composable
private fun NewEvents(
    state: CalendarSettingsScreenState,
    callbacks: CalendarSettingsCallbacks,
) {
    SectionHeader(stringResource(R.string.calendar_settings_new_events))
    val defaults = state.defaults.defaults
    val loadFailure = state.defaults.loadFailure
    if (defaults == null) {
        Footer(loadFailure ?: stringResource(R.string.calendar_settings_reading))
        return
    }
    val saving = state.defaults.saving
    ChoiceRow(
        title = stringResource(R.string.calendar_settings_calendar),
        line =
            state.settingCalendar?.let {
                stringResource(R.string.calendar_settings_calendar_last_used, it.displayName)
            },
        tag = CalendarSettingsTags.CALENDAR,
        enabled = CalendarSettingsStore.Field.Calendar !in saving,
        current = state.calendar?.id,
        value = {
            state.calendar?.let { calendar ->
                Dot(CalendarColor.resolve(calendar))
                Spacer(Modifier.width(8.dp))
                Text(calendar.displayName, color = MaterialTheme.colorScheme.primary)
            }
        },
        choices = state.calendars.map { it.id to it.displayName },
        dots = state.calendars.associate { it.id to CalendarColor.resolve(it) },
        onPick = callbacks.onCalendar,
    )
    ChoiceRow(
        title = stringResource(R.string.calendar_settings_length),
        tag = CalendarSettingsTags.LENGTH,
        enabled = CalendarSettingsStore.Field.Length !in saving,
        current = "${defaults.lengthMinutes}",
        value = {
            Text(CalendarSettingsStore.lengthText(defaults.lengthMinutes), color = MaterialTheme.colorScheme.primary)
        },
        choices = CalendarSettingsStore.lengths.map { "$it" to CalendarSettingsStore.lengthText(it) },
        onPick = { callbacks.onLength(it.toInt()) },
    )
    ChoiceRow(
        title = stringResource(R.string.calendar_settings_reminder),
        tag = CalendarSettingsTags.REMINDER,
        enabled = CalendarSettingsStore.Field.Reminder !in saving,
        current = "${defaults.reminderMinutes ?: NONE}",
        value = {
            Text(
                CalendarSettingsStore.reminderText(defaults.reminderMinutes),
                color = MaterialTheme.colorScheme.primary,
            )
        },
        choices = CalendarSettingsStore.reminders.map { "${it ?: NONE}" to CalendarSettingsStore.reminderText(it) },
        onPick = { callbacks.onReminder(it.toIntOrNull()) },
    )
    // A refusal says what stays, above the section's explanation, which stays too.
    state.defaults.failure?.let { failure ->
        Text(
            failure,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).testTag(CalendarSettingsTags.FAILURE),
        )
    }
    Footer(stringResource(R.string.calendar_settings_new_events_line))
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 6.dp),
    )
}

@Composable
private fun Footer(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
    )
}

@Composable
private fun Dot(color: String) {
    Box(Modifier.size(10.dp).background(Color(CalendarColor.argb(color)), CircleShape))
}

/**
 * A setting with its value; a tap opens the values to pick from beside the value, the one in use ticked. Picking the
 * one in use is a pick too: the calendar row's way back to its setting.
 */
@Composable
private fun ChoiceRow(
    title: String,
    tag: String,
    enabled: Boolean,
    value: @Composable () -> Unit,
    choices: List<Pair<String, String>>,
    onPick: (String) -> Unit,
    current: String?,
    dots: Map<String, String> = emptyMap(),
    line: String? = null,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .clickable(enabled = enabled) { open = true }
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .testTag(tag),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyLarge)
                line?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) { value() }
            Icon(Icons.Default.ArrowDropDown, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        }
        // Anchored at the row's end, where the value it changes is.
        Box(Modifier.align(Alignment.BottomEnd).padding(end = 16.dp)) {
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                for ((key, label) in choices) {
                    DropdownMenuItem(
                        text = { Text(label) },
                        leadingIcon = dots[key]?.let { color -> @Composable { Dot(color) } },
                        trailingIcon =
                            if (key == current) {
                                { Icon(Icons.Default.Check, contentDescription = null) }
                            } else {
                                null
                            },
                        onClick = {
                            open = false
                            onPick(key)
                        },
                        modifier = Modifier.testTag(CalendarSettingsTags.choice(tag, key)),
                    )
                }
            }
        }
    }
}

@Composable
private fun SwitchRow(
    title: String,
    line: String?,
    on: Boolean,
    tag: String,
    onChange: (Boolean) -> Unit,
) {
    // The whole row is the switch: its words toggle it as the switch does, and TalkBack reads them as its label.
    Row(
        Modifier
            .fillMaxWidth()
            .toggleable(value = on, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            line?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Switch(checked = on, onCheckedChange = null)
    }
}

@Composable
private fun LinkRow(
    title: String,
    line: String?,
    tag: String,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            line?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
    }
}

/** The reminder choice standing for "no reminder". */
private const val NONE = "none"
