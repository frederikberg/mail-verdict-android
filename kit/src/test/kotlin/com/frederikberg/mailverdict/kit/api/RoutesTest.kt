package com.frederikberg.mailverdict.kit.api

import com.frederikberg.mailverdict.contract.AccountCreateRequest
import com.frederikberg.mailverdict.contract.AccountUpdateRequest
import com.frederikberg.mailverdict.contract.AddressbookCreateRequest
import com.frederikberg.mailverdict.contract.ApproveRequest
import com.frederikberg.mailverdict.contract.BulkActionKind
import com.frederikberg.mailverdict.contract.BulkActionRequest
import com.frederikberg.mailverdict.contract.BulkScopeFilter
import com.frederikberg.mailverdict.contract.CalendarCreateRequest
import com.frederikberg.mailverdict.contract.CalendarLinkRowIn
import com.frederikberg.mailverdict.contract.CalendarLinksUpdateRequest
import com.frederikberg.mailverdict.contract.CalendarUpdateRequest
import com.frederikberg.mailverdict.contract.ChangeLocksRequest
import com.frederikberg.mailverdict.contract.ChatCreateRequest
import com.frederikberg.mailverdict.contract.ChatStarter
import com.frederikberg.mailverdict.contract.ChatStarterKind
import com.frederikberg.mailverdict.contract.ContactCreateRequest
import com.frederikberg.mailverdict.contract.ContactEmailIO
import com.frederikberg.mailverdict.contract.ContactUpdateRequest
import com.frederikberg.mailverdict.contract.DavAccountCreateRequest
import com.frederikberg.mailverdict.contract.DavAccountUpdateRequest
import com.frederikberg.mailverdict.contract.EventCreateRequest
import com.frederikberg.mailverdict.contract.EventDeleteRequest
import com.frederikberg.mailverdict.contract.EventRevertRequest
import com.frederikberg.mailverdict.contract.EventUpdateRequest
import com.frederikberg.mailverdict.contract.FolderCreateRequest
import com.frederikberg.mailverdict.contract.FolderPrefsUpdate
import com.frederikberg.mailverdict.contract.IdentityCreate
import com.frederikberg.mailverdict.contract.IdentityUpdate
import com.frederikberg.mailverdict.contract.ImportInvitationRequest
import com.frederikberg.mailverdict.contract.ItemAnswerRequest
import com.frederikberg.mailverdict.contract.ItemUndoRequest
import com.frederikberg.mailverdict.contract.MessageActionKind
import com.frederikberg.mailverdict.contract.MessageActionRequest
import com.frederikberg.mailverdict.contract.MessageCreateRequest
import com.frederikberg.mailverdict.contract.NativeSubscriptionCreate
import com.frederikberg.mailverdict.contract.NewDeviceRequest
import com.frederikberg.mailverdict.contract.OpenParkedRequest
import com.frederikberg.mailverdict.contract.OrderCatchUpRequest
import com.frederikberg.mailverdict.contract.OrderCodeOut
import com.frederikberg.mailverdict.contract.OrderKind
import com.frederikberg.mailverdict.contract.OrderUpdateRequest
import com.frederikberg.mailverdict.contract.OutboxCreateRequest
import com.frederikberg.mailverdict.contract.Partstat
import com.frederikberg.mailverdict.contract.PipelineWriteRequest
import com.frederikberg.mailverdict.contract.ProofRequest
import com.frederikberg.mailverdict.contract.PushChannel
import com.frederikberg.mailverdict.contract.PushSubscriptionCreate
import com.frederikberg.mailverdict.contract.PushSubscriptionKeys
import com.frederikberg.mailverdict.contract.PushSubscriptionUpdate
import com.frederikberg.mailverdict.contract.RecurrenceScope
import com.frederikberg.mailverdict.contract.RespondRequest
import com.frederikberg.mailverdict.contract.SealedFields
import com.frederikberg.mailverdict.contract.SearchRequest
import com.frederikberg.mailverdict.contract.SemanticSearchRequest
import com.frederikberg.mailverdict.contract.StageReorderRequest
import com.frederikberg.mailverdict.contract.StageUpdateRequest
import com.frederikberg.mailverdict.contract.UnifiedViewCreate
import com.frederikberg.mailverdict.contract.UnifiedViewUpdate
import com.frederikberg.mailverdict.contract.WithProof
import com.frederikberg.mailverdict.kit.auth.AuthMode
import com.frederikberg.mailverdict.kit.net.ApiClient
import com.frederikberg.mailverdict.kit.net.ApiError
import com.frederikberg.mailverdict.kit.net.RequestFactory
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException
import java.time.LocalDate
import java.time.ZoneId

