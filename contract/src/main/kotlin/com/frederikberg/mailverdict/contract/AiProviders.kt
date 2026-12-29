package com.frederikberg.mailverdict.contract

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/*
 * Which AI providers a person's mail may go to: `/api/me/ai-providers`. Mail goes to one only once the person agreed
 * to its address.
 */

/** What a provider's address is used for. */
@Serializable
@JvmInline
value class AiPurpose(
    val raw: String,
) {
    companion object {
        val Spam = AiPurpose("spam")
        val Search = AiPurpose("search")
        val Orders = AiPurpose("orders")
        val Assistant = AiPurpose("assistant")
    }
}

/** One address in use that concerns the person. [name] is null for a server that is no known company. */
@Serializable
data class AiProvider(
    val address: String,
    val name: String? = null,
    val purposes: List<AiPurpose>,
    /** Null while the person has not answered. */
    val agreed: Boolean? = null,
)

/** The body of `PUT /me/ai-providers`: yes or no by address. */
@Serializable
data class AiProviderAnswers(
    @SerialName("answers") val answers: Map<String, Boolean>,
)
