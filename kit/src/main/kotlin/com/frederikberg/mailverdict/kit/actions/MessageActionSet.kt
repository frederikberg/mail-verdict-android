package com.frederikberg.mailverdict.kit.actions

import com.frederikberg.mailverdict.contract.FolderKind
import com.frederikberg.mailverdict.contract.FolderOrderResponse
import com.frederikberg.mailverdict.contract.MessageDetail
import com.frederikberg.mailverdict.contract.MessageSummary
import com.frederikberg.mailverdict.kit.format.folderDisplayName

/** One action of the menus, the swipes and the reader: the same wording and rules wherever it appears. */
enum class UiAction(
    val title: String,
) {
    Reply("Reply"),
    ReplyAll("Reply all"),
    Forward("Forward"),
    EditDraft("Edit draft"),
    MarkRead("Mark as read"),
    MarkUnread("Mark as unread"),
    Star("Star"),
    Unstar("Unstar"),
    MoveTo("Move to…"),
    MoveToJunk("Move to Junk"),
    NotJunk("Not junk"),
    Archive("Archive"),

    /** Rules the message the way the filter did; its wording is the ruling's, see [ActionGroup.title]. */
    ConfirmVerdict("Same as the verdict"),

    /** Rules the message against the filter; see [ConfirmVerdict]. */
    CorrectVerdict("Against the verdict"),
    Delete("Delete"),
    DeleteForever("Delete forever"),

    /** The same on every mail of the open conversation that lies in the open mail's folder. */
    ArchiveConversation("Archive conversation"),
    MoveConversationTo("Move conversation to…"),
    DeleteConversation("Delete conversation"),
    ;

    val isDestructive: Boolean get() = this == Delete || this == DeleteForever || this == DeleteConversation

    val ofConversation: Boolean
        get() = this == ArchiveConversation || this == MoveConversationTo || this == DeleteConversation

    /** The queue action this sends, or null for the ones that are not a queued mail action. */
    val action: TriageAction?
        get() =
            when (this) {
                MarkRead -> TriageAction.MarkRead
                MarkUnread -> TriageAction.MarkUnread
                Star -> TriageAction.Flag
                Unstar -> TriageAction.Unflag
                Archive, ArchiveConversation -> TriageAction.Archive
                MoveToJunk -> TriageAction.Spam
                NotJunk -> TriageAction.NotSpam
                Delete, DeleteConversation -> TriageAction.Trash
                DeleteForever -> TriageAction.Expunge
                MoveTo, MoveConversationTo -> TriageAction.Move
                ConfirmVerdict, CorrectVerdict, Reply, ReplyAll, Forward, EditDraft -> null
            }

    /** Opens the composer rather than acting on the message. */
    val composes: Boolean get() = this == Reply || this == ReplyAll || this == Forward || this == EditDraft
}

/** What the set needs to decide which actions apply: state only, no identifiers. */
data class ActionContext(
    val isRead: Boolean,
    val isStarred: Boolean,
    val isInTrash: Boolean,
    val isInJunk: Boolean,
    /** In the account's glacier: no longer on the mail server, so the only copy. */
    val isInGlacier: Boolean = false,
    /** The spam filter's verdict, when the message carries one; offered only where one message is shown. */
    val verdictIsSpam: Boolean? = null,
    /** A saved draft: it is edited, not answered. */
    val isDraft: Boolean = false,
    /** Already in the archive, where archiving does nothing. */
    val isInArchive: Boolean = false,
    /** Mails of the open conversation in this mail's folder; past one, each entry says what it acts on. */
    val conversationMails: Int = 1,
)

data class ActionGroup(
    val kind: Kind,
    val actions: List<UiAction>,
    /** For the verdict group: whether the filter called the message spam, which decides what each button rules. */
    val verdictIsSpam: Boolean? = null,
    /** Above one, the group acts on one mail of several, and its entries say so. */
    val conversationMails: Int = 1,
) {
    enum class Kind { Compose, Verdict, State, Destructive, Conversation }

    /** What the group acts on, where that is not the open mail. */
    val header: String? get() = "All $conversationMails mails of this conversation".takeIf { kind == Kind.Conversation }

    /** What [action] reads as in this group. A verdict is ruled in the words "Not spam" and "Spam", whichever the filter said. */
    fun title(action: UiAction): String =
        when {
            verdictIsSpam == null ->
                if (conversationMails > 1) ofOneMail[action] ?: action.title else action.title
            (action == UiAction.ConfirmVerdict) == verdictIsSpam -> "Spam"
            else -> "Not spam"
        }

    private companion object {
        val ofOneMail =
            mapOf(
                UiAction.Archive to "Archive this mail",
                UiAction.MoveTo to "Move this mail to…",
                UiAction.MoveToJunk to "Move this mail to Junk",
                UiAction.Delete to "Delete this mail",
                UiAction.DeleteForever to "Delete this mail forever",
            )
    }
}

