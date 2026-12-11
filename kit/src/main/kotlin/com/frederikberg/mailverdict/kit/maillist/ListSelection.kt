package com.frederikberg.mailverdict.kit.maillist

import com.frederikberg.mailverdict.contract.BulkActionKind
import com.frederikberg.mailverdict.contract.BulkActionRequest
import com.frederikberg.mailverdict.contract.BulkActionScope
import com.frederikberg.mailverdict.contract.BulkScopeFilter
import com.frederikberg.mailverdict.contract.MessageSummary
import com.frederikberg.mailverdict.kit.actions.TriageAction
import com.frederikberg.mailverdict.kit.format.MailFormat

/**
 * "Everything in this folder" (or everything unread there) as of [snapshotAt], minted by the server
 * together with its [count], so the count shown and the set acted on are one snapshot: mail mirrored
 * after it is outside the selection however it later reads.
 */
data class SelectionPredicate(
    val accountId: String,
    val folderId: String,
    val filter: BulkScopeFilter,
    val snapshotAt: String,
    val count: Int,
) {
    private val snapshot by lazy { MailFormat.parseInstant(snapshotAt) }

    /** Whether the server counted [row] in the snapshot. */
    fun matches(row: MessageSummary): Boolean {
        if (row.folderId != folderId) return false
        if (filter == BulkScopeFilter.Unread && row.isSeen) return false
        val taken = snapshot ?: return false
        val mirrored = MailFormat.parseInstant(row.mirroredAt) ?: return false
        return !mirrored.isAfter(taken)
    }
}

/**
 * What is ticked in a list. Without a predicate [included] is the whole selection. With one a row it
 * matches is selected unless it is in [excluded], and a row outside it (mail that arrived after the
 * snapshot) only if it is in [included]. Membership is derived per row, so rows scrolling in and out
 * of the loaded window never lose anything; the loaded window is not what "all" means.
 */
class ListSelection private constructor(
    val predicate: SelectionPredicate?,
    private val included: Set<String>,
    private val excluded: Set<String>,
) {
    /** Selected messages: the predicate's count less those unticked, plus those ticked outside it. */
    val count: Int get() = predicate?.let { it.count - excluded.size + included.size } ?: included.size

    fun isSelected(row: MessageSummary): Boolean =
        when {
            predicate == null -> row.id in included
            predicate.matches(row) -> row.id !in excluded
            else -> row.id in included
        }

    /** A tap on [row]: ticked becomes unticked and the other way round, in whichever way this selection expresses it. */
    fun toggled(row: MessageSummary): ListSelection {
        val selected = isSelected(row)
        return if (predicate != null && predicate.matches(row)) {
            ListSelection(predicate, included, if (selected) excluded + row.id else excluded - row.id)
        } else {
            ListSelection(predicate, if (selected) included - row.id else included + row.id, excluded)
        }
    }

    /** The ids of the loaded [rows] that are selected; an explicit selection answers with all its ids, loaded or not. */
    fun selectedAmong(rows: List<MessageSummary>): Set<String> =
        if (predicate == null) {
            included
        } else {
            rows.filter { isSelected(it) }.mapTo(LinkedHashSet()) { it.id }
        }

    /**
     * The one request that applies [action] to the whole selection, resolved by the server. Null for an
     * explicit selection, which goes through the action queue. [confirmCount] repeats the count the
     * person agreed to, and the server refuses when it resolves differently; [confirmGlacier] is the
     * confirmation a permanent delete of a message already in the glacier needs.
     */
    fun bulkRequest(
        action: TriageAction,
        targetFolderId: String?,
        confirmCount: Boolean,
        confirmGlacier: Boolean,
    ): BulkActionRequest? {
        val predicate = predicate ?: return null
        return BulkActionRequest(
            action = BulkActionKind(action.raw),
            ids = included.sorted().ifEmpty { null },
            scope = BulkActionScope(predicate.folderId, predicate.snapshotAt, predicate.filter, excluded.sorted()),
            targetFolderId = targetFolderId,
            confirmMessageCount = if (confirmCount) count else null,
            confirm = confirmGlacier,
        )
    }

    companion object {
        val Empty = ListSelection(null, emptySet(), emptySet())

        fun explicit(ids: Set<String>) = ListSelection(null, ids, emptySet())

        fun all(predicate: SelectionPredicate) = ListSelection(predicate, emptySet(), emptySet())

        /** Actions a server-resolved selection asks about first, with the count: there is nothing on the phone to show what they will touch. */
        fun needsConfirmation(action: TriageAction): Boolean =
            action == TriageAction.Move ||
                action == TriageAction.Trash ||
                action == TriageAction.Spam ||
                action == TriageAction.Expunge
    }
}
