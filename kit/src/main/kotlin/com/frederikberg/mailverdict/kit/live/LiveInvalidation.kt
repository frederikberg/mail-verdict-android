package com.frederikberg.mailverdict.kit.live

import com.frederikberg.mailverdict.contract.SseEventName
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

/**
 * What one event means for the app's stores, never what a store should do about it: the effect (a
 * bounded window refresh, a badge recompute, a toast) is each store's own job.
 */
sealed interface LiveInvalidation {
    /** Every store refetches; a list store does a bounded window refresh rather than starting over, to never lose its place. */
    data object Resync : LiveInvalidation

    data class MailNew(
        val accountId: String?,
        val folderId: String?,
        val messageId: String?,
    ) : LiveInvalidation

    /**
     * [changed] names the columns that moved. For a move, [oldFolderId] is the folder the message left,
     * so only lists showing either folder need to refetch.
     */
    data class MailUpdated(
        val accountId: String?,
        val folderId: String?,
        val oldFolderId: String?,
        val messageId: String?,
        val changed: List<String>,
    ) : LiveInvalidation

    data class MailDeleted(
        val accountId: String?,
        val folderId: String?,
        val messageId: String?,
    ) : LiveInvalidation

    data class VerdictIssued(
        val accountId: String?,
        val messageId: String?,
        val isSpam: Boolean?,
    ) : LiveInvalidation

    data class FolderSynced(
        val folderId: String?,
    ) : LiveInvalidation

    data object FoldersChanged : LiveInvalidation

    data object AlertsChanged : LiveInvalidation

    data object NotificationsChanged : LiveInvalidation

    data object AccountsChanged : LiveInvalidation

    data object AccessKeysChanged : LiveInvalidation

    data class OutboxUpdated(
        val payload: OutboxEventPayload,
    ) : LiveInvalidation

    data class SettingsChanged(
        val category: String?,
    ) : LiveInvalidation

    data class IdentitiesChanged(
        val accountId: String?,
    ) : LiveInvalidation

    /** `change` is `created`, `updated` or `deleted`. */
    data class OrderChanged(
        val orderId: String?,
        val change: String?,
    ) : LiveInvalidation

    /** A calendar reply's outbox row: only the invitation card and event detail refresh, never a mail toast or list. */
    data object InvitationOrEventChanged : LiveInvalidation

    /**
     * `calendar.object`: one event row changed, whoever wrote it. [op] is `insert`, `update` or `delete`;
     * [dtstart] and [dtend] are the event's ISO instants, which name the months to read again; both are null
     * when the server could not say, and [isRecurring] true or null means every loaded month.
     */
    data class CalendarObjectChanged(
        val objectId: String?,
        val calendarId: String?,
        val op: String?,
        val dtstart: String?,
        val dtend: String?,
        val isRecurring: Boolean?,
    ) : LiveInvalidation

    /** `calendar.collection`: a calendar's server data or the person's own settings for it (colour, visibility, identity) changed. */
    data class CalendarsChanged(
        val davAccountId: String?,
        val calendarId: String?,
    ) : LiveInvalidation

    /** `calendar.account`: a calendar server was added, changed or removed. */
    data class CalendarServersChanged(
        val davAccountId: String?,
    ) : LiveInvalidation

    /** `calendar.links_changed`: the identity-to-calendar mapping was replaced. */
    data object CalendarLinksChanged : LiveInvalidation

    /**
     * `calendar.invitations`: what waits for the person changed by something MailVerdict did itself (an
     * answer, a confirmed mail, Not now). [count] is the new number; a change made elsewhere comes as
     * `calendar.object` instead.
     */
    data class CalendarInvitationsChanged(
        val count: Int?,
    ) : LiveInvalidation

    /** `contact.object`: one contact changed, whoever wrote it; [op] is `insert`, `update` or `delete`. */
    data class ContactChanged(
        val contactId: String?,
        val addressbookId: String?,
        val op: String?,
    ) : LiveInvalidation

    /** `contact.collection`: an address book's data changed. */
    data class AddressbooksChanged(
        val davAccountId: String?,
        val addressbookId: String?,
    ) : LiveInvalidation

    /** One of the `assistant.*` events, whose payload is the changed thing whole: the assistant's stores decode [data] themselves. */
    data class Assistant(
        val name: SseEventName,
        val data: String,
    ) : LiveInvalidation

    /** `keys.changed`: the server lost this person's keys, or has them again. */
    data class KeysChanged(
        val locked: Boolean,
    ) : LiveInvalidation

    /** `keys.wanted`: the server would like the keys from a device, locked or not. */
    data object KeysWanted : LiveInvalidation

    /** `devices.approval`: a device waits to be let in. */
    data object DeviceAsksToBeLetIn : LiveInvalidation

    /** `devices.changed`: the lists of the Security page changed. */
    data object DevicesChanged : LiveInvalidation

    /** `ai_providers.changed`: the person answered whether mail may go to an AI provider, here or elsewhere. */
    data object AiProvidersChanged : LiveInvalidation

    /** Every event name this app has no effect for. Carrying the name keeps the decision visible to a test rather than a silent drop. */
    data class Ignored(
        val name: SseEventName,
    ) : LiveInvalidation

    /** A name the vendored contract does not list: the contract has drifted, which is not the same as the app choosing to ignore it. */
    data class Unknown(
        val name: String,
    ) : LiveInvalidation

