package com.frederikberg.mailverdict.contract

import kotlinx.serialization.Serializable

/*
 * The assistant's wire enumerations, string-backed like every other (see WireEnums.kt): a value this
 * app does not know is kept as raw text and drawn as the neutral case.
 */

/** Where an activity, or one of its steps, stands. */
@Serializable
@JvmInline
value class AssistantRunState(
    val raw: String,
) {
    val isKnown: Boolean get() = raw in known

    companion object {
        val Running = AssistantRunState("running")
        val Done = AssistantRunState("done")
        val Stopped = AssistantRunState("stopped")
        val Failed = AssistantRunState("failed")
        val known: Set<String> = setOf(Running, Done, Stopped, Failed).map { it.raw }.toSet()
    }
}

/** A chat's state: `waiting` while an item waits for the person. */
@Serializable
@JvmInline
value class ChatStatus(
    val raw: String,
) {
    val isKnown: Boolean get() = raw in known

    companion object {
        val Idle = ChatStatus("idle")
        val Running = ChatStatus("running")
        val Waiting = ChatStatus("waiting")
        val Failed = ChatStatus("failed")
        val known: Set<String> = setOf(Idle, Running, Waiting, Failed).map { it.raw }.toSet()
    }
}

/** What a chat was opened from. */
@Serializable
@JvmInline
value class ChatStarterKind(
    val raw: String,
) {
    val isKnown: Boolean get() = raw in known

    companion object {
        val Blank = ChatStarterKind("blank")
        val Mail = ChatStarterKind("mail")
        val Rule = ChatStarterKind("rule")
        val SetupMail = ChatStarterKind("setup_mail")
        val SetupDav = ChatStarterKind("setup_dav")
        val FixAccount = ChatStarterKind("fix_account")
        val known: Set<String> = setOf(Blank, Mail, Rule, SetupMail, SetupDav, FixAccount).map { it.raw }.toSet()
    }
}

/** What the person chose to do about the mail a `mail` chat was opened on. */
@Serializable
@JvmInline
value class ChatStarterIntent(
    val raw: String,
) {
    val isKnown: Boolean get() = raw in known

    companion object {
        val Ask = ChatStarterIntent("ask")
        val Summarise = ChatStarterIntent("summarise")
        val DraftReply = ChatStarterIntent("draft_reply")
        val AddToCalendar = ChatStarterIntent("add_to_calendar")
        val AddToContacts = ChatStarterIntent("add_to_contacts")
        val known: Set<String> = setOf(Ask, Summarise, DraftReply, AddToCalendar, AddToContacts).map { it.raw }.toSet()
    }
}

/** Why the assistant cannot answer the caller. */
@Serializable
@JvmInline
value class AssistantUnavailableReason(
    val raw: String,
) {
    val isKnown: Boolean get() = raw in known

    companion object {
        val NoProviderKey = AssistantUnavailableReason("no_provider_key")
        val ProviderUnsupported = AssistantUnavailableReason("provider_unsupported")
        val DisabledForUser = AssistantUnavailableReason("disabled_for_user")
        val OwnKeyUnreadable = AssistantUnavailableReason("own_key_unreadable")
        val known: Set<String> =
            setOf(NoProviderKey, ProviderUnsupported, DisabledForUser, OwnKeyUnreadable).map { it.raw }.toSet()
    }
}

/** What became of a secret typed into a chat. */
@Serializable
@JvmInline
value class ChatSecretState(
    val raw: String,
) {
    val isKnown: Boolean get() = raw in known

    companion object {
        val Set = ChatSecretState("set")
        val Used = ChatSecretState("used")
        val Expired = ChatSecretState("expired")
        val Removed = ChatSecretState("removed")

        /** A server turned the value down at sign-in; it is gone, and a new value under the same name replaces it. */
        val Refused = ChatSecretState("refused")
        val known: Set<String> = setOf(Set, Used, Expired, Removed, Refused).map { it.raw }.toSet()
    }
}

