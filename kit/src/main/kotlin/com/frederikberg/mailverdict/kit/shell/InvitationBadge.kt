package com.frederikberg.mailverdict.kit.shell

import com.frederikberg.mailverdict.kit.live.LiveEvent
import com.frederikberg.mailverdict.kit.live.LiveInvalidation
import com.frederikberg.mailverdict.kit.net.ApiError
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * The Calendar tab's number: the invitation items that wait for the person, as the server counts them. Read
 * when the bar first needs it; `calendar.invitations` carries the new number, and an event change (an answer
 * given in another calendar app reaches MailVerdict only as one) or a resync reads it again. Null until the
 * server has answered once; a failed read keeps the last number.
 */
class InvitationBadge(
    private val read: suspend () -> Int,
    private val scope: CoroutineScope,
) {
    private val _count = MutableStateFlow<Int?>(null)
    val count: StateFlow<Int?> = _count.asStateFlow()
    private var started = false

    @Synchronized
    fun start() {
        if (started) return
        started = true
        refresh()
    }

    fun refresh() {
        scope.launch {
            try {
                _count.value = read()
            } catch (_: ApiError) {
                // The badge keeps what it last knew; the next change or resync asks again.
            }
        }
    }

    fun follow(events: Flow<List<LiveEvent>>) {
        scope.launch {
            events.collect { batch ->
                val invalidations = batch.map { it.invalidation }
                val told = invalidations.filterIsInstance<LiveInvalidation.CalendarInvitationsChanged>().lastOrNull()
                when {
                    told?.count != null -> _count.value = told.count
                    told != null ||
                        invalidations.any {
                            it is LiveInvalidation.CalendarObjectChanged || it == LiveInvalidation.Resync
                        } -> refresh()
                }
            }
        }
    }
}