/**
 * Every route the client names exists in the server's published contract, with a method it accepts,
 * query parameters it declares, and a body whose fields its schema lists. The calls fail at the
 * network on purpose: the request is what is under test.
 */
class RoutesTest {
    private val sent = mutableListOf<Request>()

    private val api =
        ApiClient(
            RequestFactory("https://mail.example.com", "Test phone") { AuthMode.None },
            OkHttpClient
                .Builder()
                .addInterceptor { chain ->
                    sent += chain.request()
                    throw IOException("recorded")
                }.build(),
        )

    private val contract: JsonObject =
        File("../contract/src/test/resources/api-contract/openapi.json")
            .also {
                assertTrue("run from the kit module: ${it.absolutePath}", it.exists())
            }.readText()
            .let { Json.parseToJsonElement(it).jsonObject }

    private val paths = contract.getValue("paths").jsonObject
    private val schemas =
        contract
            .getValue("components")
            .jsonObject
            .getValue("schemas")
            .jsonObject

    private val id = "00000000-0000-0000-0000-000000000001"

    private fun call(block: suspend () -> Unit) {
        runBlocking { runCatching { block() }.exceptionOrNull() }.also { assertTrue("$it", it is ApiError.Transport) }
    }

    private fun template(request: Request): JsonObject? {
        val path =
            "/" +
                request.url.encodedPathSegments
                    .drop(1)
                    .joinToString("/")
        return paths.entries
            .firstOrNull { (template, _) ->
                Regex(template.replace(Regex("""\{[^}]+}"""), "[^/]+").let { "^$it$" }).matches(path)
            }?.value
            ?.jsonObject
    }

