package com.frederikberg.mailverdict.contract

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/*
 * The shapes of `/api/unlock`, from the server's docs/unlock.md. Its answers have no named schema in the
 * published snapshot; the request bodies do, and ContractTest checks those.
 */

/** Whether the signed-in person has keys on the server. */
@Serializable
@JvmInline
value class PersonStanding(
    val raw: String,
) {
    companion object {
        /** No keys yet. */
        val New = PersonStanding("new")

        /** The operator set this person up; the server itself holds a way in until they have two of their own. */
        val Custody = PersonStanding("custody")
        val SetUp = PersonStanding("set_up")
    }
}

@Serializable
@JvmInline
value class MailKeyStanding(
    val raw: String,
) {
    companion object {
        val None = MailKeyStanding("none")
        val Unproven = MailKeyStanding("unproven")
        val Proven = MailKeyStanding("proven")
    }
}

/** `GET /unlock/state`: where the signed-in person and this phone stand. */
@Serializable
data class UnlockState(
    @SerialName("user_id") val userId: String,
    val person: PersonStanding,
    /** Set up, and no device ever came back after it: somebody stopped half-way, and may set up here instead. */
    val unfinished: Boolean = false,
    val locked: Boolean = false,
    /** The server would like the keys from a device now, locked or not. */
    val wanted: Boolean = false,
    @SerialName("locked_since") val lockedSince: String? = null,
    val device: UnlockStateDevice? = null,
    @SerialName("ways_in") val waysIn: WaysIn? = null,
    val parked: List<ParkedMailbox> = emptyList(),
    /** The AI providers in use, for the set-up screen of somebody who has no keys yet; null for everybody else. */
    @SerialName("ai_providers") val aiProviders: List<AiProvider>? = null,
)

/** The way in the request's device session belongs to. */
@Serializable
data class UnlockStateDevice(
    @SerialName("opener_id") val openerId: String,
    val label: String? = null,
    /** Whether this phone should show again that its secret still opens. */
    @SerialName("proof_due") val proofDue: Boolean = false,
)

@Serializable
data class WaysIn(
    val devices: Int,
    @SerialName("mail_key") val mailKey: MailKeyStanding,
    @SerialName("agent_keys") val agentKeys: Int = 0,
    /** How many of the person's own ways in have shown that they open. */
    val proven: Int,
    val custody: Boolean = false,
)

/** An earlier mailbox of this person that was set aside. Its [id] is the user id it had. */
@Serializable
data class ParkedMailbox(
    val id: String,
    @SerialName("parked_at") val parkedAt: String,
)

/** The public key of one running copy of the server's key service. It changes when that copy restarts, so it is asked for before every sealing and never kept. */
@Serializable
data class TransportKey(
    val copy: String,
    val hybrid: String,
    val x25519: String,
)

/** A way in with its secret sealed to the key service: what every request that shows the secret carries. */
@Serializable
data class SealedFields(
    @SerialName("opener_id") val openerId: String,
    val copy: String,
    val secret: String,
    val classic: Boolean,
)

/** The body of `POST /unlock`; [session] asks for a device session, which ends the one before. */
@Serializable
data class UnlockRequest(
    @SerialName("opener_id") val openerId: String,
    val copy: String,
    val secret: String,
    val classic: Boolean,
    val session: Boolean,
)

@Serializable
data class UnlockAnswer(
    val unlocked: List<String> = emptyList(),
    val sessions: List<IssuedSession> = emptyList(),
)

@Serializable
data class IssuedSession(
    @SerialName("opener_id") val openerId: String,
    val session: String,
) {
    override fun toString(): String = "IssuedSession(openerId=$openerId)"
}

/** The body of `/unlock/setup`, `/unlock/approvals` and `/unlock/devices`: a phone is never a visit. */
@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class NewDeviceRequest(
    val label: String,
    @SerialName("opener_id") val openerId: String,
    val copy: String,
    val secret: String,
    val classic: Boolean,
    @SerialName("mail_key") val mailKey: String? = null,
    @EncodeDefault val kind: String = "phone",
) {
    override fun toString(): String = "NewDeviceRequest(openerId=$openerId)"
}

/** What a phone is told when it was set up. [mailKey] is there once, after a first set-up. */
@Serializable
data class DeviceIssued(
    @SerialName("opener_id") val openerId: String,
    val session: String? = null,
    @SerialName("mail_key") val mailKey: String? = null,
) {
    override fun toString(): String = "DeviceIssued(openerId=$openerId)"
}