/** What a chip points at. A kind this app does not know is drawn as its label and opens nothing. */
@Serializable
@JvmInline
value class ChipKind(
    val raw: String,
) {
    val isKnown: Boolean get() = raw in known

    companion object {
        val Mail = ChipKind("mail")
        val Thread = ChipKind("thread")
        val Event = ChipKind("event")
        val Contact = ChipKind("contact")
        val Order = ChipKind("order")
        val Rule = ChipKind("rule")
        val Folder = ChipKind("folder")
        val Account = ChipKind("account")
        val Calendar = ChipKind("calendar")
        val Addressbook = ChipKind("addressbook")
        val Secret = ChipKind("secret")
        val Link = ChipKind("link")
        val known: Set<String> =
            setOf(
                Mail,
                Thread,
                Event,
                Contact,
                Order,
                Rule,
                Folder,
                Account,
                Calendar,
                Addressbook,
                Secret,
                Link,
            ).map {
                it.raw
            }.toSet()
    }
}

/** Where a confirmation stands. */
@Serializable
@JvmInline
value class ConfirmationState(
    val raw: String,
) {
    val isKnown: Boolean get() = raw in known

    companion object {
        val Open = ConfirmationState("open")
        val Approved = ConfirmationState("approved")
        val PartlyApproved = ConfirmationState("partly_approved")
        val Declined = ConfirmationState("declined")
        val Expired = ConfirmationState("expired")
        val known: Set<String> = setOf(Open, Approved, PartlyApproved, Declined, Expired).map { it.raw }.toSet()
    }
}

/** What became of one row of an answered confirmation. */
@Serializable
@JvmInline
value class ConfirmationOutcome(
    val raw: String,
) {
    val isKnown: Boolean get() = raw in known

    companion object {
        val Done = ConfirmationOutcome("done")
        val Declined = ConfirmationOutcome("declined")
        val Skipped = ConfirmationOutcome("skipped")
        val Failed = ConfirmationOutcome("failed")
        val known: Set<String> = setOf(Done, Declined, Skipped, Failed).map { it.raw }.toSet()
    }
}

/** Where a sign-in test stands. */
@Serializable
@JvmInline
value class ConnectionTestState(
    val raw: String,
) {
    val isKnown: Boolean get() = raw in known

    companion object {
        val Running = ConnectionTestState("running")
        val Passed = ConnectionTestState("passed")
        val Failed = ConnectionTestState("failed")
        val known: Set<String> = setOf(Running, Passed, Failed).map { it.raw }.toSet()
    }
}

/** Which half of a sign-in test a row is. */
@Serializable
@JvmInline
value class ConnectionTestHalf(
    val raw: String,
) {
    val isKnown: Boolean get() = raw in known

    companion object {
        val Incoming = ConnectionTestHalf("incoming")
        val Outgoing = ConnectionTestHalf("outgoing")
        val Server = ConnectionTestHalf("server")
        val Folders = ConnectionTestHalf("folders")
        val known: Set<String> = setOf(Incoming, Outgoing, Server, Folders).map { it.raw }.toSet()
    }
}

/** How one half of a sign-in test went. */
@Serializable
@JvmInline
value class ConnectionTestStatus(
    val raw: String,
) {
    val isKnown: Boolean get() = raw in known

    companion object {
        val Pending = ConnectionTestStatus("pending")
        val Ok = ConnectionTestStatus("ok")
        val Failed = ConnectionTestStatus("failed")
        val Unchecked = ConnectionTestStatus("unchecked")
        val known: Set<String> = setOf(Pending, Ok, Failed, Unchecked).map { it.raw }.toSet()
    }
}

/** Why one half of a sign-in test failed; the row's text says it in words. */
@Serializable
@JvmInline
value class ConnectionTestFailure(
    val raw: String,
) {
    val isKnown: Boolean get() = raw in known

    companion object {
        val Auth = ConnectionTestFailure("auth")
        val AppPasswordRequired = ConnectionTestFailure("app_password_required")
        val ImapDisabled = ConnectionTestFailure("imap_disabled")
        val HostNotFound = ConnectionTestFailure("host_not_found")
        val Refused = ConnectionTestFailure("refused")
        val Tls = ConnectionTestFailure("tls")
        val Timeout = ConnectionTestFailure("timeout")
        val Unsupported = ConnectionTestFailure("unsupported")
        val Other = ConnectionTestFailure("other")
        val known: Set<String> =
            setOf(
                Auth,
                AppPasswordRequired,
                ImapDisabled,
                HostNotFound,
                Refused,
                Tls,
                Timeout,
                Unsupported,
                Other,
            ).map {
                it.raw
            }.toSet()
    }
}

