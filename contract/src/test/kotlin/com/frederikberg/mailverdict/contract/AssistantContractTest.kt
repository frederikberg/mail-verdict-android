package com.frederikberg.mailverdict.contract

import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The assistant's models, enums and event payloads, as ContractTest registers them. */
object AssistantContractModels {
    val models: Map<String, KSerializer<*>> =
        mapOf(
            "AssistantAllowance" to AssistantAllowance.serializer(),
            "AssistantState" to AssistantState.serializer(),
            "AssistantKeyStatus" to AssistantKeyStatus.serializer(),
            "AssistantKeyUpdate" to AssistantKeyUpdate.serializer(),
            "AssistantSetupUnavailable" to AssistantSetupUnavailable.serializer(),
            "ChatStarter" to ChatStarter.serializer(),
            "ChatSummary" to ChatSummary.serializer(),
            "ChatSecret" to ChatSecret.serializer(),
            "ChatDetail" to ChatDetail.serializer(),
            "ChatList" to ChatList.serializer(),
            "ItemsPage" to ItemsPage.serializer(),
            "SecretInput" to SecretInput.serializer(),
            "ChatCreateRequest" to ChatCreateRequest.serializer(),
            "ChatUpdateRequest" to ChatUpdateRequest.serializer(),
            "MessageCreateRequest" to MessageCreateRequest.serializer(),
            "MessageAccepted" to MessageAccepted.serializer(),
            "ItemAnswerRequest" to ItemAnswerRequest.serializer(),
            "ItemUndoRequest" to ItemUndoRequest.serializer(),
            "SecretSetRequest" to SecretSetRequest.serializer(),
            "AssistantNotes" to AssistantNotes.serializer(),
            "AssistantNotesUpdate" to AssistantNotesUpdate.serializer(),
            "ToolCallDetail" to ToolCallDetail.serializer(),
            "ItemDetails" to ItemDetails.serializer(),
            "Chip" to Chip.serializer(),
            "ItemAction" to ItemAction.serializer(),
            "ItemAnswer" to ItemAnswer.serializer(),
            "ItemWarning" to ItemWarning.serializer(),
            "FieldChange" to FieldChange.serializer(),
            "ConfirmationRow" to ConfirmationRow.serializer(),
            "ReceiptRow" to ReceiptRow.serializer(),
            "ActivityStep" to ActivityStep.serializer(),
            "ConnectionTestRow" to ConnectionTestRow.serializer(),
            "DiffSegment" to DiffSegment.serializer(),
            "DiffRow" to DiffRow.serializer(),
            "RuleProposalRule" to RuleProposalRule.serializer(),
            "RuleProposalTest" to RuleProposalTest.serializer(),
            "SendIdentity" to SendIdentity.serializer(),
            "SendRecipient" to SendRecipient.serializer(),
            "AttachmentInfo" to AttachmentInfo.serializer(),
            "UserMessageItem" to UserMessageItem.serializer(),
            "AssistantTextItem" to AssistantTextItem.serializer(),
            "ActivityItem" to ActivityItem.serializer(),
            "ReceiptItem" to ReceiptItem.serializer(),
            "ConfirmationItem" to ConfirmationItem.serializer(),
            "SendPreviewItem" to SendPreviewItem.serializer(),
            "RuleProposalItem" to RuleProposalItem.serializer(),
            "SecretRequestItem" to SecretRequestItem.serializer(),
            "ConnectionTestItem" to ConnectionTestItem.serializer(),
            "SummaryDividerItem" to SummaryDividerItem.serializer(),
            "NoticeItem" to NoticeItem.serializer(),
            "ContactEmailIO" to ContactEmailIO.serializer(),
            "ContactPhoneIO" to ContactPhoneIO.serializer(),
            "ContactAddressIO" to ContactAddressIO.serializer(),
            "ContactNameIO" to ContactNameIO.serializer(),
            "ContactPhotoOut" to ContactPhotoOut.serializer(),
            "ContactResponse" to ContactResponse.serializer(),
        )