    companion object {
        /** Columns of a message whose change moves no folder count: flags other than read, labels, and the server's own bookkeeping. */
        private val columnsWithoutCountEffect = setOf("is_flagged", "is_answered", "keywords", "imap_uid")

        /** Whether a `mail.updated` carrying these changed columns can have moved a folder's unread or total count. An empty list names nothing and is assumed to. */
        fun messageUpdateMovesCounts(changed: List<String>): Boolean =
            changed.isEmpty() || !columnsWithoutCountEffect.containsAll(changed)

        fun from(record: SseRecord): LiveInvalidation {
            val name = SseEventName(record.name)
            if (!name.isKnown) return Unknown(record.name)
            val body = SseBody.parse(record.data)
            return when (name) {
                SseEventName.Connected -> Ignored(name)
                SseEventName.Resync -> Resync
                SseEventName.MailNew -> MailNew(body.string("account_id"), body.string("folder_id"), body.string("id"))
                SseEventName.MailUpdated ->
                    MailUpdated(
                        body.string("account_id"),
                        body.string("folder_id"),
                        body.string("old_folder_id"),
                        body.string("id"),
                        body.strings("changed"),
                    )
                SseEventName.MailDeleted ->
                    MailDeleted(
                        body.string("account_id"),
                        body.string("folder_id"),
                        body.string("id"),
                    )
                SseEventName.VerdictIssued ->
                    VerdictIssued(
                        body.string("account_id"),
                        body.string("message_id"),
                        body.bool("is_spam"),
                    )
                SseEventName.AlertNew, SseEventName.AlertDismissed -> AlertsChanged
                SseEventName.NotificationNew -> NotificationsChanged
                SseEventName.AccountChanged -> AccountsChanged
                // The payload carries only folder_id and backfill: the account only scopes the server's ring.
                SseEventName.FolderSynced -> FolderSynced(body.string("folder_id"))
                SseEventName.FolderChanged -> FoldersChanged
                SseEventName.OutboxUpdated -> {
                    val payload =
                        OutboxEventPayload(
                            id = body.string("id"),
                            changed = body.strings("changed"),
                            status = body.string("status"),
                            kind = body.string("kind"),
                            itip = body.string("itip"),
                        )
                    if (payload.itip == "reply") InvitationOrEventChanged else OutboxUpdated(payload)
                }
                SseEventName.SettingsChanged -> SettingsChanged(body.string("category"))
                SseEventName.IdentityChanged -> IdentitiesChanged(body.string("account_id"))
                SseEventName.OrderUpdated -> OrderChanged(body.string("order_id"), body.string("change"))
                SseEventName.CalendarObject ->
                    CalendarObjectChanged(
                        body.string("id"),
                        body.string("calendar_id"),
                        body.string("op"),
                        body.string("dtstart"),
                        body.string("dtend"),
                        body.bool("is_recurring"),
                    )
                SseEventName.CalendarCollection ->
                    CalendarsChanged(
                        body.string("dav_account_id"),
                        body.string("calendar_id"),
                    )
                SseEventName.CalendarAccount -> CalendarServersChanged(body.string("dav_account_id"))
                SseEventName.CalendarLinksChanged -> CalendarLinksChanged
                SseEventName.CalendarInvitations -> CalendarInvitationsChanged(body.int("count"))
                SseEventName.ContactObject ->
                    ContactChanged(body.string("id"), body.string("addressbook_id"), body.string("op"))
                SseEventName.ContactCollection ->
                    AddressbooksChanged(body.string("dav_account_id"), body.string("addressbook_id"))
                SseEventName.AssistantChat,
                SseEventName.AssistantChatDeleted,
                SseEventName.AssistantItem,
                SseEventName.AssistantSecrets,
                SseEventName.AssistantNotes,
                -> Assistant(name, record.data)
                SseEventName.PipelineDocumentChanged,
                SseEventName.PipelineNotify,
                SseEventName.PipelineRunFinished,
                -> Ignored(name)
                SseEventName.AccessKeyChanged -> AccessKeysChanged
                SseEventName.KeysChanged -> KeysChanged(body.bool("locked") ?: true)
                SseEventName.KeysWanted -> KeysWanted
                SseEventName.DevicesApproval -> DeviceAsksToBeLetIn
                SseEventName.DevicesChanged -> DevicesChanged
                SseEventName.AiProvidersChanged -> AiProvidersChanged
                else -> Unknown(record.name)
            }
        }
    }
}

/** `outbox.updated`'s own payload; SSE payload shapes are untyped dictionaries server side and not in the published contract. */
data class OutboxEventPayload(
    val id: String?,
    val changed: List<String> = emptyList(),
    val status: String? = null,
    val kind: String? = null,
    /** `reply` when the row is a calendar RSVP rather than a mail send. */
    val itip: String? = null,
)

/** A forgiving reader over one record's JSON body: it never throws, since a field missing or malformed inside a recognised event is no reason to drop the whole invalidation. */
internal class SseBody private constructor(
    private val fields: JsonObject,
) {
    fun string(key: String): String? = (fields[key] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull

    fun bool(key: String): Boolean? = (fields[key] as? JsonPrimitive)?.booleanOrNull

    fun int(key: String): Int? = (fields[key] as? JsonPrimitive)?.takeIf { !it.isString }?.intOrNull

    fun strings(key: String): List<String> =
        (fields[key] as? JsonArray)
            ?.mapNotNull {
                (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content
            }.orEmpty()

    companion object {
        fun parse(raw: String): SseBody =
            SseBody(
                runCatching { Json.parseToJsonElement(raw) as? JsonObject }.getOrNull() ?: JsonObject(emptyMap()),
            )
    }
}