/** One row of a line diff. */
@Serializable
@JvmInline
value class DiffOp(
    val raw: String,
) {
    val isKnown: Boolean get() = raw in known

    companion object {
        val Context = DiffOp("context")
        val Added = DiffOp("added")
        val Removed = DiffOp("removed")
        val Gap = DiffOp("gap")
        val known: Set<String> = setOf(Context, Added, Removed, Gap).map { it.raw }.toSet()
    }
}

/** How a button of a waiting item is drawn. */
@Serializable
@JvmInline
value class ItemActionStyle(
    val raw: String,
) {
    val isKnown: Boolean get() = raw in known

    companion object {
        val Primary = ItemActionStyle("primary")
        val Secondary = ItemActionStyle("secondary")
        val Destructive = ItemActionStyle("destructive")
        val known: Set<String> = setOf(Primary, Secondary, Destructive).map { it.raw }.toSet()
    }
}

/** Which warning the server worked out. */
@Serializable
@JvmInline
value class ItemWarningCode(
    val raw: String,
) {
    val isKnown: Boolean get() = raw in known

    companion object {
        val PermanentDelete = ItemWarningCode("permanent_delete")
        val Webhook = ItemWarningCode("webhook")
        val Notify = ItemWarningCode("notify")
        val PipelineEffect = ItemWarningCode("pipeline_effect")
        val TooBroad = ItemWarningCode("too_broad")
        val Shadowed = ItemWarningCode("shadowed")
        val MissesOrigin = ItemWarningCode("misses_origin")
        val UnknownRecipient = ItemWarningCode("unknown_recipient")
        val GuestsNotified = ItemWarningCode("guests_notified")
        val Other = ItemWarningCode("other")
        val known: Set<String> =
            setOf(
                PermanentDelete,
                Webhook,
                Notify,
                PipelineEffect,
                TooBroad,
                Shadowed,
                MissesOrigin,
                UnknownRecipient,
                GuestsNotified,
                Other,
            ).map {
                it.raw
            }.toSet()
    }
}

/** How loudly a warning is drawn: `danger` so it cannot be missed. */
@Serializable
@JvmInline
value class ItemWarningLevel(
    val raw: String,
) {
    val isKnown: Boolean get() = raw in known

    companion object {
        val Caution = ItemWarningLevel("caution")
        val Danger = ItemWarningLevel("danger")
        val known: Set<String> = setOf(Caution, Danger).map { it.raw }.toSet()
    }
}

/** Which line from the app a notice is. */
@Serializable
@JvmInline
value class NoticeCode(
    val raw: String,
) {
    val isKnown: Boolean get() = raw in known

    companion object {
        val Stopped = NoticeCode("stopped")
        val StepLimit = NoticeCode("step_limit")
        val AllowanceLow = NoticeCode("allowance_low")
        val AllowanceExhausted = NoticeCode("allowance_exhausted")
        val Unavailable = NoticeCode("unavailable")
        val Failed = NoticeCode("failed")
        val Expired = NoticeCode("expired")
        val SecretInMessage = NoticeCode("secret_in_message")
        val ProviderNotice = NoticeCode("provider_notice")
        val Other = NoticeCode("other")
        val known: Set<String> =
            setOf(
                Stopped,
                StepLimit,
                AllowanceLow,
                AllowanceExhausted,
                Unavailable,
                Failed,
                Expired,
                SecretInMessage,
                ProviderNotice,
                Other,
            ).map {
                it.raw
            }.toSet()
    }
}

/** How a notice is drawn. */
@Serializable
@JvmInline
value class NoticeLevel(
    val raw: String,
) {
    val isKnown: Boolean get() = raw in known

    companion object {
        val Info = NoticeLevel("info")
        val Warning = NoticeLevel("warning")
        val Error = NoticeLevel("error")
        val known: Set<String> = setOf(Info, Warning, Error).map { it.raw }.toSet()
    }
}

/** How one change of a receipt ended. */
@Serializable
@JvmInline
value class ReceiptStatus(
    val raw: String,
) {
    val isKnown: Boolean get() = raw in known

    companion object {
        val Ok = ReceiptStatus("ok")
        val Failed = ReceiptStatus("failed")
        val Undone = ReceiptStatus("undone")
        val known: Set<String> = setOf(Ok, Failed, Undone).map { it.raw }.toSet()
    }
}

