package com.frederikberg.mailverdict.assistant

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.contract.Chip
import com.frederikberg.mailverdict.contract.ContactResponse
import com.frederikberg.mailverdict.contract.EventInstanceOut
import com.frederikberg.mailverdict.contract.ItemDetails
import com.frederikberg.mailverdict.kit.format.MailFormat
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

object AssistantSheetTags {
    const val SHEET = "assistant-sheet"
    const val LINK_OPEN = "assistant-link-open"
}

/** What a sheet over the chat shows; the chat stays where it was underneath. */
sealed interface AssistantSheet {
    /** An event drawn from its chip at once, and from `GET /calendar/events/{id}` once [event] is read. */
    data class Event(
        val chip: Chip,
        val event: EventInstanceOut? = null,
        val error: String? = null,
    ) : AssistantSheet

    /** A contact read from the server; [contact] and [error] are both null while it loads. */
    data class Contact(
        val contactId: String,
        val contact: ContactResponse? = null,
        val error: String? = null,
    ) : AssistantSheet

    data class Details(
        val itemId: String,
        val details: ItemDetails? = null,
        val error: String? = null,
    ) : AssistantSheet
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AssistantSheetView(
    sheet: AssistantSheet,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss, modifier = Modifier.testTag(AssistantSheetTags.SHEET)) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            when (sheet) {
                is AssistantSheet.Event -> EventSheet(sheet)
                is AssistantSheet.Contact -> ContactSheet(sheet)
                is AssistantSheet.Details -> DetailsSheet(sheet)
            }
        }
    }
}

private val eventTime = DateTimeFormatter.ofPattern("EEE d MMM, HH:mm", Locale.ENGLISH)
private val eventDay = DateTimeFormatter.ofPattern("EEE d MMM yyyy", Locale.ENGLISH)
private val eventClock = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH)

/** The event as its chip carries it, then its place, organizer and description once read. */
@Composable
private fun EventSheet(sheet: AssistantSheet.Event) {
    val chip = sheet.chip
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        chip.color?.let(::parseColor)?.let { Box(Modifier.size(12.dp).background(it, CircleShape)) }
        Text(chip.label, style = MaterialTheme.typography.titleLarge)
    }
    val zone = ZoneId.systemDefault()
    val start = MailFormat.parseInstant(chip.startsAt)?.atZone(zone)
    val end = MailFormat.parseInstant(chip.endsAt)?.atZone(zone)
    val time =
        when {
            start == null -> null
            chip.allDay == true -> eventDay.format(start) + " · " + stringResource(R.string.assistant_event_all_day)
            end != null && end.toLocalDate() == start.toLocalDate() ->
                eventTime.format(start) + "–" +
                    eventClock.format(end)
            end != null -> eventTime.format(start) + " – " + eventTime.format(end)
            else -> eventTime.format(start)
        }
    time?.let { Text(it, style = MaterialTheme.typography.bodyLarge) }
    chip.detail?.let {
        Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    val event = sheet.event
    when {
        sheet.error != null ->
            Text(stringResource(R.string.assistant_sheet_error, sheet.error), color = MaterialTheme.colorScheme.error)
        event == null -> CircularProgressIndicator()
        else -> {
            event.location?.takeIf { it.isNotBlank() }?.let { Line(null, it) }
            event.organizer?.let { Line(stringResource(R.string.assistant_event_organizer), it.cn ?: it.email) }
            if (event.attendees.isNotEmpty()) {
                Line(
                    stringResource(R.string.assistant_event_attendees),
                    event.attendees.joinToString(", ") { it.cn ?: it.email },
                )
            }
            event.description?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
        }
    }
}

private fun parseColor(hex: String): Color? =
    hex
        .removePrefix("#")
        .takeIf { it.length == 6 }
        ?.toLongOrNull(16)
        ?.let { Color(0xFF000000 or it) }

@Composable
private fun ContactSheet(sheet: AssistantSheet.Contact) {
    val contact = sheet.contact
    when {
        sheet.error != null ->
            Text(stringResource(R.string.assistant_sheet_error, sheet.error), color = MaterialTheme.colorScheme.error)
        contact == null -> CircularProgressIndicator()
        else -> {
            Text(contact.summary, style = MaterialTheme.typography.titleLarge)
            listOfNotNull(contact.title, contact.organization).takeIf { it.isNotEmpty() }?.let {
                Text(it.joinToString(", "), style = MaterialTheme.typography.bodyMedium)
            }
            contact.emails.forEach { Line(it.type, it.email) }
            contact.phones.forEach { Line(it.type, it.number) }
            contact.addresses.forEach { Line(it.label, it.text) }
            contact.urls.forEach { Line(null, it) }
            contact.birthday?.let { Text(stringResource(R.string.assistant_contact_birthday, it)) }
            contact.notes?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            Text(
                stringResource(R.string.assistant_contact_book, contact.addressbookName),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun Line(
    label: String?,
    value: String,
) {
    Column {
        label?.let {
            Text(
                it,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(value, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun DetailsSheet(sheet: AssistantSheet.Details) {
    Text(stringResource(R.string.assistant_details_title), style = MaterialTheme.typography.titleMedium)
    val details = sheet.details
    when {
        sheet.error != null ->
            Text(
                stringResource(R.string.assistant_sheet_error, sheet.error),
                color = MaterialTheme.colorScheme.error,
            )
        details == null -> CircularProgressIndicator()
        else -> {
            details.model?.let { Text(stringResource(R.string.assistant_details_model, it)) }
            if (details.inputTokens != null || details.outputTokens != null) {
                Text(
                    stringResource(
                        R.string.assistant_details_tokens,
                        details.inputTokens ?: 0,
                        details.outputTokens ?: 0,
                    ),
                )
            }
            if (details.calls.isEmpty()) Text(stringResource(R.string.assistant_details_none))
            details.calls.forEach { call ->
                HorizontalDivider()
                Text(
                    listOfNotNull(call.tool, call.durationMs?.let { "$it ms" }).joinToString(" · ") +
                        if (call.isError) " · " + stringResource(R.string.assistant_details_error) else "",
                    style = MaterialTheme.typography.labelLarge,
                    color = if (call.isError) MaterialTheme.colorScheme.error else Color.Unspecified,
                )
                Text(
                    call.arguments.toString(),
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                )
                Text(call.result, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
            }
        }
    }
}

/** A web address is shown in full before anything opens it. */
@Composable
fun LinkConfirmDialog(
    url: String,
    onOpen: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.assistant_link_title)) },
        text = { Text(url, style = MaterialTheme.typography.bodyMedium) },
        confirmButton = {
            TextButton(onClick = onOpen, modifier = Modifier.testTag(AssistantSheetTags.LINK_OPEN)) {
                Text(stringResource(R.string.assistant_link_open))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.assistant_cancel)) } },
    )
}
