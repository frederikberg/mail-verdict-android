package com.frederikberg.mailverdict.kit.calendar

import com.frederikberg.mailverdict.contract.ImportInvitationRequest
import com.frederikberg.mailverdict.contract.InvitationItemOut
import com.frederikberg.mailverdict.contract.InvitationListResponse
import com.frederikberg.mailverdict.contract.InvitationMethod
import com.frederikberg.mailverdict.contract.InvitationResponse
import com.frederikberg.mailverdict.contract.InvitationStatus
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * A fixture run's invitations: the canned list read once through [canned], then "Not now", its Undo, an answer
 * and a filing kept in memory, so the list after a change shows it.
 */
class FixtureInvitations(
    private val canned: InvitationsBackend,
) : InvitationsBackend {
    private val lock = Mutex()
    private var items: List<InvitationItemOut>? = null

    private suspend fun items(): List<InvitationItemOut> = items ?: canned.invitations().items.also { items = it }

    private fun count(items: List<InvitationItemOut>) = items.count { !it.setAside && !it.fromSpam }

    override suspend fun invitations(): InvitationListResponse =
        lock.withLock {
            val items = items()
            InvitationListResponse(items, count(items))
        }

    override suspend fun setAside(
        items: List<String>,
        setAside: Boolean,
    ): Int =
        lock.withLock {
            val changed = items().map { if (it.item in items) it.copy(setAside = setAside) else it }
            this.items = changed
            count(changed)
        }

    override suspend fun import(
        messageId: String,
        request: ImportInvitationRequest,
    ): InvitationResponse =
        lock.withLock {
            val item = items().first { it.messageId == messageId }
            items = items().filterNot { it.messageId == messageId }
            InvitationResponse(
                messageId = messageId,
                method = InvitationMethod(item.method ?: InvitationMethod.Request.raw),
                status = InvitationStatus.Imported,
                uid = item.uid,
                summary = item.summary,
                dtstart = item.start,
                dtend = item.end,
                allDay = item.allDay,
                organizer = item.organizer,
                sequence = 1,
                calendarId = request.calendarId ?: item.calendarId,
                objectId = item.objectId,
                fromAddr = item.fromAddr,
            )
        }

    /** An answer given in a fixture run: what waits for it leaves the list, as the server's next list would say. */
    suspend fun answered(objectId: String) {
        lock.withLock { items = items().filterNot { it.objectId.equals(objectId, ignoreCase = true) } }
    }
}