/** This phone's request to be let in by another device; [digits] are what that device is asked for. */
@Serializable
data class DeviceApprovalRequest(
    val id: String,
    val digits: String,
    @SerialName("expires_at") val expiresAt: String,
)

@Serializable
data class DeviceApprovalAnswer(
    /** `waiting`, `approved`, `refused` or `expired`. */
    val state: String,
)

/** Another device that asks to be let in. [copy] names the copy of the key service both secrets have to reach. */
@Serializable
data class WaitingDevice(
    val id: String,
    val kind: String,
    val label: String? = null,
    val visit: Boolean = false,
    val copy: String,
    @SerialName("created_at") val createdAt: String,
)

/** One of the person's phones and browsers. */
@Serializable
data class PersonDevice(
    val id: String,
    /** `phone` or `browser`. */
    val kind: String,
    val label: String? = null,
    /** False for a phone or browser that is signed in and was never set up: it opens nothing. */
    @SerialName("set_up") val setUp: Boolean = true,
    /** False for a set-up device whose person signed out there; it opens the mailbox again at the next sign-in. */
    @SerialName("signed_in") val signedIn: Boolean = true,
    val visit: Boolean = false,
    val current: Boolean = false,
    @SerialName("created_at") val createdAt: String,
    @SerialName("last_used_at") val lastUsedAt: String? = null,
    @SerialName("expires_at") val expiresAt: String? = null,
)

@Serializable
data class AgentKeyResponse(
    val id: String,
    val label: String? = null,
    @SerialName("can_unlock") val canUnlock: Boolean,
    @SerialName("last_used_at") val lastUsedAt: String? = null,
)

/** One time the server got the person's keys back. */
@Serializable
data class UnlockHistoryEntry(
    val at: String,
    /** `cold_start`, `enrolment` or `drill`. */
    val cause: String,
    /** `phone`, `browser`, `agent`, `mail_key` or `custody`. */
    val kind: String? = null,
    @SerialName("opener_id") val openerId: String? = null,
    @SerialName("locked_since") val lockedSince: String? = null,
)

/** What starting over means, in numbers. */
@Serializable
data class StartOverSummary(
    val accounts: Int,
    @SerialName("at_provider") val atProvider: AtProvider,
    @SerialName("only_here") val onlyHere: OnlyHere,
) {
    @Serializable
    data class AtProvider(
        val messages: Int,
    )

    @Serializable
    data class OnlyHere(
        @SerialName("archived_messages") val archivedMessages: Int = 0,
        val orders: Int = 0,
        val rules: Int = 0,
        val chats: Int = 0,
    )
}

/** The Mail Key on its way to the server or, once, from it. */
@Serializable
data class MailKeyRequest(
    @SerialName("mail_key") val mailKey: String,
) {
    override fun toString(): String = "MailKeyRequest"
}

@Serializable
data class WithProof(
    val proof: SealedFields,
)

@Serializable
data class ApproveRequest(
    val digits: String,
    val proof: SealedFields,
)

@Serializable
data class ChangeLocksRequest(
    val remove: List<String>,
    val proof: SealedFields,
)

@Serializable
data class ProofRequest(
    val purpose: String,
    val proof: SealedFields,
)

@Serializable
data class LabelRequest(
    val label: String,
)

@Serializable
data class ConfirmRequest(
    val confirm: Boolean,
)

/** Opens a mailbox set aside, with the Mail Key it had or with this phone's own way into it. */
@Serializable
data class OpenParkedRequest(
    @SerialName("mail_key") val mailKey: String? = null,
    @SerialName("opener_id") val openerId: String? = null,
    val copy: String? = null,
    val secret: String? = null,
    val classic: Boolean? = null,
) {
    override fun toString(): String = "OpenParkedRequest(openerId=$openerId)"
}

/** "What the operator can see": sentences the server writes; the app shows them as they come. */
@Serializable
data class OperatorView(
    val summary: String,
    /** Set while the server itself holds a key to this person's mail. */
    val now: String? = null,
    val parts: List<Part> = emptyList(),
    @SerialName("compares_means") val comparesMeans: String = "",
    @SerialName("can_open_means") val canOpenMeans: String = "",
    val beyond: List<String> = emptyList(),
) {
    @Serializable
    data class Part(
        val id: String,
        val title: String,
        val locked: String? = null,
        val seen: String? = null,
        val details: List<Detail> = emptyList(),
        val compares: Boolean = false,
        @SerialName("can_open") val canOpen: List<String> = emptyList(),
    )

    @Serializable
    data class Detail(
        val about: String,
        val visible: List<String> = emptyList(),
    )
}