/** The one list every surface renders from, so the selection bar, the swipes and the reader's menu never drift into different sets for the same message. */
object MessageActionSet {
    fun groups(context: ActionContext): List<ActionGroup> {
        val groups = mutableListOf<ActionGroup>()
        if (context.verdictIsSpam != null) {
            // Not spam first, as on the iPhone: the filter's call decides which of the two rules which way.
            val notSpamFirst =
                if (context.verdictIsSpam) {
                    listOf(UiAction.CorrectVerdict, UiAction.ConfirmVerdict)
                } else {
                    listOf(UiAction.ConfirmVerdict, UiAction.CorrectVerdict)
                }
            groups += ActionGroup(ActionGroup.Kind.Verdict, notSpamFirst, context.verdictIsSpam)
        }
        val state =
            mutableListOf(
                if (context.isRead) UiAction.MarkUnread else UiAction.MarkRead,
                if (context.isStarred) UiAction.Unstar else UiAction.Star,
                UiAction.MoveTo,
            )
        // A spam ruling on a message already in the glacier is not supported by the server, and a
        // message with a verdict has Not spam / Spam above, which rule it the same way.
        if (!context.isInGlacier &&
            context.verdictIsSpam == null
        ) {
            state += if (context.isInJunk) UiAction.NotJunk else UiAction.MoveToJunk
        }
        if (!context.isInArchive) state += UiAction.Archive
        val mails = context.conversationMails
        groups += ActionGroup(ActionGroup.Kind.State, state, conversationMails = mails)
        groups += ActionGroup(ActionGroup.Kind.Destructive, listOf(destructive(context)), conversationMails = mails)
        if (mails > 1) {
            val whole = mutableListOf(UiAction.MoveConversationTo)
            if (!context.isInArchive) whole.add(0, UiAction.ArchiveConversation)
            // Deleting for good is asked for mail by mail: the server takes no conversation for it.
            if (destructive(context) == UiAction.Delete) whole += UiAction.DeleteConversation
            groups += ActionGroup(ActionGroup.Kind.Conversation, whole, conversationMails = mails)
        }
        return groups
    }

    /** Answering one message: reply, reply all and forward, or for a draft, editing it. Offered only where one message is shown. */
    fun compose(context: ActionContext): ActionGroup =
        ActionGroup(
            ActionGroup.Kind.Compose,
            if (context.isDraft) {
                listOf(
                    UiAction.EditDraft,
                )
            } else {
                listOf(UiAction.Reply, UiAction.ReplyAll, UiAction.Forward)
            },
        )

    /** Everything a surface showing one message offers: answering it first, then [groups]. */
    fun forMessage(context: ActionContext): List<ActionGroup> = listOf(compose(context)) + groups(context)

    /** Delete moves to Trash; in Trash or the glacier it is the only copy and the action is permanent. */
    fun destructive(context: ActionContext): UiAction =
        if (context.isInTrash || context.isInGlacier) UiAction.DeleteForever else UiAction.Delete

    /** The swipes: right archives, left deletes. */
    fun swipeEnd(context: ActionContext): UiAction = UiAction.Archive

    fun swipeStart(context: ActionContext): UiAction = destructive(context)
}

/** Builds the queue's requests from what a screen holds. */
object TriageRequests {
    /**
     * One request per account among [rows]. A row of a grouped list stands for a conversation, so its
     * request expands it ([Delivery.Bulk] with `expandThreads`) and carries the newest `mirrored_at`
     * among the rows, so replies that arrive before a late send are not swept along.
     */
    fun forRows(
        rows: List<MessageSummary>,
        action: UiAction,
        threaded: Boolean,
        targetFolderId: String? = null,
    ): List<IntentRequest> {
        val kind = action.action ?: return emptyList()
        if (kind == TriageAction.Move && targetFolderId == null) return emptyList()
        return rows.groupBy { it.accountId }.map { (accountId, accountRows) ->
            val single = accountRows.size == 1 && !threaded
            IntentRequest(
                accountId = accountId,
                action = kind,
                messageIds = accountRows.map { it.id },
                targetFolderId = targetFolderId.takeIf { kind == TriageAction.Move },
                delivery = if (single) Delivery.Message else Delivery.Bulk(expandThreads = threaded),
                originFolderIds = accountRows.associate { it.id to it.folderId },
                snapshots = accountRows,
                seenThrough = if (threaded) accountRows.mapNotNull { it.mirroredAt }.maxOrNull() else null,
                confirm = kind == TriageAction.Expunge,
            )
        }
    }

