package com.frederikberg.mailverdict.contract

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** A new folder of one account; [parentId] names an existing folder of that account to create it inside. */
@Serializable
data class FolderCreateRequest(
    val name: String,
    @SerialName("parent_id") val parentId: String? = null,
)
