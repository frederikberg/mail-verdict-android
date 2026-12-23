package com.frederikberg.mailverdict.calendar

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.MailOutline
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.ui.graphics.vector.ImageVector
import com.frederikberg.mailverdict.AppGraph
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.contract.InvitationItemOut
import com.frederikberg.mailverdict.kit.calendar.ApiInvitationsBackend
import com.frederikberg.mailverdict.kit.calendar.EventKey
import com.frederikberg.mailverdict.kit.calendar.EventOwnSideStore
import com.frederikberg.mailverdict.kit.calendar.EventPageStore
import com.frederikberg.mailverdict.kit.calendar.FileInvitationsCopy
import com.frederikberg.mailverdict.kit.calendar.FixtureInvitations
import com.frederikberg.mailverdict.kit.calendar.InvitationAnswering
import com.frederikberg.mailverdict.kit.calendar.InvitationsBackend
import com.frederikberg.mailverdict.kit.calendar.InvitationsStore
import com.frederikberg.mailverdict.kit.calendar.NoInvitationsCopy
import com.frederikberg.mailverdict.kit.calendar.Reply
import com.frederikberg.mailverdict.kit.session.Connection
import com.frederikberg.mailverdict.maillist.serverDirectory
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.time.ZoneId

/** The screens the calendar's "..." menu opens beside Refresh; one left null is not built, and its entry is left out. */
class CalendarMenuActions(
    val onCalendars: (() -> Unit)? = null,
    val onInvitations: (() -> Unit)? = null,
    val onSearch: (() -> Unit)? = null,
    val onSettings: (() -> Unit)? = null,
) {
    /** In the design's order: Calendars, Invitations, Search, Calendar settings. */
    fun entries(): List<Triple<Int, ImageVector, () -> Unit>> =
        listOfNotNull(
            onCalendars?.let { Triple(R.string.calendar_menu_calendars, Icons.Default.DateRange, it) },
            onInvitations?.let { Triple(R.string.calendar_menu_invitations, Icons.Default.MailOutline, it) },
            onSearch?.let { Triple(R.string.calendar_menu_search, Icons.Default.Search, it) },
            onSettings?.let { Triple(R.string.calendar_menu_settings, Icons.Default.Settings, it) },
        )
}

/** Where the invitations list reads and writes: the server, or a fixture run's memory over the canned list. */
fun AppGraph.invitationsBackend(connection: Connection): InvitationsBackend =
    connectionStores.get(connection, InvitationsBackend::class) {
        val api = ApiInvitationsBackend(connection.api)
        if (fixtureMode) FixtureInvitations(api) else api
    }

/**
 * The invitations list of [connection], kept beside the calendar's copy (nothing in a fixture run). Its count is
 * the calendar's line and the tab's badge.
 */
fun AppGraph.invitationsStore(connection: Connection): InvitationsStore =
    connectionStores.get(connection, InvitationsStore::class) { scope ->
        val calendar = calendarStore(connection)
        InvitationsStore(
            invitationsBackend(connection),
            if (fixtureMode) {
                NoInvitationsCopy
            } else {
                FileInvitationsCopy(
                    File(calendarRoot, serverDirectory(connection.serverUrl)),
                )
            },
            scope,
            countChanged = calendar::takeInvitationCount,
            clockMs = { calendarClock().toEpochMilli() },
        ).also { it.follow(connection.liveEventHub.events, connection.reachability) }
    }

/**
 * The answer started from a row of the invitations list, the connection's: the confirmation it opens and an answer
 * on its way outlive a rotation and the list's screen, as on an event's page.
 */
class InvitationAnswers(
    private val graph: AppGraph,
    private val connection: Connection,
) {
    private val _answering = MutableStateFlow<InvitationAnswering?>(null)

    /** The answer being given; null while none is. */
    val answering: StateFlow<InvitationAnswering?> = _answering.asStateFlow()

    private val editing get() = graph.calendarEditing(connection)
    private val invitations get() = graph.invitationsStore(connection)

    /**
     * Accept, Tentative or Decline on [item]: its event read, then the reply confirmation, or the answer at once for
     * an event nobody organizes. Why nothing could be answered is said as the list's message.
     */
    fun start(
        item: InvitationItemOut,
        reply: Reply,
    ) {
        if (_answering.value != null) return
        val objectId = item.objectId ?: return
        val key = EventKey(objectId.lowercase(), item.recurrenceId)
        val calendar = graph.calendarStore(connection)
        val session =
            editing.page("invitation:${item.item}") { scope ->
                val page =
                    EventPageStore(key, calendar, graph.calendarBackend(connection), scope, ZoneId::systemDefault) {
                        graph.calendarClock().toEpochMilli()
                    }
                CalendarEditing.PageSession(
                    page,
                    EventOwnSideStore(
                        page,
                        calendar,
                        graph.calendarWrites(connection),
                        invitationMail(graph, connection),
                        now = graph.calendarClock,
                        clock = editing.clock,
                    ),
                )
            }
        val answering = InvitationAnswering(item, session.page, session.ownSide)
        _answering.value = answering
        editing.launchWrite {
            if (calendar.state.value.calendars == null) calendar.open()
            val reason = answering.start(reply)
            if (reason != null) {
                finish(answering)
                invitations.launch { InvitationsStore.Change(reason, failed = true) }
            } else if (answering.ownSide.state.value.asking == null) {
                // Answered at once: nobody organizes the event, so there was nobody to ask about.
                answered(answering)
            }
        }
    }

    /** The confirmation's Send reply, or its "without telling the organizer": the row leaves once the server took it. */
    fun confirm(
        answering: InvitationAnswering,
        send: suspend (EventOwnSideStore) -> Boolean,
    ) {
        editing.launchWrite { if (send(answering.ownSide)) answered(answering) }
    }

    /** The confirmation closed without an answer. */
    fun cancel(answering: InvitationAnswering) {
        answering.ownSide.cancel()
        if (!answering.ownSide.state.value.answering) finish(answering)
    }

    private suspend fun answered(answering: InvitationAnswering) {
        finish(answering)
        (graph.invitationsBackend(connection) as? FixtureInvitations)?.answered(answering.item.objectId.orEmpty())
        val status = answering.ownSide.status()?.text
        invitations.launch {
            answered(answering.item.item)
            InvitationsStore.Change(status ?: ANSWERED, failed = false)
        }
    }

    private fun finish(answering: InvitationAnswering) {
        _answering.compareAndSet(answering, null)
        editing.releasePage("invitation:${answering.item.item}")
    }

    private companion object {
        const val ANSWERED = "Answered."
    }
}

fun AppGraph.invitationAnswers(connection: Connection): InvitationAnswers =
    connectionStores.get(connection, InvitationAnswers::class) { InvitationAnswers(this, connection) }