    /** The event payloads, checked against `sse-payloads.json` rather than the OpenAPI document. */
    val events: Map<String, Pair<String, KSerializer<*>>> =
        mapOf(
            "assistant.chat" to ("AssistantChatEvent" to AssistantChatEvent.serializer()),
            "assistant.chat_deleted" to ("AssistantChatDeletedEvent" to AssistantChatDeletedEvent.serializer()),
            "assistant.item" to ("AssistantItemEvent" to AssistantItemEvent.serializer()),
            "assistant.secrets" to ("AssistantSecretsEvent" to AssistantSecretsEvent.serializer()),
            "assistant.notes" to ("AssistantNotesEvent" to AssistantNotesEvent.serializer()),
        )

    /**
     * No OpenAPI schema of their own: the polymorphic item, the fallback for a kind the schema does not
     * list, and the event payloads, which [AssistantContractTest] checks against `sse-payloads.json`.
     */
    val unchecked: Set<String> = setOf("AssistantItem", "UnknownItem") + events.values.map { it.first }

    val enums: Map<String, Set<String>> =
        mapOf(
            "ActivityItem.state" to AssistantRunState.known,
            "ActivityStep.state" to AssistantRunState.known,
            "ChatSummary.status" to ChatStatus.known,
            "ChatDetail.status" to ChatStatus.known,
            "ChatStarter.kind" to ChatStarterKind.known,
            "ChatSummary.starter_kind" to ChatStarterKind.known,
            "ChatStarter.intent" to ChatStarterIntent.known,
            "AssistantState.unavailable_reason" to AssistantUnavailableReason.known,
            "ChatSecret.state" to ChatSecretState.known,
            "Chip.kind" to ChipKind.known,
            "ConfirmationItem.state" to ConfirmationState.known,
            "ConfirmationRow.outcome" to ConfirmationOutcome.known,
            "ConnectionTestItem.state" to ConnectionTestState.known,
            "ConnectionTestRow.id" to ConnectionTestHalf.known,
            "ConnectionTestRow.status" to ConnectionTestStatus.known,
            "ConnectionTestRow.reason" to ConnectionTestFailure.known,
            "DiffRow.op" to DiffOp.known,
            "ItemAction.style" to ItemActionStyle.known,
            "ItemWarning.code" to ItemWarningCode.known,
            "ItemWarning.level" to ItemWarningLevel.known,
            "NoticeItem.code" to NoticeCode.known,
            "NoticeItem.level" to NoticeLevel.known,
            "ReceiptRow.status" to ReceiptStatus.known,
            "ReceiptRow.icon" to ReceiptIcon.known,
            "RuleProposalItem.state" to RuleProposalState.known,
            "RuleProposalRule.change" to RuleProposalChange.known,
            "SecretRequestItem.state" to SecretRequestState.known,
            "SendPreviewItem.state" to SendPreviewState.known,
            "ContactPhotoOut.kind" to ContactPhotoKind.known,
        )

    val enumClasses: Set<String> =
        setOf(
            "AssistantRunState",
            "ChatStatus",
            "ChatStarterKind",
            "ChatStarterIntent",
            "AssistantUnavailableReason",
            "ChatSecretState",
            "ChipKind",
            "ConfirmationState",
            "ConfirmationOutcome",
            "ConnectionTestState",
            "ConnectionTestHalf",
            "ConnectionTestStatus",
            "ConnectionTestFailure",
            "DiffOp",
            "ItemActionStyle",
            "ItemWarningCode",
            "ItemWarningLevel",
            "NoticeCode",
            "NoticeLevel",
            "ReceiptStatus",
            "ReceiptIcon",
            "RuleProposalState",
            "RuleProposalChange",
            "SecretRequestState",
            "SendPreviewState",
            "ContactPhotoKind",
        )
}

/** The parts of the assistant's contract ContractTest's generic checks cannot reach. */
class AssistantContractTest {
    private val payloads: JsonObject = resource("api-contract/sse-payloads.json").jsonObject
    private val schemas: JsonObject =
        resource("api-contract/openapi.json")
            .jsonObject
            .getValue("components")
            .jsonObject
            .getValue("schemas")
            .jsonObject