/** What kind of change a receipt row is, for its icon. */
@Serializable
@JvmInline
value class ReceiptIcon(
    val raw: String,
) {
    val isKnown: Boolean get() = raw in known

    companion object {
        val Move = ReceiptIcon("move")
        val Flag = ReceiptIcon("flag")
        val Tag = ReceiptIcon("tag")
        val Read = ReceiptIcon("read")
        val Draft = ReceiptIcon("draft")
        val Send = ReceiptIcon("send")
        val Folder = ReceiptIcon("folder")
        val Event = ReceiptIcon("event")
        val Contact = ReceiptIcon("contact")
        val Order = ReceiptIcon("order")
        val Rule = ReceiptIcon("rule")
        val Note = ReceiptIcon("note")
        val Account = ReceiptIcon("account")
        val Setting = ReceiptIcon("setting")
        val Spam = ReceiptIcon("spam")
        val Delete = ReceiptIcon("delete")
        val Other = ReceiptIcon("other")
        val known: Set<String> =
            setOf(
                Move,
                Flag,
                Tag,
                Read,
                Draft,
                Send,
                Folder,
                Event,
                Contact,
                Order,
                Rule,
                Note,
                Account,
                Setting,
                Spam,
                Delete,
                Other,
            ).map {
                it.raw
            }.toSet()
    }
}

/** Where a rule proposal stands: `replaced` by a later one, `stale` when the rules changed elsewhere. */
@Serializable
@JvmInline
value class RuleProposalState(
    val raw: String,
) {
    val isKnown: Boolean get() = raw in known

    companion object {
        val Open = RuleProposalState("open")
        val Accepted = RuleProposalState("accepted")
        val Declined = RuleProposalState("declined")
        val Replaced = RuleProposalState("replaced")
        val Stale = RuleProposalState("stale")
        val Expired = RuleProposalState("expired")
        val known: Set<String> = setOf(Open, Accepted, Declined, Replaced, Stale, Expired).map { it.raw }.toSet()
    }
}

/** What a proposal does to one rule. */
@Serializable
@JvmInline
value class RuleProposalChange(
    val raw: String,
) {
    val isKnown: Boolean get() = raw in known

    companion object {
        val Added = RuleProposalChange("added")
        val Changed = RuleProposalChange("changed")
        val Moved = RuleProposalChange("moved")
        val Removed = RuleProposalChange("removed")
        val known: Set<String> = setOf(Added, Changed, Moved, Removed).map { it.raw }.toSet()
    }
}

/** Where a request for a secret stands. */
@Serializable
@JvmInline
value class SecretRequestState(
    val raw: String,
) {
    val isKnown: Boolean get() = raw in known

    companion object {
        val Open = SecretRequestState("open")
        val Filled = SecretRequestState("filled")
        val Cancelled = SecretRequestState("cancelled")
        val known: Set<String> = setOf(Open, Filled, Cancelled).map { it.raw }.toSet()
    }
}

/** Where a mail the assistant wants to send stands. */
@Serializable
@JvmInline
value class SendPreviewState(
    val raw: String,
) {
    val isKnown: Boolean get() = raw in known

    companion object {
        val Open = SendPreviewState("open")
        val Sent = SendPreviewState("sent")
        val KeptAsDraft = SendPreviewState("kept_as_draft")
        val Editing = SendPreviewState("editing")
        val Declined = SendPreviewState("declined")
        val Expired = SendPreviewState("expired")
        val Cancelled = SendPreviewState("cancelled")
        val known: Set<String> =
            setOf(Open, Sent, KeptAsDraft, Editing, Declined, Expired, Cancelled).map { it.raw }.toSet()
    }
}

/** Where a contact's photo comes from: this server, or a third party's address. */
@Serializable
@JvmInline
value class ContactPhotoKind(
    val raw: String,
) {
    val isKnown: Boolean get() = raw in known

    companion object {
        val Embedded = ContactPhotoKind("embedded")
        val Url = ContactPhotoKind("url")
        val known: Set<String> = setOf(Embedded, Url).map { it.raw }.toSet()
    }
}