    fun forMessage(
        message: MessageDetail,
        action: UiAction,
        targetFolderId: String? = null,
    ): IntentRequest? {
        val kind = action.action ?: return null
        if (kind == TriageAction.Move && targetFolderId == null) return null
        return IntentRequest(
            accountId = message.accountId,
            action = kind,
            messageIds = listOf(message.id),
            targetFolderId = targetFolderId.takeIf { kind == TriageAction.Move },
            originFolderIds = mapOf(message.id to message.folderId),
            confirm = kind == TriageAction.Expunge,
        )
    }

    /**
     * What the Undo offer says; null for the one action that cannot be undone. A move names its target: "Moved to
     * Projects", "3 conversations moved to Junk", and with [subject] "This mail moved to Trash".
     */
    fun undoNotice(
        action: TriageAction,
        count: Int = 1,
        targetName: String? = null,
        subject: String? = null,
        noun: String = "messages",
    ): String? {
        val target =
            when (action) {
                TriageAction.Archive -> "Archive"
                TriageAction.Trash -> "Trash"
                TriageAction.Spam -> "Junk"
                TriageAction.NotSpam -> "Inbox"
                TriageAction.Move -> targetName ?: "another folder"
                else -> null
            }
        if (target != null) {
            val moved = if (count > 1) "$count $noun" else subject
            return if (moved == null) "Moved to $target" else "$moved moved to $target"
        }
        val base =
            when (action) {
                TriageAction.MarkRead -> "Marked as read"
                TriageAction.MarkUnread -> "Marked as unread"
                TriageAction.Flag -> "Starred"
                TriageAction.Unflag -> "Unstarred"
                else -> return null
            }
        return if (count > 1) "$base · $count $noun" else base
    }

    /**
     * Every mail of the open conversation in one folder, [members], as the conversation's own row in a grouped list does
     * it; its replies filed elsewhere stay where they are. [anchor] is the member the request names.
     */
    fun forConversation(
        anchor: MessageDetail,
        members: List<MessageDetail>,
        action: UiAction,
        targetFolderId: String? = null,
    ): IntentRequest? {
        val kind = action.action ?: return null
        if (kind == TriageAction.Move && targetFolderId == null) return null
        return IntentRequest(
            accountId = anchor.accountId,
            action = kind,
            messageIds = listOf(anchor.id),
            targetFolderId = targetFolderId.takeIf { kind == TriageAction.Move },
            delivery = Delivery.Bulk(expandThreads = true),
            originFolderIds = mapOf(anchor.id to anchor.folderId),
            // A mail that arrives before this is sent was never seen.
            seenThrough = members.maxOfOrNull { it.createdAt },
        )
    }
}

/** One row of the Move picker: a folder of one account. */
data class MoveTarget(
    val accountId: String,
    val folderId: String,
    val name: String,
    val specialUse: String?,
    /** The account's glacier: a move into it takes the message off the mail server for good, so it is confirmed first. */
    val isGlacier: Boolean = false,
)

object MovePicker {
    /** The folders a message can be moved to, the account's glacier among them. */
    fun targets(
        accountId: String,
        order: FolderOrderResponse,
    ): List<MoveTarget> =
        order.folders.map {
            MoveTarget(
                accountId,
                it.folderId,
                folderDisplayName(it.imapName, it.displayName, it.specialUse),
                it.specialUse,
                it.kind == FolderKind.Glacier,
            )
        }

    /**
     * Filtered by name as the field is typed, otherwise the most recently used targets first and then
     * everything else in folder order. A folder a message is already in is never offered: moving there
     * does nothing.
     */
    fun ordered(
        targets: List<MoveTarget>,
        excludingFolderIds: Set<String>,
        recentIds: List<String>,
        query: String,
    ): List<MoveTarget> {
        val candidates = targets.filter { it.folderId !in excludingFolderIds }
        val needle = query.trim().lowercase()
        if (needle.isNotEmpty()) return candidates.filter { needle in it.name.lowercase() }
        val byId = candidates.associateBy { it.folderId }
        val recent = recentIds.mapNotNull { byId[it] }
        val recentSet = recent.mapTo(HashSet()) { it.folderId }
        return recent + candidates.filter { it.folderId !in recentSet }
    }
}

/** The five most recently used move targets per account. */
interface RecentMoveTargets {
    fun recentIds(accountId: String): List<String>

    fun record(
        accountId: String,
        folderId: String,
    )

    companion object {
        const val MAX = 5
    }
}

class InMemoryRecentMoveTargets : RecentMoveTargets {
    private val byAccount = HashMap<String, List<String>>()

    override fun recentIds(accountId: String) = byAccount[accountId].orEmpty()

    override fun record(
        accountId: String,
        folderId: String,
    ) {
        byAccount[accountId] =
            (listOf(folderId) + recentIds(accountId).filter { it != folderId }).take(RecentMoveTargets.MAX)
    }
}
