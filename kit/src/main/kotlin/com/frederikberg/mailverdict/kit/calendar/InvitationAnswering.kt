package com.frederikberg.mailverdict.kit.calendar

import com.frederikberg.mailverdict.contract.InvitationItemOut
import kotlinx.coroutines.flow.first

/**
 * Accept, Tentative or Decline pressed on a row of the invitations list: the answering an event's page does
 * ([EventOwnSideStore], its reply confirmation and its rules), started for the event the row names without opening
 * its page. A series answers as a whole first, as the row stands for the series; the confirmation's own switch can
 * narrow it to the occurrence. The iPhone kit's `MVInvitationAnswering`.
 */
class InvitationAnswering(
    val item: InvitationItemOut,
    /** The answer pressed on the row; the confirmation starts from it. */
    val reply: Reply,
    val page: EventPageStore,
    val ownSide: EventOwnSideStore,
) {
    /**
     * Reads the event and its calendar's address, then opens the reply confirmation (or answers at once when nobody
     * organizes the event). Returns why nothing could be answered, if so.
     */
    suspend fun start(): String? {
        page.refresh()
        if (page.phase.first() == EventPageStore.Phase.Deleted) {
            return "“${EventPage.title(item.summary)}” is no longer in your calendars."
        }
        if (!ownSide.canAnswer) return if (ownSide.isOffline) NEEDS_CONNECTION else CANNOT_ANSWER
        ownSide.readMailState()
        return ownSide.answer(reply, wholeSeries = item.rrule != null)
    }

    companion object {
        const val NEEDS_CONNECTION = "Answering needs a connection. Nothing was sent."
        const val CANNOT_ANSWER = "Nothing was sent: this event cannot be answered from this phone."
    }
}
