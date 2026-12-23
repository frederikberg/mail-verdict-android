package com.frederikberg.mailverdict.calendar

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.kit.calendar.BirthdayCalendar
import com.frederikberg.mailverdict.kit.calendar.CalendarColor
import com.frederikberg.mailverdict.kit.calendar.CalendarPageModel
import com.frederikberg.mailverdict.kit.calendar.CalendarsSheet

object CalendarsTags {
    const val SCREEN = "calendars"
    const val PAGE = "calendar-page"
    const val NEW = "calendar-new"
    const val NOT_SHOWN = "calendars-not-shown"
    const val NEW_ROW = "calendars-new-row"
    const val NOT_SHOWN_ROW = "calendars-not-shown-row"
    const val BIRTHDAYS = "calendars-birthdays"
    const val NAME = "calendar-page-name"
    const val SERVER_COLOR = "calendar-page-server-color"
    const val DEFAULT_REMINDER = "calendar-page-default-reminder"
    const val NOTIFIES = "calendar-page-notifies"
    const val ENABLED = "calendar-page-enabled"
    const val NEW_NAME = "calendar-new-name"
    const val NEW_ADD = "calendar-new-add"
    const val NEW_FAILURE = "calendar-new-failure"

    fun row(id: String) = "calendars-row:$id"

    fun info(id: String) = "calendars-info:$id"

    fun swatch(color: String) = "calendar-swatch:$color"

    fun enabled(id: String) = "calendars-enabled:$id"

    fun server(id: String) = "calendar-new-server:$id"
}

class CalendarsCallbacks(
    val onBack: () -> Unit,
    val onToggle: (String) -> Unit,
    val onOpenPage: (String) -> Unit,
    val onNew: () -> Unit,
    val onNotShown: () -> Unit,
    /** The phone's own Birthdays shown or hidden; null while there is no such calendar. */
    val onBirthdays: (() -> Unit)? = null,
)

