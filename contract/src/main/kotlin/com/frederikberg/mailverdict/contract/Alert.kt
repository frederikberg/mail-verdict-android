package com.frederikberg.mailverdict.contract

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive

/** One entry of the in-app alert list. Every field is always sent; the optional ones as null. */
@Serializable
data class AlertResponse(
    val id: String,
    val kind: String,
    val title: String? = null,
    val body: String? = null,
    val url: String? = null,
    @SerialName("account_id") val accountId: String? = null,
    @SerialName("folder_id") val folderId: String? = null,
    @SerialName("message_id") val messageId: String? = null,
    @SerialName("created_at") val createdAt: String,
    @SerialName("delivered_at") val deliveredAt: String? = null,
    @SerialName("dismissed_at") val dismissedAt: String? = null,
)

@Serializable
data class AlertUnseenCountResponse(
    val unseen: Int,
    @SerialName("by_kind") val byKind: Map<String, Int>,
)

@Serializable
data class AlertBadgeResponse(
    val count: Int,
)

@Serializable
data class VapidPublicKeyResponse(
    val available: Boolean,
    @SerialName("public_key") val publicKey: String? = null,
)

@Serializable
data class PushSubscriptionKeys(
    val auth: String,
    val p256dh: String,
)

@Serializable
data class PushSubscriptionCreate(
    val endpoint: String,
    val keys: PushSubscriptionKeys,
    val label: String? = null,
    /** True from an app that handles the silent `read-sync` message; the server sends it to no other Web Push device. */
    @SerialName("read_sync") val readSync: Boolean = false,
)

/**
 * `PATCH /alerts/subscriptions/{id}`: a field left out stays as it is. [alertFolderIds] is also cleared
 * back to the arrival-folder default, which the server reads only from an explicit `null`; it is a
 * [JsonElement] so that "leave" (Kotlin null, omitted), "default" ([JsonNull]) and "these folders" (a list)
 * are three different values, and [folderScope] builds the last two.
 */
@Serializable
data class PushSubscriptionUpdate(
    val label: String? = null,
    @SerialName("muted_channels") val mutedChannels: List<PushChannel>? = null,
    @SerialName("reminders_enabled") val remindersEnabled: Boolean? = null,
    @SerialName("alert_folder_ids") val alertFolderIds: JsonElement? = null,
    @SerialName("invitations_enabled") val invitationsEnabled: Boolean? = null,
    /** The phone's zone as an IANA region id; the server refuses a fixed offset. */
    @SerialName("time_zone") val timeZone: String? = null,
) {
    companion object {
        /** The folders that notify, or `null` for the default: every folder mail arrives in. */
        fun folderScope(ids: List<String>?): JsonElement =
            if (ids == null) JsonNull else JsonArray(ids.map(::JsonPrimitive))
    }
}

@Serializable
data class PushSubscriptionResponse(
    val id: String,
    val transport: PushTransport,
    val label: String? = null,
    @SerialName("muted_channels") val mutedChannels: List<PushChannel>,
    @SerialName("reminders_enabled") val remindersEnabled: Boolean,
    @SerialName("alert_folder_ids") val alertFolderIds: List<String>? = null,
    @SerialName("created_at") val createdAt: String,
    @SerialName("last_seen_at") val lastSeenAt: String? = null,
    @SerialName("failed_at") val failedAt: String? = null,
    @SerialName("invitations_enabled") val invitationsEnabled: Boolean = false,
    @SerialName("time_zone") val timeZone: String? = null,
)

/**
 * A native app registering, or refreshing, itself: the ticket its push relay issued for the device and
 * the key the device opens notifications with, generated on the device. [label] and [mutedChannels] of
 * null leave an already registered device's own values alone.
 */
@Serializable
data class NativeSubscriptionCreate(
    @SerialName("installation_id") val installationId: String,
    @SerialName("relay_url") val relayUrl: String,
    val ticket: String,
    /** Standard base64 of exactly 32 random bytes. */
    @SerialName("content_key") val contentKey: String,
    val label: String? = null,
    @SerialName("muted_channels") val mutedChannels: List<PushChannel>? = null,
) {
    /** The key is a secret; a log line never carries it. */
    override fun toString(): String = "NativeSubscriptionCreate(installationId=$installationId, relayUrl=$relayUrl)"
}

/** Alert ids a device is still showing, to learn which the server no longer wants shown. */
@Serializable
data class AlertLookupRequest(
    val ids: List<String>,
)

/** Whether the server can reach native push relays at all, and which ones it trusts. */
@Serializable
data class NativePushConfigResponse(
    val available: Boolean,
    val reason: String? = null,
    @SerialName("relay_urls") val relayUrls: List<String>,
)