    @Test
    fun everyRouteTheClientCallsIsInTheContract() {
        call { api.getMe() }
        call { api.getAuthConfig() }
        call { api.getHealth() }
        call { api.listAccounts() }
        call { api.getSyncStatus(id) }
        call { api.listFolders(id) }
        call { api.getFolderOrder(id) }
        call { api.listUnifiedFolders() }
        call { api.listIdentities(id) }
        call { api.listMessages(id, folderId = id, isSeen = false, before = id, after = id, around = id, limit = 50) }
        call { api.listUnifiedMessages("Inboxes", isSeen = true, before = id, after = id, around = id, limit = 50) }
        call { api.triggerSync(id) }
        call { api.getMessage(id, loadImages = true) }
        call { api.getThread(id, loadImages = true) }
        call { api.getQuote(id, keepInlineImages = true) }
        call { api.getAttachment(id, id) }
        call {
            api.performAction(
                id,
                MessageActionRequest(MessageActionKind.Move, targetFolderId = id, expectedFolderId = id),
            )
        }
        call { api.performBulkAction(id, BulkActionRequest(BulkActionKind.Archive, ids = listOf(id))) }
        call { api.mintSelection(id, id, BulkScopeFilter.All) }
        call { api.createFolder(id, FolderCreateRequest("Projects", parentId = id)) }
        call { api.deleteFolder(id, 4) }
        call { api.sendSpamFeedback(id, id, isSpam = true) }
        call {
            api.search(
                SearchRequest(
                    "a+b",
                    id,
                    listOf(id, id),
                    listOf("subject"),
                    "2026-01-01T00:00:00Z",
                    "2026-02-01T00:00:00Z",
                    false,
                    id,
                    50,
                ),
            )
        }
        call {
            api.semanticSearch(
                SemanticSearchRequest("invoice", id, listOf(id), "2026-01-01T00:00:00Z", "2026-02-01T00:00:00Z"),
            )
        }
        call { api.listAlerts(20, unseenOnly = true) }
        call { api.getUnseenCount() }
        call { api.getAlertBadge(id) }
        call { api.dismissAlert(id) }
        call { api.dismissAllAlerts(listOf("mail")) }
        call { api.getVapidPublicKey() }
        call { api.getNativePushConfig() }
        call { api.listPushSubscriptions() }
        call {
            api.createPushSubscription(
                PushSubscriptionCreate("https://push.example.com/x", PushSubscriptionKeys("a", "p"), "phone"),
            )
        }
        call {
            api.updatePushSubscription(
                id,
                PushSubscriptionUpdate(mutedChannels = listOf(PushChannel.Mail), remindersEnabled = false),
            )
        }
        call {
            api.registerNativeSubscription(
                NativeSubscriptionCreate(
                    id,
                    "https://push.example.com",
                    "ticket",
                    "a2V5",
                    "phone",
                    listOf(PushChannel.Mail),
                ),
            )
        }
        call { api.lookupAlerts(listOf(id)) }
        call { api.listNotifications(unacknowledgedOnly = true, limit = 500) }
        call { api.acknowledgeNotification(id, 7) }
        call { api.acknowledgeAllNotifications(id) }
        call { api.revokeCurrentSignIn() }
        call { api.revokeOwnSignIn(id) }
        val sealed = SealedFields(id, "0123456789abcdef", "c2VhbGVk", false)
        val newDevice = NewDeviceRequest("Phone", id, sealed.copy, sealed.secret, false, "KEY")
        call { api.getTransportKey("0123456789abcdef") }
        call { api.getUnlockState() }
        call { api.setUpPerson(newDevice.copy(mailKey = null)) }
        call { api.askToBeLetIn(newDevice.copy(mailKey = null)) }
        call { api.getApprovalState(id) }
        call { api.withdrawApproval(id) }
        call { api.addDeviceWithMailKey(newDevice) }
        call { api.getStartOverSummary() }
        call { api.startOver() }
        call { api.openParkedMailbox(id, OpenParkedRequest(mailKey = "KEY")) }
        call { api.listWaitingDevices() }
        call { api.letDeviceIn(id, ApproveRequest("47", sealed)) }
        call { api.refuseDevice(id) }
        call { api.listDevices() }
        call { api.renameDevice(id, "Phone") }
        call { api.removeDevice(id) }
        call { api.endDeviceSession() }
        call { api.makeMailKey(WithProof(sealed)) }
        call { api.proveMailKey("KEY") }
        call { api.listAgentKeys() }
        call { api.removeAgentKey(id) }
        call { api.changeAllLocks(ChangeLocksRequest(listOf(id), sealed)) }
        call { api.proveDevice(ProofRequest("drill", sealed)) }
        call { api.listUnlockHistory() }
        call { api.listAiProviders() }
        call { api.answerAiProviders(mapOf("api.openai.com" to true)) }
        call { api.getOperatorView() }
        call { api.listSpamReview(before = id, limit = 50) }
        call { api.createUnifiedView(UnifiedViewCreate("Inboxes", "📥")) }
        call { api.updateUnifiedView(id, UnifiedViewUpdate(name = "Inboxes", emoji = JsonNull)) }
        call { api.deleteUnifiedView(id) }
        call { api.setUnifiedFolderOrder(listOf("Inboxes", "Work")) }
        call { api.updateFolderPrefs(id, FolderPrefsUpdate(isVisible = false, pipelineEnabled = true)) }
        call { api.setFolderOrder(id, listOf(id)) }
        call { api.getAccountOrder() }
        call { api.setAccountOrder(listOf(id)) }
        call { api.listImageExceptions(id) }
        call { api.deleteImageException(id, id) }
        call { api.listOwnAccessKeys() }
        call {
            api.createAccount(
                AccountCreateRequest(name = "n", imapHost = "h", imapUser = "u", trashRetentionDays = 30),
            )
        }
        call {
            api.updateAccount(
                id,
                AccountUpdateRequest(name = "n", trashRetentionDays = AccountUpdateRequest.days(null)),
            )
        }
        call { api.deleteAccount(id) }
        call { api.setAccountEmoji(id, "🏠") }
        call { api.createIdentity(IdentityCreate(id, "a@example.com", "A", true)) }
        call { api.updateIdentity(id, IdentityUpdate(isDefault = true)) }
        call { api.deleteIdentity(id) }
        call { api.getSettings("mail") }
        call { api.updateSettings("mail", buildJsonObject { put("show_folder_totals", true) }) }
        call { api.getSettingsSchema() }
        call { api.getPipeline() }
        call { api.replacePipeline(PipelineWriteRequest(enabled = false, stages = emptyList(), baseRevision = 1)) }
        call { api.getPipelineHealth() }
        call { api.updateStage("s", StageUpdateRequest(enabled = true)) }
        call { api.deleteStage("s", 2) }
        call { api.reorderStages(StageReorderRequest(listOf("a", "b"), 2)) }
        call { api.listPipelineRevisions() }
        call { api.restorePipelineRevision(3) }
        call { api.createAccount(AccountCreateRequest(name = "n", imapHost = "h", imapUser = "u")) }
        call {
            api.updateAccount(
                id,
                AccountUpdateRequest(name = "n", trashRetentionDays = AccountUpdateRequest.days(null)),
            )
        }
        call { api.deleteAccount(id) }
        call { api.setAccountEmoji(id, "📬") }
        call { api.createIdentity(IdentityCreate(id, "a@example.com", "A", isDefault = true)) }
        call { api.updateIdentity(id, IdentityUpdate(isDefault = true)) }
        call { api.deleteIdentity(id) }
        call { api.getSettings("mail") }
        call { api.updateSettings("outbox", buildJsonObject { put("undo_send_seconds", 10) }) }
        call { api.getSettingsSchema() }
        call { api.getPipeline() }
        call { api.replacePipeline(PipelineWriteRequest(enabled = false, stages = emptyList(), baseRevision = 1)) }
        call { api.getPipelineHealth() }
        call { api.updateStage("rule", StageUpdateRequest(enabled = false)) }
        call { api.deleteStage("rule", 1) }
        call { api.reorderStages(StageReorderRequest(listOf("rule"), 1)) }
        call { api.listPipelineRevisions() }
        call { api.restorePipelineRevision(1) }
        call { api.deletePushSubscription(id) }
        call { api.sendTestPush(id) }
        call { api.createOutbox(OutboxCreateRequest(accountId = id, kind = "send", to = listOf("a@example.com"))) }
        call { api.listOutbox(id, "queued") }
        call { api.listPendingSends(id) }
        call { api.cancelPendingSend(id) }
        call { api.getPendingSendAttachment(id, id) }
        call { api.searchContacts("ada") }
        call { api.getInvitation(id) }
        call { api.importInvitation(id, ImportInvitationRequest(calendarId = id, link = true)) }
        call { api.listCalendars() }
        call { api.getEvent(id, recurrenceId = "20260101T090000Z", zone = ZoneId.of("Europe/Berlin")) }
        call { api.respondToEvent(id, RespondRequest(id, Partstat.Accepted, comment = "c", sendReply = false)) }
        call { api.listOrders("open", favorites = true, kind = "ticket", sort = "event", query = "rail", before = id) }
        call { api.getOrder(id) }
        call { api.updateOrder(id, OrderUpdateRequest(isFavorite = true, kind = OrderKind.Ticket)) }
        call { api.deleteOrder(id) }
        call { api.rewriteOrder(id) }
        call { api.detachOrderMail(id, id) }
        call { api.catchUpOrders(OrderCatchUpRequest(id, 90, dryRun = true)) }
        call { api.uploadOrderFile(byteArrayOf(1), "a.pdf", "application/pdf", id) }
        call { api.getOrderFileStatus(id) }
        call { api.deleteOrderFile(id, id) }
        call { api.getOrderResource("/api/orders/$id/files/$id") }
        call { api.getOrderCodeImage(OrderCodeOut("QR", null, "/api/orders/$id/codes/$id.png")) }
        call { api.getContactPhotoIndex(id) }
        call { api.getContactPhoto(id) }
        call { api.getAssistantState() }
        call { api.listAssistantChats(cursor = "c", limit = 50) }
        call {
            api.createAssistantChat(
                ChatCreateRequest(ChatStarter(ChatStarterKind.SetupMail, email = "a@example.com"), "Hi"),
            )
        }
        call { api.getAssistantChat(id) }
        call { api.renameAssistantChat(id, "Loose ends") }
        call { api.deleteAssistantChat(id) }
        call { api.listAssistantItems(id, sinceVersion = 3, beforeSeq = 9, limit = 100) }
        call { api.sendAssistantMessage(id, MessageCreateRequest("Hi", timezone = "Europe/Berlin", clientId = "k")) }
        call { api.uploadAssistantAttachment(id, "scan.pdf", "application/pdf", byteArrayOf(1)) }
        call { api.getAssistantAttachment(id, id) }
        call { api.stopAssistantChat(id) }
        call { api.compactAssistantChat(id) }
        call { api.answerAssistantItem(id, id, ItemAnswerRequest("approve_selected", rowIds = listOf(id))) }
        call { api.undoAssistantReceipt(id, id, ItemUndoRequest(listOf(id))) }
        call { api.getAssistantItemDetails(id, id) }
        call { api.setAssistantSecret(id, "password", "x") }
        call { api.deleteAssistantSecret(id, "password") }
        call { api.putAssistantKey("sk-ant-example") }
        call { api.deleteAssistantKey() }
        call { api.getAssistantNotes() }
        call { api.updateAssistantNotes("notes") }
        call { api.getContact(id) }
        call {
            api.listEvents(
                LocalDate.of(2026, 12, 1),
                LocalDate.of(2027, 3, 1),
                ZoneId.of("Europe/Berlin"),
                listOf(id, id),
            )
        }
        call { api.getInvitationCount() }
        call { api.searchEvents(listOf("ada@example.com", "ada@work.example"), ZoneId.of("Europe/Berlin"), 25) }
        call { api.searchEvents("dentist", ZoneId.of("Europe/Berlin"), 30, "next") }
        call { api.listInvitations() }
        call { api.setInvitationsAside(listOf("event:$id"), true) }
        call {
            api.createEvent(
                EventCreateRequest(id, "Dentist", "2026-12-21T15:30:00", "2026-12-21T16:30:00", tz = "Europe/Berlin"),
            )
        }
        call {
            api.updateEvent(
                id,
                EventUpdateRequest(
                    summary = "Dentist",
                    scope = RecurrenceScope.This,
                    recurrenceId = "20261221T143000Z",
                ),
            )
        }
        call { api.revertOccurrence(id, "20261221T143000Z", EventRevertRequest(notify = false)) }
        call { api.deleteEvent(id) }
        call { api.deleteEvent(id, EventDeleteRequest(RecurrenceScope.This, "20261221T143000Z")) }
        call { api.createCalendar(CalendarCreateRequest(id, "Climbing", "#22c55e")) }
        call {
            api.updateCalendar(
                id,
                CalendarUpdateRequest(isVisible = false, colorOverride = CalendarUpdateRequest.color(null)),
            )
        }
        call { api.deleteCalendar(id, 12) }
        call { api.getCalendarLinks() }
        call { api.putCalendarLinks(CalendarLinksUpdateRequest(3, listOf(CalendarLinkRowIn(id, listOf(id), id)))) }
        call { api.listDavAccounts() }
        call { api.getDavAccount(id) }
        call {
            api.createDavAccount(
                DavAccountCreateRequest("Nextcloud", "https://cloud.example.com/remote.php/dav/", "alex", "x"),
            )
        }
        call { api.updateDavAccount(id, DavAccountUpdateRequest(isActive = false)) }
        call { api.deleteDavAccount(id) }
        call { api.syncDavAccount(id) }
        call { api.listContacts(id, "ada", "category:Family", 200, "c") }
        call { api.resolveContact("ada@example.com") }
        call { api.contactChanges("t") }
        call { api.recentContacts() }
        call {
            api.createContact(
                ContactCreateRequest(id, emails = listOf(ContactEmailIO("ada@example.com", "work"))),
            )
        }
        call { api.updateContact(id, ContactUpdateRequest(notes = "", photoDataUrl = "")) }
        call { api.deleteContact(id) }
        call { api.listContactGroups(id) }
        call { api.listAddressbooks() }
        call { api.createAddressbook(AddressbookCreateRequest(id, "Friends")) }

        assertTrue("the client sent ${sent.size} requests", sent.size >= 30)
        for (request in sent) {
            val label = "${request.method} ${request.url.encodedPath}?${request.url.query}"
            val operations = template(request) ?: throw AssertionError("$label is not a route of the contract")
            val operation =
                operations[request.method.lowercase()]?.jsonObject
                    ?: throw AssertionError("$label: the route has no such method")

            val declared = parameters(operation, "query")
            val sentNames = request.url.queryParameterNames
            assertTrue(
                "$label sends undeclared query parameters ${sentNames - declared.keys}",
                declared.keys.containsAll(sentNames),
            )
            val missing = declared.filterValues { it }.keys - sentNames
            assertTrue("$label omits required query parameters $missing", missing.isEmpty())

            val bodySchema = bodySchemaName(operation)
            val body = request.body
            if (bodySchema != null) {
                assertTrue("$label sends no body", body != null && body.contentLength() != 0L)
                val buffer = okio.Buffer().also { body!!.writeTo(it) }
                val fields = Json.parseToJsonElement(buffer.readUtf8()).jsonObject.keys
                val properties =
                    schemas
                        .getValue(bodySchema)
                        .jsonObject
                        .getValue("properties")
                        .jsonObject.keys
                assertTrue(
                    "$label sends fields the schema $bodySchema does not list: ${fields - properties}",
                    properties.containsAll(fields),
                )
            }
        }
    }

    /** Name to "required" for the parameters of one location. */
    private fun parameters(
        operation: JsonObject,
        location: String,
    ): Map<String, Boolean> =
        (operation["parameters"] as? JsonArray)
            .orEmpty()
            .map { it.jsonObject }
            .filter { it.getValue("in").jsonPrimitive.content == location }
            .associate {
                it
                    .getValue(
                        "name",
                    ).jsonPrimitive.content to (it["required"]?.jsonPrimitive?.content == "true")
            }

    private fun bodySchemaName(operation: JsonObject): String? {
        val schema: JsonElement =
            operation["requestBody"]
                ?.jsonObject
                ?.get(
                    "content",
                )?.jsonObject
                ?.get("application/json")
                ?.jsonObject
                ?.get("schema")
                ?: return null
        return schema.jsonObject["\$ref"]
            ?.jsonPrimitive
            ?.content
            ?.substringAfterLast('/')
    }
}