    @Test
    fun everyEventPayloadMatchesItsPublishedSchema() {
        val events = payloads.getValue("events").jsonObject
        assertEquals(events.keys, AssistantContractModels.events.keys)
        for ((event, model) in AssistantContractModels.events) {
            val (defName, serializer) = model
            val ref =
                events
                    .getValue(event)
                    .jsonObject
                    .getValue("\$ref")
                    .jsonPrimitive.content
            assertEquals(event, "#/\$defs/$defName", ref)
            val def =
                payloads
                    .getValue("\$defs")
                    .jsonObject
                    .getValue(defName)
                    .jsonObject
            val names = (0 until serializer.descriptor.elementsCount).map(serializer.descriptor::getElementName).toSet()
            val properties = def.getValue("properties").jsonObject.keys
            val required = (def["required"] as? JsonArray).orEmpty().map { it.jsonPrimitive.content }.toSet()
            assertTrue("$defName declares ${names - properties}", properties.containsAll(names))
            assertTrue("$defName misses ${required - names}", names.containsAll(required))
        }
    }

    @Test
    fun theSerializerKnowsExactlyTheItemKindsTheContractLists() {
        val mapping =
            schemas
                .getValue("ItemsPage")
                .jsonObject
                .getValue("properties")
                .jsonObject
                .getValue("items")
                .jsonObject
                .getValue("items")
                .jsonObject
                .getValue("discriminator")
                .jsonObject
                .getValue("mapping")
                .jsonObject
        assertTrue("the contract lists no item kinds", mapping.isNotEmpty())
        for ((kind, ref) in mapping) {
            val schemaName = ref.jsonPrimitive.content.substringAfterLast('/')
            val decoded = ContractJson.decodeFromString(AssistantItem.serializer(), minimalItem(kind))
            assertEquals(kind, schemaName, decoded::class.simpleName)
        }
    }

    @Test
    fun anItemOfAnUnknownKindDecodesToItsFallbackText() {
        val item = ContractJson.decodeFromString(AssistantItem.serializer(), minimalItem("weather_card"))

        assertTrue(item is UnknownItem)
        assertEquals("weather_card", (item as UnknownItem).kind)
        assertEquals("A line for an older app", item.fallbackText)
    }

    @Test
    fun aChipOfAnUnknownKindKeepsItsLabel() {
        val chip =
            ContractJson.decodeFromString(
                Chip.serializer(),
                """{"kind":"bicycle","id":"b1","label":"Blue bike","detail":null}""",
            )

        assertFalse(chip.kind.isKnown)
        assertEquals("Blue bike", chip.label)
    }

    @Test
    fun anUnknownWarningCodeAndAnExtraFieldDecodeWithoutFailing() {
        val json =
            minimalItem("confirmation").dropLast(1) +
                ""","warnings":[{"code":"brand_new_code","level":"alarming","text":"Careful"}],""" +
                """"added_later":{"x":1}}"""
        val item = ContractJson.decodeFromString(AssistantItem.serializer(), json) as ConfirmationItem

        val warning = item.warnings.single()
        assertEquals("Careful", warning.text)
        assertFalse(warning.code.isKnown)
    }

    @Test
    fun theStateAndAReceiptRowReadTheFieldsOfTheFinalContract() {
        val state =
            ContractJson.decodeFromString(
                AssistantState.serializer(),
                """{"allowance":{"exhausted":false,"limited":false,"resets_at":"2026-12-31T00:00:00+00:00",""" +
                    """"used_fraction":0.1,"used_eur":0.42},"attachment_content_types":[],"available":true,""" +
                    """"max_attachment_bytes":1,"waiting_chats":0,"web_lookup":false,"provider":"OpenAI",""" +
                    """"provider_notice_pending":true,""" +
                    """"own_key":{"configured":true,"applies":true,"hint":"a1b2","used_eur":null},""" +
                    """"setup_unavailable":{"reason":"no_encryption_key","text":"Set it"}}""",
            )
        val row =
            ContractJson.decodeFromString(
                ReceiptRow.serializer(),
                """{"id":"r","sentence":"Sent","status":"ok","can_undo":true,""" +
                    """"undo_until":"2026-12-11T09:00:20+00:00","at":"2026-12-11T09:00:00+00:00"}""",
            )

        assertEquals("Set it", state.setupUnavailable?.text)
        assertTrue(state.providerNoticePending)
        assertEquals("a1b2", state.ownKey.hint)
        assertEquals(0.42, state.allowance.usedEur!!, 0.0)
        assertEquals("2026-12-11T09:00:20+00:00", row.undoUntil)
    }

