package com.frederikberg.mailverdict.contract

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

/** `POST /unified/views`. */
@Serializable
data class UnifiedViewCreate(
    val name: String,
    val emoji: String? = null,
)

/**
 * `PATCH /unified/views/{id}`: a rename, or an emoji change. [emoji] is a [JsonElement] so one request can
 * tell its three meanings apart (Kotlin null leaves it, `JsonNull` clears it, a string sets it); the server
 * reads only the keys that were sent.
 */
@Serializable
data class UnifiedViewUpdate(
    val name: String? = null,
    val emoji: JsonElement? = null,
)

/** `GET`/`PUT /unified/folder-order`: the unified views' sidebar order, by view name. */
@Serializable
data class UnifiedFolderOrderResponse(
    val order: List<String>,
)

@Serializable
data class UnifiedFolderOrderUpdate(
    val order: List<String>,
)

/** `GET`/`PUT /account-order`: account ids in the order the person chose. */
@Serializable
data class AccountOrderResponse(
    val order: List<String>,
)

@Serializable
data class AccountOrderUpdate(
    val order: List<String>,
)

/** `PUT /accounts/{id}/folder-order`: folder ids in the order the person chose. */
@Serializable
data class FolderOrderUpdate(
    val order: List<String>,
)

/** One sender or domain whose remote images load without asking. [type] is `sender` or `domain`. */
@Serializable
data class ImageExceptionResponse(
    val id: String,
    val type: String,
    val value: String,
    @SerialName("created_at") val createdAt: String,
)