/**
 * The calendars, from the calendar's "...": every calendar by server with its circle (a tap on the row shows or hides
 * it, on every device and the web, which the list says under the calendars), what is special about it, its lock, and
 * (i) for its page; the phone's own Birthdays; then New calendar, the calendars not shown in the list, and the to-do
 * lists that hold no events. On Android a page of its own, as the event pages are.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CalendarsScreen(
    sheet: CalendarsSheet,
    saving: Set<String>,
    callbacks: CalendarsCallbacks,
    snackbar: SnackbarHostState = remember { SnackbarHostState() },
) {
    Scaffold(
        modifier = Modifier.testTag(CalendarsTags.SCREEN),
        snackbarHost = { SnackbarHost(snackbar, Modifier.navigationBarsPadding()) },
        topBar = { BackBar(stringResource(R.string.calendar_menu_calendars), callbacks.onBack) },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding(),
        ) {
            for (error in sheet.serverErrors) {
                Row(
                    Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Default.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                    Spacer(Modifier.width(12.dp))
                    Text(error, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                }
            }
            sheet.groups.forEachIndexed { index, group ->
                Header(group.title)
                for (row in group.rows) {
                    CalendarRow(row, row.id in saving, { callbacks.onToggle(row.id) }) { callbacks.onOpenPage(row.id) }
                }
                listOfNotNull(
                    group.answersLine,
                    CalendarsSheet.VISIBILITY_LINE.takeIf { index == sheet.groups.lastIndex },
                ).forEach { Footnote(it) }
            }
            callbacks.onBirthdays?.let { toggle ->
                Header(stringResource(R.string.calendars_on_this_phone))
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .clickable(onClick = toggle)
                        .padding(horizontal = 16.dp)
                        .testTag(CalendarsTags.BIRTHDAYS),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Circle(BirthdayCalendar.COLOR, sheet.birthdaysShown)
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(BirthdayCalendar.NAME, style = MaterialTheme.typography.bodyLarge)
                        Text(
                            stringResource(R.string.calendars_birthdays_line),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            LinkRow(stringResource(R.string.calendars_new), Icons.Default.Add, CalendarsTags.NEW_ROW, callbacks.onNew)
            sheet.notShownLine?.let { LinkRow(it, null, CalendarsTags.NOT_SHOWN_ROW, callbacks.onNotShown) }
            sheet.todoLine?.let { Footnote(it) }
        }
    }
}

/** One calendar: the row shows or hides it (its circle filled = shown), its name and second line, a lock, and (i) for its page. */
@Composable
private fun CalendarRow(
    row: CalendarsSheet.Row,
    saving: Boolean,
    onToggle: () -> Unit,
    onInfo: () -> Unit,
) {
    Row(Modifier.fillMaxWidth().padding(end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier
                .weight(1f)
                .heightIn(min = 56.dp)
                .clickable(enabled = !saving, onClick = onToggle)
                .padding(start = 16.dp, top = 6.dp, bottom = 6.dp)
                .testTag(CalendarsTags.row(row.id)),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Circle(row.color, row.isShown)
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(row.name, style = MaterialTheme.typography.bodyLarge)
                row.detail?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (row.readOnly) {
                Icon(
                    Icons.Default.Lock,
                    contentDescription = stringResource(R.string.calendar_event_read_only),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 8.dp).size(18.dp),
                )
            }
        }
        IconButton(onClick = onInfo, modifier = Modifier.testTag(CalendarsTags.info(row.id))) {
            Icon(
                Icons.Default.Info,
                contentDescription = stringResource(R.string.calendars_about, row.name),
                tint = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

/** Filled with a tick: the calendar's events are drawn. A ring: hidden. */
@Composable
private fun Circle(
    color: String,
    filled: Boolean,
) {
    val tint = Color(CalendarColor.argb(color))
    Box(
        Modifier
            .size(26.dp)
            .then(
                if (filled) {
                    Modifier.background(
                        tint,
                        CircleShape,
                    )
                } else {
                    Modifier.border(BorderStroke(2.dp, tint), CircleShape)
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (filled) {
            Icon(
                Icons.Default.Check,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

class CalendarPageCallbacks(
    val onBack: () -> Unit,
    val onRename: (String) -> Unit,
    val onColor: (String?) -> Unit,
    val onDefaultReminder: (CalendarPageModel.DefaultReminder) -> Unit,
    val onNotifies: (Boolean) -> Unit,
    val onEnabled: (Boolean) -> Unit,
)

/**
 * A calendar's own page: its name (a rename on its server), its colour with the server's own first, under Reminders
 * the default for new events and whether its events remind at all, which address answers its invitations (facts
 * set on the web, said as sentences), and Show in Calendars.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CalendarPageScreen(
    page: CalendarPageModel?,
    saving: Boolean,
    callbacks: CalendarPageCallbacks,
    snackbar: SnackbarHostState = remember { SnackbarHostState() },
) {
    Scaffold(
        modifier = Modifier.testTag(CalendarsTags.PAGE),
        snackbarHost = { SnackbarHost(snackbar, Modifier.navigationBarsPadding()) },
        topBar = { BackBar(page?.name.orEmpty(), callbacks.onBack) },
    ) { padding ->
        if (page == null) {
            Text(
                stringResource(R.string.calendar_page_gone),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(padding).padding(24.dp),
            )
            return@Scaffold
        }
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(bottom = 16.dp),
        ) {
            Header(stringResource(R.string.calendar_page_name))
            if (page.canRename) {
                // The field is the one place the name lives while it is typed; a rename arrives from elsewhere only while it is not.
                var name by rememberSaveable(page.id) { mutableStateOf(page.name) }
                var editing by remember { mutableStateOf(false) }
                LaunchedEffect(page.name) { if (!editing) name = page.name }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { callbacks.onRename(name) }),
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .onFocusChanged { focus ->
                                if (editing && !focus.isFocused) callbacks.onRename(name)
                                editing = focus.isFocused
                            }.testTag(CalendarsTags.NAME),
                )
                Footnote(stringResource(R.string.calendar_page_rename_line))
            } else {
                Row(
                    Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(page.name, style = MaterialTheme.typography.bodyLarge)
                }
            }
            Header(stringResource(R.string.calendar_page_colour))
            Palette(page.serverColor, if (page.hasColorOverride) page.color else null, !saving, callbacks.onColor)
            Header(stringResource(R.string.calendar_page_reminders))
            ReminderChoice(page, !saving, callbacks.onDefaultReminder)
            page.notifies?.let { on ->
                SwitchLine(
                    stringResource(R.string.calendar_page_notifies),
                    CalendarPageModel.NOTIFY_LINE,
                    on,
                    !saving,
                    CalendarsTags.NOTIFIES,
                    callbacks.onNotifies,
                )
            }
            Header(stringResource(R.string.calendar_page_invitations))
            Footnote(page.answersLine)
            for (line in page.invitationLines) {
                Text(
                    line,
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }
            HorizontalDivider(Modifier.padding(vertical = 12.dp))
            SwitchLine(
                stringResource(R.string.calendar_page_show),
                CalendarPageModel.ENABLED_LINE,
                page.isEnabled,
                !saving,
                CalendarsTags.ENABLED,
                callbacks.onEnabled,
            )
        }
    }
}

/** The calendar server's own colour first, ticked while nothing is picked over it; then the twelve. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Palette(
    serverColor: String?,
    selected: String?,
    enabled: Boolean,
    onPick: (String?) -> Unit,
) {
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        serverColor?.let { server ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable(enabled = enabled) { onPick(null) }
                    .testTag(CalendarsTags.SERVER_COLOR),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Swatch(server, selected == null)
                Spacer(Modifier.width(16.dp))
                Text(stringResource(R.string.calendar_page_server_colour), style = MaterialTheme.typography.bodyLarge)
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (color in CalendarColor.choices) {
                Box(
                    Modifier
                        .size(48.dp)
                        .clickable(enabled = enabled) { onPick(color) }
                        .testTag(CalendarsTags.swatch(color)),
                    contentAlignment = Alignment.Center,
                ) { Swatch(color, color.equals(selected, ignoreCase = true)) }
            }
        }
    }
}

@Composable
private fun Swatch(
    color: String,
    ticked: Boolean,
) {
    Box(
        Modifier.size(40.dp).background(Color(CalendarColor.argb(color)), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (ticked) Icon(Icons.Default.Check, contentDescription = null, tint = Color.White)
    }
}

@Composable
private fun ReminderChoice(
    page: CalendarPageModel,
    enabled: Boolean,
    onPick: (CalendarPageModel.DefaultReminder) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .clickable(enabled = enabled) { open = true }
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .testTag(CalendarsTags.DEFAULT_REMINDER),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.calendar_page_default_reminder),
                    style = MaterialTheme.typography.bodyLarge,
                )
                page.defaultReminderLine?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Text(page.defaultReminderValue, color = MaterialTheme.colorScheme.primary)
            Icon(Icons.Default.ArrowDropDown, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            for ((value, title) in page.defaultReminderOptions) {
                DropdownMenuItem(
                    text = { Text(title) },
                    trailingIcon = {
                        if (value ==
                            page.defaultReminder
                        ) {
                            Icon(Icons.Default.Check, contentDescription = null)
                        }
                    },
                    onClick = {
                        open = false
                        if (value != page.defaultReminder) onPick(value)
                    },
                )
            }
        }
    }
}

/** The calendars taken out of the list, each with the switch that brings it back. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CalendarsNotShownScreen(
    rows: List<CalendarsSheet.Row>,
    saving: Set<String>,
    onEnabled: (String, Boolean) -> Unit,
    onBack: () -> Unit,
    snackbar: SnackbarHostState = remember { SnackbarHostState() },
) {
    Scaffold(
        modifier = Modifier.testTag(CalendarsTags.NOT_SHOWN),
        snackbarHost = { SnackbarHost(snackbar, Modifier.navigationBarsPadding()) },
        topBar = { BackBar(stringResource(R.string.calendars_not_shown_title), onBack) },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding(),
        ) {
            for (row in rows) {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(12.dp).background(Color(CalendarColor.argb(row.color)), CircleShape))
                    Spacer(Modifier.width(16.dp))
                    Text(row.name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    Switch(
                        checked = false,
                        enabled = row.id !in saving,
                        onCheckedChange = { onEnabled(row.id, it) },
                        modifier = Modifier.testTag(CalendarsTags.enabled(row.id)),
                    )
                }
            }
            Footnote(stringResource(R.string.calendars_not_shown_line))
        }
    }
}

/**
 * New calendar: its name, the server it is made on (when there are several), its colour; Add filled at the bottom,
 * above the keyboard. A refusal keeps the form and what was typed, with the server's reason over the button.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NewCalendarScreen(
    servers: List<Pair<String, String>>,
    saving: Boolean,
    failure: String?,
    onAdd: (name: String, serverId: String, color: String?) -> Unit,
    onClose: () -> Unit,
) {
    var name by rememberSaveable { mutableStateOf("") }
    var server by rememberSaveable { mutableStateOf(servers.firstOrNull()?.first) }
    var color by rememberSaveable { mutableStateOf<String?>(null) }
    Scaffold(
        modifier = Modifier.testTag(CalendarsTags.NEW),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.calendars_new)) },
                navigationIcon = {
                    IconButton(onClick = onClose) {
                        Icon(Icons.Default.Close, contentDescription = stringResource(R.string.calendar_reply_cancel))
                    }
                },
            )
        },
        bottomBar = {
            Column(
                Modifier
                    .fillMaxWidth()
                    .imePadding()
                    .navigationBarsPadding()
                    .padding(16.dp),
            ) {
                failure?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(bottom = 8.dp).testTag(CalendarsTags.NEW_FAILURE),
                    )
                }
                Button(
                    onClick = { server?.let { onAdd(name, it, color) } },
                    enabled = !saving && server != null && name.isNotBlank(),
                    modifier = Modifier.fillMaxWidth().testTag(CalendarsTags.NEW_ADD),
                ) { Text(stringResource(R.string.calendars_new_add)) }
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())) {
            Header(stringResource(R.string.calendar_page_name))
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).testTag(CalendarsTags.NEW_NAME),
            )
            if (servers.size > 1) {
                Header(stringResource(R.string.calendars_new_server))
                for ((id, title) in servers) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clickable { server = id }
                            .padding(horizontal = 16.dp)
                            .testTag(CalendarsTags.server(id)),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = server == id, onClick = null)
                        Spacer(Modifier.width(12.dp))
                        Text(title, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
            Header(stringResource(R.string.calendar_page_colour))
            Palette(null, color, enabled = true) { color = it }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BackBar(
    title: String,
    onBack: () -> Unit,
) {
    TopAppBar(
        title = { Text(title) },
        navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
            }
        },
    )
}

@Composable
private fun Header(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 6.dp),
    )
}

@Composable
private fun Footnote(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
    )
}

@Composable
private fun SwitchLine(
    title: String,
    line: String,
    on: Boolean,
    enabled: Boolean,
    tag: String,
    onChange: (Boolean) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(line, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = on, enabled = enabled, onCheckedChange = onChange, modifier = Modifier.testTag(tag))
    }
}

@Composable
private fun LinkRow(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector?,
    tag: String,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        icon?.let {
            Icon(it, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(16.dp))
        }
        Text(
            title,
            style = MaterialTheme.typography.bodyLarge,
            color = if (icon != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
    }
}
