package com.frederikberg.mailverdict.kit.reader

import com.frederikberg.mailverdict.contract.BodyAppearance
import com.frederikberg.mailverdict.kit.calendar.ApiInvitationBackend
import com.frederikberg.mailverdict.kit.live.LiveInvalidation
import com.frederikberg.mailverdict.kit.maillist.MailArea
import com.frederikberg.mailverdict.kit.session.Connection
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * The reader's stores for one connection: one [ReaderStore] per message a page shows, wired to the
 * connection's action queue so marking read, archiving and moving go out, and the invitation cards,
 * which read again whenever the calendar side changes. Every body is asked for in [appearance], the form
 * the device's web view can draw.
 */
class ReaderArea(
    private val connection: Connection,
    private val mail: MailArea,
    private val scope: CoroutineScope,
    val schemes: SchemeChoices,
    val appearance: BodyAppearance,
) {
    private val stores = HashMap<String, ReaderStore>()
    private val invitations = ApiInvitationBackend(connection.api)

    init {
        scope.launch {
            connection.liveEventHub.events.collect { batch ->
                val calendarMoved =
                    batch.any {
                        when (it.invalidation) {
                            LiveInvalidation.InvitationOrEventChanged,
                            is LiveInvalidation.CalendarObjectChanged,
                            is LiveInvalidation.CalendarsChanged,
                            LiveInvalidation.CalendarLinksChanged,
                            LiveInvalidation.Resync,
                            -> true
                            else -> false
                        }
                    }
                if (calendarMoved) {
                    synchronized(
                        this@ReaderArea,
                    ) { stores.values.toList() }.forEach { it.reloadInvitations() }
                }
            }
        }
    }

    /** The store of the page showing [messageId]; created unsettled, so laying a page out beside the current one marks nothing read. */
    @Synchronized
    fun page(
        messageId: String,
        folderIds: Set<String>,
    ): ReaderStore =
        stores.getOrPut(messageId) {
            ReaderStore(
                messageId,
                folderIds,
                ApiReaderBackend(connection.api, appearance),
                mail.cache,
                actions = mail.actions,
                scope = scope,
                settled = false,
                invitationBackend = invitations,
            )
        }
}
