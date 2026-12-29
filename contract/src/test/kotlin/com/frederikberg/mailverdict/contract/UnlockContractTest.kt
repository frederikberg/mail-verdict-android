package com.frederikberg.mailverdict.contract

import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The bodies the app sends to `/api/unlock`. The published schemas leave every field open, since a browser
 * sends fewer; a phone sends them all, so here only the names are held against the schema.
 */
class UnlockContractTest {
    private val requests: Map<String, KSerializer<*>> =
        mapOf(
            "SealedFields" to SealedFields.serializer(),
            "UnlockRequest" to UnlockRequest.serializer(),
            "NewDeviceRequest" to NewDeviceRequest.serializer(),
            "MailKeyRequest" to MailKeyRequest.serializer(),
            "OpenParkedRequest" to OpenParkedRequest.serializer(),
            "WithProof" to WithProof.serializer(),
            "ApproveRequest" to ApproveRequest.serializer(),
            "ChangeLocksRequest" to ChangeLocksRequest.serializer(),
            "ProofRequest" to ProofRequest.serializer(),
            "LabelRequest" to LabelRequest.serializer(),
            "ConfirmRequest" to ConfirmRequest.serializer(),
        )

    private val schemas: JsonObject =
        ContractJson
            .parseToJsonElement(javaClass.classLoader!!.getResource("api-contract/openapi.json")!!.readText())
            .jsonObject
            .getValue("components")
            .jsonObject
            .getValue("schemas")
            .jsonObject

    @Test
    fun everyFieldSentIsOneTheServerReads() {
        for ((name, serializer) in requests) {
            val known =
                schemas
                    .getValue(name)
                    .jsonObject
                    .getValue("properties")
                    .jsonObject.keys
            val sent = (0 until serializer.descriptor.elementsCount).map(serializer.descriptor::getElementName)
            assertEquals(name, emptyList<String>(), sent - known)
        }
    }

    @Test
    fun aPhoneSaysItIsAPhone() {
        val body = NewDeviceRequest("Mum's phone", "id", "copy", "sealed", classic = false)
        assertTrue("\"kind\":\"phone\"" in ContractJson.encodeToString(NewDeviceRequest.serializer(), body))
    }

    @Test
    fun aSecretIsNeverPartOfWhatIsPrinted() {
        val printed =
            listOf(
                MailKeyRequest("KEYTEXT"),
                DeviceIssued("id", "SESSIONTEXT", "KEYTEXT"),
                IssuedSession("id", "SESSIONTEXT"),
                NewDeviceRequest("Phone", "id", "copy", "sealed", false, "KEYTEXT"),
                OpenParkedRequest(mailKey = "KEYTEXT"),
            ).joinToString()
        assertFalse(printed, "KEYTEXT" in printed || "SESSIONTEXT" in printed)
    }

    companion object {
        /** Every type of Unlock.kt; the answers among them have no schema of their own. */
        val models: Set<String> =
            setOf(
                "PersonStanding",
                "MailKeyStanding",
                "UnlockState",
                "UnlockStateDevice",
                "WaysIn",
                "ParkedMailbox",
                "TransportKey",
                "SealedFields",
                "UnlockRequest",
                "UnlockAnswer",
                "IssuedSession",
                "NewDeviceRequest",
                "DeviceIssued",
                "DeviceApprovalRequest",
                "DeviceApprovalAnswer",
                "WaitingDevice",
                "PersonDevice",
                "AgentKeyResponse",
                "UnlockHistoryEntry",
                "StartOverSummary",
                "AtProvider",
                "OnlyHere",
                "MailKeyRequest",
                "WithProof",
                "ApproveRequest",
                "ChangeLocksRequest",
                "ProofRequest",
                "LabelRequest",
                "ConfirmRequest",
                "OpenParkedRequest",
                "OperatorView",
                "Part",
                "Detail",
            )
    }
}
