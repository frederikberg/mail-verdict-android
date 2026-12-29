package com.frederikberg.mailverdict.kit.ai

import com.frederikberg.mailverdict.contract.AiProvider
import com.frederikberg.mailverdict.contract.AiPurpose

/** How the question about an AI provider is put, wherever it is asked; the web app's words. */
object AiProviderWords {
    private val purposeNames =
        mapOf(
            AiPurpose.Spam to "the spam check",
            AiPurpose.Search to "search by meaning",
            AiPurpose.Orders to "collecting your orders",
            AiPurpose.Assistant to "the assistant",
        )

    fun label(provider: AiProvider): String = provider.name ?: provider.address

    fun purposes(provider: AiProvider): String =
        listed(provider.purposes.map { purposeNames[it] ?: "other AI features" })

    /** "OpenAI for the spam check and search by meaning, and Anthropic for the assistant". */
    fun uses(providers: List<AiProvider>): String {
        val uses = providers.map { "${label(it)} for ${purposes(it)}" }
        // A list inside a list needs the comma to be read.
        return if (uses.size == 2) uses.joinToString(", and ") else listed(uses)
    }

    fun question(providers: List<AiProvider>): String =
        "This server uses ${uses(providers)}. May your mail be sent there for that? " +
            "Until you say yes, your mail works without it."

    private fun listed(parts: List<String>): String =
        if (parts.size < 2) parts.joinToString("") else "${parts.dropLast(1).joinToString(", ")} and ${parts.last()}"
}
