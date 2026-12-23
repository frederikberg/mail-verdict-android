package com.frederikberg.mailverdict.calendar

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import com.frederikberg.mailverdict.AppGraph
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.kit.calendar.ApiCalendarBackend
import com.frederikberg.mailverdict.kit.calendar.CalendarClock
import com.frederikberg.mailverdict.kit.calendar.EventKey
import com.frederikberg.mailverdict.kit.calendar.EventPage
import com.frederikberg.mailverdict.kit.calendar.EventPageStore
import com.frederikberg.mailverdict.kit.calendar.ReminderObstacle
import com.frederikberg.mailverdict.kit.session.Connection
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId

/** Where the page hands the person on to. */
class EventPageNavigation(
    val onBack: () -> Unit,
    /** The List, on [LocalDate]. */
    val onShowInCalendar: (LocalDate) -> Unit,
    val onOpenPerson: (email: String, name: String?) -> Unit,
    /** A new mail to these addresses, with this subject. */
    val onMail: (to: List<String>, subject: String?) -> Unit,
    val onOpenMessage: (messageId: String) -> Unit,
)

/**
 * The event page for [key], wired to the calendar kept for [connection]. [reminderObstacle] is what the
 * phone's own reminder check answers; the check comes with reminder notifications, so until then
 * nothing is said.
 */
@Composable
fun EventPageRoute(
    graph: AppGraph,
    connection: Connection,
    key: EventKey,
    navigation: EventPageNavigation,
    reminderObstacle: ReminderObstacle? = null,
) {
    val calendar = remember(connection) { graph.calendarStore(connection) }
    val scope = rememberCoroutineScope()
    val zone = remember { ZoneId.systemDefault() }
    val store =
        remember(key) {
            EventPageStore(key, calendar, ApiCalendarBackend(connection.api), scope, { zone }) {
                graph.calendarClock().toEpochMilli()
            }
        }
    LaunchedEffect(store) {
        // Opened without the List before it (the back stack restored after the process ended): the copy first.
        if (calendar.state.value.calendars == null) calendar.open()
        store.follow()
    }
    val phase by store.phase.collectAsState(EventPageStore.Phase.Loading)
    val now = rememberNow(graph.calendarClock)
    val context = LocalContext.current
    val clock24 =
        android.text.format.DateFormat
            .is24HourFormat(context)
    val clock = remember(zone, clock24) { CalendarClock(zone, clock24) }
    val view =
        when (val current = phase) {
            EventPageStore.Phase.Loading -> EventPageView.Loading
            EventPageStore.Phase.Deleted -> EventPageView.Deleted
            is EventPageStore.Phase.Unavailable -> EventPageView.Unavailable(current.failure)
            is EventPageStore.Phase.Shown ->
                EventPageView.Shown(
                    EventPage.build(current.input(now, clock, reminderObstacle)),
                )
        }
    val clipboard = LocalClipboardManager.current
    val noApp = stringResource(R.string.calendar_event_no_app)
    var discarding by rememberSaveable { mutableStateOf<String?>(null) }

    fun open(uri: String) {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(uri)))
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(context, noApp, Toast.LENGTH_SHORT).show()
        }
    }

    EventPageScreen(
        view,
        EventPageCallbacks(
            onBack = navigation.onBack,
            onAction = { action ->
                when (action) {
                    is EventPage.Action.Join -> open(action.url)
                    is EventPage.Action.OpenLink -> open(action.url)
                    is EventPage.Action.Directions -> open(action.mapsUri)
                    is EventPage.Action.MailGuests -> navigation.onMail(action.addresses, action.subject)
                    is EventPage.Action.SourceMail -> navigation.onOpenMessage(action.messageId)
                }
            },
            onOpenPlace = { open(it.mapsUri) },
            onCopyPlace = { place ->
                clipboard.setText(AnnotatedString(listOfNotNull(place.title, place.detail).joinToString(", ")))
            },
            onOpenPerson = { navigation.onOpenPerson(it.email, it.shownName) },
            onOpenNotesLink = { url ->
                if (url.startsWith(
                        "mailto:",
                    )
                ) {
                    navigation.onMail(listOf(url.removePrefix("mailto:")), null)
                } else {
                    open(url)
                }
            },
            onStatusAction = { action ->
                when (action) {
                    is EventPage.StatusAction.DiscardQueued -> discarding = action.uid
                    EventPage.StatusAction.ShowDeclined -> store.showDeclined()
                }
            },
            onMenu = { kind ->
                val page = (view as? EventPageView.Shown)?.page
                when (kind) {
                    EventPage.MenuEntry.Kind.ShowInCalendar -> page?.let { navigation.onShowInCalendar(it.firstDay) }
                    EventPage.MenuEntry.Kind.ShareAsText ->
                        page?.let {
                            val send =
                                Intent(
                                    Intent.ACTION_SEND,
                                ).setType("text/plain").putExtra(Intent.EXTRA_TEXT, it.shareText)
                            context.startActivity(Intent.createChooser(send, null))
                        }
                    // Listed disabled until their actions exist.
                    else -> Unit
                }
            },
            onTurnOnNotifications = {
                val settings =
                    Intent(
                        Settings.ACTION_APP_NOTIFICATION_SETTINGS,
                    ).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                try {
                    context.startActivity(settings)
                } catch (e: ActivityNotFoundException) {
                    Toast.makeText(context, noApp, Toast.LENGTH_SHORT).show()
                }
            },
            onRetry = { scope.launch { store.refresh() } },
        ),
    )

    discarding?.let { uid ->
        AlertDialog(
            onDismissRequest = { discarding = null },
            title = { Text(stringResource(R.string.calendar_event_discard_title)) },
            text = { Text(stringResource(R.string.calendar_event_discard_body)) },
            confirmButton = {
                TextButton(onClick = {
                    discarding = null
                    scope.launch {
                        store.discardQueued(uid)
                        navigation.onBack()
                    }
                }) { Text(stringResource(R.string.calendar_event_discard)) }
            },
            dismissButton = {
                TextButton(onClick = { discarding = null }) { Text(stringResource(R.string.calendar_event_keep)) }
            },
        )
    }
}
