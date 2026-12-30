package com.frederikberg.mailverdict.calendar

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.contract.EventReminder
import com.frederikberg.mailverdict.kit.calendar.EventForm
import com.frederikberg.mailverdict.kit.calendar.EventQuestion
import com.frederikberg.mailverdict.kit.calendar.GuestPicker
import com.frederikberg.mailverdict.kit.calendar.ReminderPresets
import java.time.LocalDate
import java.time.ZoneOffset

object EventEditTags {
    const val QUESTION = "event-question"
    const val QUESTION_CONFIRM = "event-question-confirm"
    const val QUESTION_SECOND = "event-question-second"
    const val QUESTION_CANCEL = "event-question-cancel"
    const val QUESTION_MAIL = "event-question-mail"
    const val QUESTION_ALL = "event-question-all"
    const val QUESTION_THIS = "event-question-this"
    const val GUESTS = "event-guests"
    const val GUESTS_FIELD = "event-guests-field"
    const val GUESTS_BACK = "event-guests-back"

    fun guest(email: String) = "event-guest:$email"

    fun suggestion(email: String) = "event-guest-suggestion:$email"
}

private const val LARGE_TEXT = 1.3f

/**
 * The one question before mail goes out or several events change, as a Material dialog: which events, whether
 * the guests are told, and the button that repeats the outcome. It stays while the answer is on its way, and a
 * refusal is said in it with the choice kept.
 */