    @Test
    fun aPartOfTheNotesLeftNullIsLeftOutSoTheServerKeepsIt() {
        val kept = ContractJson.encodeToString(AssistantNotesUpdate.serializer(), AssistantNotesUpdate("Mine"))
        val cleared =
            ContractJson.encodeToString(AssistantNotesUpdate.serializer(), AssistantNotesUpdate("Mine", ""))

        val theirs =
            ContractJson.encodeToString(
                AssistantNotesUpdate.serializer(),
                AssistantNotesUpdate(assistantBody = "Dentist"),
            )

        assertEquals("""{"body":"Mine"}""", kept)
        assertEquals("""{"body":"Mine","assistant_body":""}""", cleared)
        assertEquals("""{"assistant_body":"Dentist"}""", theirs)
    }

    @Test
    fun anItemEventCarriesTheItemWhole() {
        val event =
            ContractJson.decodeFromString(
                AssistantItemEvent.serializer(),
                """{"chat_id":"c1","item":${minimalItem(
                    "assistant_text",
                ).replace(""""text":"x"""", """"text":"Hi","streaming":true""")}}""",
            )

        val item = event.item as AssistantTextItem
        assertEquals("Hi", item.text)
        assertTrue(item.streaming)
    }

    @Test
    fun aSecretIsNeverPrintedByItsModel() {
        assertFalse("hunter2" in SecretInput("password", "hunter2").toString())
        assertFalse("hunter2" in SecretSetRequest("hunter2").toString())
    }

    /** The fields every item has, plus what each kind requires, with the smallest values its schema allows. */
    private fun minimalItem(kind: String): String {
        val schemaName =
            when (kind) {
                "user_message" -> "UserMessageItem"
                "assistant_text" -> "AssistantTextItem"
                "activity" -> "ActivityItem"
                "receipt" -> "ReceiptItem"
                "confirmation" -> "ConfirmationItem"
                "send_preview" -> "SendPreviewItem"
                "rule_proposal" -> "RuleProposalItem"
                "secret_request" -> "SecretRequestItem"
                "connection_test" -> "ConnectionTestItem"
                "summary_divider" -> "SummaryDividerItem"
                "notice" -> "NoticeItem"
                else -> null
            }
        val extra =
            when (schemaName) {
                null -> ""
                else -> kindFields(schemaName)
            }
        return """{"id":"i1","chat_id":"c1","seq":1,"version":1,"created_at":"2026-12-11T09:00:00+00:00",""" +
            """"updated_at":"2026-12-11T09:00:00+00:00","fallback_text":"A line for an older app","kind":"$kind"$extra}"""
    }

    private fun kindFields(schemaName: String): String =
        when (schemaName) {
            "UserMessageItem", "AssistantTextItem" -> ""","text":"x""""
            "ActivityItem" -> ""","state":"done","summary":"x""""
            "ReceiptItem" -> ""","rows":[]"""
            "ConfirmationItem" -> ""","state":"open","title":"x","rows":[]"""
            "SendPreviewItem" ->
                ""","state":"open","account_id":"a","subject":"s","body_text":"b","to":[],""" +
                    """"from_identity":{"identity_id":"i","account_id":"a","address":"a@example.com"}"""
            "RuleProposalItem" -> ""","state":"open","title":"x","rules":[]"""
            "SecretRequestItem" -> ""","state":"open","prompt":"p","field_label":"f","secret_name":"password""""
            "ConnectionTestItem" -> ""","state":"running","title":"x","rows":[]"""
            "SummaryDividerItem" -> ""","text":"x","summary":"y""""
            "NoticeItem" -> ""","text":"x""""
            else -> throw AssertionError("no fields for $schemaName")
        }

    private fun resource(path: String): JsonElement =
        Json.parseToJsonElement(
            checkNotNull(javaClass.classLoader.getResource(path)) { "missing test resource $path" }.readText(),
        )
}
