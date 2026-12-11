package com.frederikberg.mailverdict.contract

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Whether an access key may do everything its person may, or exactly a list of scopes. */
@Serializable
@JvmInline
value class AccessMode(
    val raw: String,
) {
    val isKnown: Boolean get() = raw in known

    companion object {
        val Full = AccessMode("full")
        val Scoped = AccessMode("scoped")
        val known: Set<String> = setOf(Full.raw, Scoped.raw)
    }
}

/**
 * One access key as `GET /me/access-keys` lists it: an agent, script or other client that signs in as
 * the person. The sign-in fields stay null until the key has been used; ending it goes through its sign-in.
 */
@Serializable
data class AccessKeyResponse(
    val subject: String,
    val label: String? = null,
    @SerialName("user_id") val userId: String,
    @SerialName("user_display_name") val userDisplayName: String,
    val access: AccessMode,
    val scopes: List<String>,
    /** The calendars its writes are confined to; null means every calendar. */
    @SerialName("calendar_write_ids") val calendarWriteIds: List<String>? = null,
    @SerialName("addressbook_write_ids") val addressbookWriteIds: List<String>? = null,
    @SerialName("created_at") val createdAt: String,
    @SerialName("sign_in_id") val signInId: String? = null,
    @SerialName("first_seen_at") val firstSeenAt: String? = null,
    @SerialName("last_seen_at") val lastSeenAt: String? = null,
    @SerialName("revoked_at") val revokedAt: String? = null,
    @SerialName("last_refusal_at") val lastRefusalAt: String? = null,
)
