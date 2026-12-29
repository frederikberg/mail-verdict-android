package com.frederikberg.mailverdict.kit.api

import com.frederikberg.mailverdict.contract.AgentKeyResponse
import com.frederikberg.mailverdict.contract.ApproveRequest
import com.frederikberg.mailverdict.contract.ChangeLocksRequest
import com.frederikberg.mailverdict.contract.ConfirmRequest
import com.frederikberg.mailverdict.contract.DeviceApprovalAnswer
import com.frederikberg.mailverdict.contract.DeviceApprovalRequest
import com.frederikberg.mailverdict.contract.DeviceIssued
import com.frederikberg.mailverdict.contract.LabelRequest
import com.frederikberg.mailverdict.contract.MailKeyRequest
import com.frederikberg.mailverdict.contract.NewDeviceRequest
import com.frederikberg.mailverdict.contract.OpenParkedRequest
import com.frederikberg.mailverdict.contract.OperatorView
import com.frederikberg.mailverdict.contract.PersonDevice
import com.frederikberg.mailverdict.contract.ProofRequest
import com.frederikberg.mailverdict.contract.StartOverSummary
import com.frederikberg.mailverdict.contract.TransportKey
import com.frederikberg.mailverdict.contract.UnlockHistoryEntry
import com.frederikberg.mailverdict.contract.UnlockState
import com.frederikberg.mailverdict.contract.WaitingDevice
import com.frederikberg.mailverdict.contract.WithProof
import com.frederikberg.mailverdict.kit.net.ApiClient
import kotlinx.serialization.builtins.ListSerializer

/** The key the phone's secret is sealed to; of the [copy] named, where a request says which. */
suspend fun ApiClient.getTransportKey(copy: String? = null): TransportKey =
    send(TransportKey.serializer(), "/unlock/transport", query = query("copy" to copy))

// With a sign-in alone

suspend fun ApiClient.getUnlockState(): UnlockState = send(UnlockState.serializer(), "/unlock/state")

suspend fun ApiClient.setUpPerson(request: NewDeviceRequest): DeviceIssued =
    send(
        DeviceIssued.serializer(),
        "/unlock/setup",
        method = "POST",
        body = encode(NewDeviceRequest.serializer(), request),
    )

suspend fun ApiClient.askToBeLetIn(request: NewDeviceRequest): DeviceApprovalRequest =
    send(
        DeviceApprovalRequest.serializer(),
        "/unlock/approvals",
        method = "POST",
        body = encode(NewDeviceRequest.serializer(), request),
    )

suspend fun ApiClient.getApprovalState(approvalId: String): String =
    send(DeviceApprovalAnswer.serializer(), "/unlock/approvals/$approvalId").state

suspend fun ApiClient.withdrawApproval(approvalId: String) = sendNoContent("/unlock/approvals/$approvalId", "DELETE")

suspend fun ApiClient.addDeviceWithMailKey(request: NewDeviceRequest): DeviceIssued =
    send(
        DeviceIssued.serializer(),
        "/unlock/devices",
        method = "POST",
        body = encode(NewDeviceRequest.serializer(), request),
    )

suspend fun ApiClient.getStartOverSummary(): StartOverSummary =
    send(StartOverSummary.serializer(), "/unlock/start-over")

suspend fun ApiClient.startOver() =
    sendNoContent("/unlock/start-over", "POST", body = encode(ConfirmRequest.serializer(), ConfirmRequest(true)))

suspend fun ApiClient.openParkedMailbox(
    parkedId: String,
    request: OpenParkedRequest,
) = sendNoContent("/unlock/parked/$parkedId/open", "POST", body = encode(OpenParkedRequest.serializer(), request))

// From a phone that is set up

suspend fun ApiClient.listWaitingDevices(): List<WaitingDevice> =
    send(ListSerializer(WaitingDevice.serializer()), "/unlock/approvals")

suspend fun ApiClient.letDeviceIn(
    approvalId: String,
    request: ApproveRequest,
) = sendNoContent("/unlock/approvals/$approvalId/approve", "POST", body = encode(ApproveRequest.serializer(), request))

suspend fun ApiClient.refuseDevice(approvalId: String) = sendNoContent("/unlock/approvals/$approvalId/refuse", "POST")

suspend fun ApiClient.listDevices(): List<PersonDevice> =
    send(ListSerializer(PersonDevice.serializer()), "/unlock/devices")

suspend fun ApiClient.renameDevice(
    deviceId: String,
    label: String,
) = sendNoContent("/unlock/devices/$deviceId", "PATCH", body = encode(LabelRequest.serializer(), LabelRequest(label)))

suspend fun ApiClient.removeDevice(deviceId: String) = sendNoContent("/unlock/devices/$deviceId", "DELETE")

/** Ends this phone's session; it stays set up. */
suspend fun ApiClient.endDeviceSession() = sendNoContent("/unlock/sign-out", "POST")

suspend fun ApiClient.makeMailKey(request: WithProof): MailKeyRequest =
    send(
        MailKeyRequest.serializer(),
        "/unlock/mail-key",
        method = "POST",
        body = encode(WithProof.serializer(), request),
    )

suspend fun ApiClient.proveMailKey(mailKey: String) =
    sendNoContent("/unlock/mail-key/prove", "POST", body = encode(MailKeyRequest.serializer(), MailKeyRequest(mailKey)))

suspend fun ApiClient.listAgentKeys(): List<AgentKeyResponse> =
    send(ListSerializer(AgentKeyResponse.serializer()), "/unlock/agent-keys")

suspend fun ApiClient.removeAgentKey(keyId: String) = sendNoContent("/unlock/agent-keys/$keyId", "DELETE")

suspend fun ApiClient.changeAllLocks(request: ChangeLocksRequest) =
    sendNoContent("/unlock/locks/change", "POST", body = encode(ChangeLocksRequest.serializer(), request))

suspend fun ApiClient.proveDevice(request: ProofRequest) =
    sendNoContent("/unlock/proof", "POST", body = encode(ProofRequest.serializer(), request))

suspend fun ApiClient.listUnlockHistory(): List<UnlockHistoryEntry> =
    send(ListSerializer(UnlockHistoryEntry.serializer()), "/unlock/history")

suspend fun ApiClient.getOperatorView(): OperatorView = send(OperatorView.serializer(), "/unlock/operator-view")