@Composable
fun EventQuestionDialog(
    question: EventQuestion,
    busy: Boolean,
    failure: String?,
    onAnswer: (mail: Boolean, wholeSeries: Boolean) -> Unit,
    onCancel: () -> Unit,
) {
    var mail by rememberSaveable(question) { mutableStateOf(true) }
    var wholeSeries by rememberSaveable(question) { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = { if (!busy) onCancel() },
        modifier = Modifier.testTag(EventEditTags.QUESTION),
        title = { Text(question.title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                question.change?.let { Text(it, style = MaterialTheme.typography.bodyLarge) }
                // At large text the switch comes first: below the fold, guests would be mailed by a switch nobody saw.
                val large = LocalDensity.current.fontScale > LARGE_TEXT
                val mailSwitch: @Composable () -> Unit = {
                    val part = question.mail
                    if (part != null && question.kind != EventQuestion.Kind.SendInvitations) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(part.switchTitle, style = MaterialTheme.typography.bodyLarge)
                                for (line in part.lines) Text(line, style = MaterialTheme.typography.bodySmall)
                                part.detail?.let {
                                    Text(
                                        it,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            Spacer(Modifier.width(12.dp))
                            Switch(mail, { mail = it }, Modifier.testTag(EventEditTags.QUESTION_MAIL), enabled = !busy)
                        }
                    }
                }
                if (large) mailSwitch()
                val choice: @Composable () -> Unit = {
                    question.scope?.let { scope ->
                        Column {
                            ScopeOption(scope.thisLabel, !wholeSeries, EventEditTags.QUESTION_THIS) {
                                wholeSeries = false
                            }
                            ScopeOption(scope.allLabel, wholeSeries, EventEditTags.QUESTION_ALL) { wholeSeries = true }
                        }
                    }
                }
                // On a short window (a phone on its side) the dialog scrolls early: both choices come before the
                // words about the series, so the second is never below the fold, reading as a choice of one.
                val short = LocalConfiguration.current.screenHeightDp < SHORT_WINDOW_DP
                if (short) choice()
                question.message?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                if (!short) choice()
                question.seriesNote?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                if (!large) mailSwitch()
                question.mailNote?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                failure?.let {
                    Text(
                        it,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        },
        confirmButton = {
            Column(horizontalAlignment = Alignment.End) {
                if (question.kind == EventQuestion.Kind.SendInvitations) {
                    // The button that mails people is the filled one, as in every other question.
                    Button(
                        onClick = { onAnswer(true, false) },
                        enabled = !busy,
                        modifier = Modifier.testTag(EventEditTags.QUESTION_CONFIRM),
                    ) {
                        if (busy) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                        }
                        Text(question.confirmTitle(mail = true, wholeSeries = false))
                    }
                    OutlinedButton(
                        onClick = { onAnswer(false, false) },
                        enabled = !busy,
                        modifier = Modifier.testTag(EventEditTags.QUESTION_SECOND),
                    ) { Text(question.confirmTitle(mail = false, wholeSeries = false)) }
                } else {
                    Button(
                        onClick = { onAnswer(mail, wholeSeries) },
                        enabled = !busy,
                        colors =
                            if (question.isDestructive) {
                                ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                            } else {
                                ButtonDefaults.buttonColors()
                            },
                        modifier = Modifier.testTag(EventEditTags.QUESTION_CONFIRM),
                    ) {
                        if (busy) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                        }
                        Text(question.confirmTitle(mail, wholeSeries))
                    }
                }
                TextButton(
                    onClick = onCancel,
                    enabled = !busy,
                    modifier = Modifier.testTag(EventEditTags.QUESTION_CANCEL),
                ) {
                    Text(stringResource(R.string.calendar_cancel))
                }
            }
        },
    )
}

@Composable
private fun ScopeOption(
    label: String,
    selected: Boolean,
    tag: String,
    onSelect: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .selectable(selected, onClick = onSelect, role = Role.RadioButton)
            .heightIn(min = 48.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected, onClick = null)
        Spacer(Modifier.width(12.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }
}

/** The platform's date picker on [day]: OK picks, Cancel and the scrim leave the day as it was. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DayPickerDialog(
    day: LocalDate,
    onPick: (LocalDate) -> Unit,
    onDismiss: () -> Unit,
) {
    val state =
        rememberDatePickerState(initialSelectedDateMillis = day.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                state.selectedDateMillis?.let {
                    onPick(
                        java.time.Instant
                            .ofEpochMilli(it)
                            .atZone(ZoneOffset.UTC)
                            .toLocalDate(),
                    )
                } ?: onDismiss()
            }) { Text(stringResource(R.string.calendar_ok)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.calendar_cancel)) } },
    ) { DatePicker(state) }
}

/**
 * The platform's time picker on [minute], in the phone's clock style. [onAllDay] adds "All day" (the quick
 * sheet's way back from a time), [lengths] the lengths to pick beside it. A length picked here is handed over with
 * OK, as the time is: Cancel leaves both as they were.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TimePickerDialog(
    minute: Int,
    clock24: Boolean,
    onPick: (Int) -> Unit,
    onDismiss: () -> Unit,
    onAllDay: (() -> Unit)? = null,
    lengths: List<Pair<Int, String>> = emptyList(),
    length: Int? = null,
    onLength: (Int) -> Unit = {},
) {
    val state = rememberTimePickerState(minute / 60 % 24, minute % 60, clock24)
    var picked by rememberSaveable { mutableStateOf(length) }
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = {
                    onPick(state.hour * 60 + state.minute)
                    picked?.takeIf { it != length }?.let(onLength)
                },
            ) { Text(stringResource(R.string.calendar_ok)) }
        },
        dismissButton = {
            Row {
                onAllDay?.let { TextButton(onClick = it) { Text(stringResource(R.string.calendar_all_day_switch)) } }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.calendar_cancel)) }
            }
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
                TimePicker(state)
                if (lengths.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for ((minutes, label) in lengths) {
                            FilterChip(
                                selected = picked == minutes,
                                onClick = { picked = minutes },
                                label = { Text(label) },
                            )
                        }
                    }
                }
            }
        },
    )
}

object CustomReminderTags {
    const val PAGE = "custom-reminder"
    const val AMOUNT = "custom-reminder-amount"
    const val TIME = "custom-reminder-time"
    const val WORDS = "custom-reminder-words"
    const val ADD = "custom-reminder-add"

    fun unit(minutes: Int) = "custom-reminder-unit:$minutes"
}

/**
 * A reminder the presets do not have, on a page of the form's own: a number typed with the number keys and a unit
 * before the start, or for an all-day event a number of days before and a time on that day. The reminder it makes
 * is written under the choice, as the form will list it, and Add, filled at the bottom above the keyboard, takes it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomReminderPage(
    allDay: Boolean,
    clock24: Boolean,
    words: (EventReminder) -> String,
    onAdd: (EventReminder) -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    var typed by rememberSaveable { mutableStateOf("1") }
    var unit by rememberSaveable { mutableIntStateOf(60) }
    var minute by rememberSaveable { mutableIntStateOf(9 * 60) }
    var picksTime by rememberSaveable { mutableStateOf(false) }
    val amount = typed.toIntOrNull()?.takeIf { it in 0..MAX_CUSTOM_AMOUNT }
    val reminder =
        amount?.let { if (allDay) ReminderPresets.customAllDay(it, minute) else ReminderPresets.custom(it, unit) }
    val add = { reminder?.let(onAdd) }
    Scaffold(
        modifier = Modifier.testTag(CustomReminderTags.PAGE),
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.calendar_event_back),
                        )
                    }
                },
                title = { Text(stringResource(R.string.calendar_custom_reminder)) },
            )
        },
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 3.dp) {
                Button(
                    onClick = { add() },
                    enabled = reminder != null,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .imePadding()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                            .heightIn(min = 48.dp)
                            .testTag(CustomReminderTags.ADD),
                ) { Text(stringResource(R.string.calendar_custom_reminder_add)) }
            }
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = typed,
                    // Digits only, at most two: as far as a custom reminder counts.
                    onValueChange = { text -> typed = text.filter(Char::isDigit).take(2) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { add() }),
                    textStyle = MaterialTheme.typography.headlineSmall.copy(textAlign = TextAlign.Center),
                    modifier = Modifier.width(96.dp).testTag(CustomReminderTags.AMOUNT),
                )
                if (allDay) {
                    Spacer(Modifier.width(12.dp))
                    Text(
                        stringResource(R.string.calendar_custom_reminder_days),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
            }
            if (allDay) {
                OutlinedButton(
                    onClick = { picksTime = true },
                    modifier = Modifier.testTag(CustomReminderTags.TIME),
                ) {
                    val time =
                        java.time.LocalTime
                            .of(minute / 60, minute % 60)
                            .format(
                                java.time.format.DateTimeFormatter
                                    .ofPattern(if (clock24) "HH:mm" else "h:mm a", java.util.Locale.ENGLISH),
                            )
                    Text(stringResource(R.string.calendar_custom_reminder_at, time))
                }
            } else {
                for ((minutes, label) in customUnitLabels()) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .selectable(selected = unit == minutes, role = Role.RadioButton) { unit = minutes }
                            .testTag(CustomReminderTags.unit(minutes)),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = unit == minutes, onClick = null)
                        Spacer(Modifier.width(12.dp))
                        Text(label, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
            Text(
                reminder?.let(words) ?: stringResource(R.string.calendar_custom_reminder_number),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag(CustomReminderTags.WORDS),
            )
        }
    }
    if (picksTime) {
        TimePickerDialog(minute, clock24, onPick = {
            minute = it
            picksTime = false
        }, onDismiss = { picksTime = false })
    }
}

/** The units a custom reminder of a timed event counts in, with their words. */
@Composable
private fun customUnitLabels(): List<Pair<Int, String>> {
    val words =
        listOf(
            R.string.calendar_custom_reminder_minutes,
            R.string.calendar_custom_reminder_hours,
            R.string.calendar_custom_reminder_days,
            R.string.calendar_custom_reminder_weeks,
        ).map { stringResource(it) }
    return ReminderPresets.customUnits.zip(words)
}

/** As far as a custom reminder counts: the iPhone's form offers the same. */
private const val MAX_CUSTOM_AMOUNT = 99

/** A suggestion under the guest field: a contact's address, or someone from the person's mail. */
data class GuestSuggestion(
    val name: String?,
    val email: String,
    val fromContacts: Boolean,
)

/**
 * Picking an event's guests, in place of the sheet's or the form's own content: every pick and removal reaches
 * the event at once, so Back keeps them; Done (the keyboard's action) adds an address still in the field.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GuestPickerContent(
    picker: GuestPicker,
    state: GuestPicker.State,
    query: String,
    onQuery: (String) -> Unit,
    suggestions: List<GuestSuggestion>,
    from: String?,
    calendarName: String?,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBack)
    Column(modifier.fillMaxWidth().testTag(EventEditTags.GUESTS)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack, modifier = Modifier.testTag(EventEditTags.GUESTS_BACK)) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.calendar_event_back),
                )
            }
            Text(stringResource(R.string.calendar_guests), style = MaterialTheme.typography.titleLarge)
        }
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (guest in state.guests) {
                    InputChip(
                        selected = false,
                        onClick = {},
                        label = { Text(guest.shown, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        trailingIcon = {
                            IconButton(onClick = { picker.remove(guest) }, modifier = Modifier.size(24.dp)) {
                                Icon(
                                    Icons.Default.Close,
                                    contentDescription = stringResource(R.string.calendar_remove_guest, guest.shown),
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        },
                        modifier = Modifier.testTag(EventEditTags.guest(guest.email)),
                    )
                }
            }
            state.removed?.let { removed ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.calendar_guests_removed, removed.guest.shown),
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    TextButton(onClick = picker::undoRemoval) { Text(stringResource(R.string.calendar_undo)) }
                }
            }
            val known = suggestions.map { it.email }
            OutlinedTextField(
                value = query,
                onValueChange = onQuery,
                placeholder = { Text(stringResource(R.string.calendar_guests_search)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (picker.finish(query, known)) onQuery("") }),
                modifier = Modifier.fillMaxWidth().testTag(EventEditTags.GUESTS_FIELD),
            )
            GuestPicker.typedAddress(query, known)?.let { typed ->
                SuggestionRow(
                    GuestSuggestion(null, typed, false),
                    stringResource(R.string.calendar_guests_add_typed, typed),
                ) {
                    picker.add(EventForm.Guest(typed))
                    onQuery("")
                }
            }
            val (contacts, mail) =
                suggestions
                    .filter { s ->
                        state.guests.none { it.id == s.email.lowercase() }
                    }.partition { it.fromContacts }
            if (contacts.isNotEmpty()) SectionTitle(stringResource(R.string.calendar_guests_contacts))
            for (suggestion in contacts) {
                SuggestionRow(suggestion) {
                    picker.add(EventForm.Guest(suggestion.email, suggestion.name)).also { onQuery("") }
                }
            }
            if (mail.isNotEmpty()) SectionTitle(stringResource(R.string.calendar_guests_from_mail))
            for (suggestion in mail) {
                SuggestionRow(suggestion) {
                    picker.add(EventForm.Guest(suggestion.email, suggestion.name)).also { onQuery("") }
                }
            }
            if (from != null && calendarName != null) {
                Text(
                    stringResource(R.string.calendar_guests_from, from, calendarName),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 8.dp),
    )
}

@Composable
private fun SuggestionRow(
    suggestion: GuestSuggestion,
    title: String? = null,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clickable(onClick = onClick)
            .testTag(EventEditTags.suggestion(suggestion.email)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Default.Person, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(16.dp))
        Column {
            Text(title ?: suggestion.name ?: suggestion.email, style = MaterialTheme.typography.bodyLarge)
            if (title == null && suggestion.name != null) {
                Text(
                    suggestion.email,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
    HorizontalDivider()
}
