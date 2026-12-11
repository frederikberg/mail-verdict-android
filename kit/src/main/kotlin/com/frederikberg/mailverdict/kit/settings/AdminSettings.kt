package com.frederikberg.mailverdict.kit.settings

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

/** A server-wide settings category only an administrator reads or changes. */
enum class AdminSettingsCategory(
    val id: String,
    val title: String,
    /** One line saying which mail the category's model reads: the provider is chosen here, so what it sees is stated here. */
    val privacyNote: String? = null,
) {
    Orders(
        "orders",
        "Orders",
        "Matching reads each mail that passes the first filter; writing reads only mail already in an order, its " +
            "attachments and files added on purpose.",
    ),
    Ai("ai", "Spam Verdicts", "Reads every incoming mail to judge spam."),
    Assistant(
        "assistant",
        "Rule Assistant",
        "Reads the open mail and the subjects and senders of the account's newest mails.",
    ),
    Semantic("semantic", "Semantic Search", "Embeds every mail for search by meaning."),
    Retry("retry", "Retry"),
    Pipeline("pipeline", "Pipeline"),
    ;

    companion object {
        fun byId(id: String): AdminSettingsCategory? = entries.firstOrNull { it.id == id }
    }
}

/** The model providers whose API key the `ai` category holds; each key is write-only. */
enum class SettingsProvider(
    val id: String,
    val label: String,
) {
    Anthropic("anthropic", "Anthropic"),
    OpenAi("openai", "OpenAI"),
    Custom("custom", "Custom (OpenAI-compatible)"),
    ;

    val keyField: String get() = "${id}_api_key"
    val configuredField: String get() = "${id}_api_key_configured"
    val hintField: String get() = "${id}_api_key_hint"
}

/** What the server says of one provider's key; the key itself is never sent back. */
data class ProviderKeyStatus(
    val configured: Boolean,
    val hint: String?,
)

/** One setting of a generic category form, typed by the JSON value the server sent. */
sealed interface AdminValue {
    data class Flag(
        val on: Boolean,
    ) : AdminValue

    data class Whole(
        val number: Long,
    ) : AdminValue

    data class Fraction(
        val number: Double,
    ) : AdminValue

    data class Text(
        val text: String,
    ) : AdminValue

    /** An object or array, edited as one block of JSON text. */
    data class Structure(
        val json: String,
    ) : AdminValue

    data object Unset : AdminValue

    /** The value to send for this setting, or null for a [Structure] whose text is not JSON. */
    fun toJson(): JsonElement? =
        when (this) {
            is Flag -> JsonPrimitive(on)
            is Whole -> JsonPrimitive(number)
            is Fraction -> JsonPrimitive(number)
            is Text -> JsonPrimitive(text)
            is Structure -> runCatching { Json.parseToJsonElement(json) }.getOrNull()
            Unset -> JsonNull
        }

    companion object {
        fun of(element: JsonElement): AdminValue =
            when (element) {
                JsonNull -> Unset
                is JsonPrimitive ->
                    when {
                        element.isString -> Text(element.content)
                        element.booleanOrNull != null -> Flag(element.booleanOrNull == true)
                        // The literal tells `1` from `1.0`, which a parsed number would not.
                        element.content.toLongOrNull() != null -> Whole(element.content.toLong())
                        else -> element.content.toDoubleOrNull()?.let(::Fraction) ?: Text(element.content)
                    }
                else -> Structure(PRETTY.encodeToString(JsonElement.serializer(), element))
            }

        private val PRETTY = Json { prettyPrint = true }
    }
}

data class AdminField(
    val key: String,
    val value: AdminValue,
) {
    val label: String get() = AdminSettingsLabels.label(key)

    /** A key's value is a secret when its name says so; the control hides what is typed. */
    val isSecret: Boolean
        get() = key.lowercase().let { "key" in it || "password" in it || "secret" in it }
}

/**
 * The generic form of one category: the fields the server sent, labelled keys first in a fixed order and
 * then every other key alphabetically, minus what is computed or managed by the server and never typed in.
 */
object AdminSettingsForm {
    /** Keys the server computes on every read or manages itself, which a form must never offer as an editable field. */
    private fun excluded(category: AdminSettingsCategory): Set<String> =
        when (category) {
            AdminSettingsCategory.Ai ->
                SettingsProvider.entries.flatMap { listOf(it.configuredField, it.hintField) }.toSet()
            AdminSettingsCategory.Semantic -> setOf("active_model", "active_provider", "active_base_url")
            else -> emptySet()
        }

    fun fields(
        category: AdminSettingsCategory,
        values: JsonObject,
    ): List<AdminField> {
        val shown = values.filterKeys { it != "id" && it != "category" && it !in excluded(category) }
        val labelled = AdminSettingsLabels.order.filter { it in shown }
        val others = shown.keys.filter { it !in AdminSettingsLabels.order }.sorted()
        return (labelled + others).map { AdminField(it, AdminValue.of(shown.getValue(it))) }
    }

    /** The key status of each provider, from the `{provider}_api_key_configured` and `_hint` pair the `ai` category carries. */
    fun providerStatus(values: JsonObject): Map<SettingsProvider, ProviderKeyStatus> =
        SettingsProvider.entries.associateWith { provider ->
            ProviderKeyStatus(
                configured = (values[provider.configuredField] as? JsonPrimitive)?.booleanOrNull == true,
                hint = (values[provider.hintField] as? JsonPrimitive)?.takeIf { it.isString }?.content,
            )
        }

    /** Whether [text] is a JSON document an editor may save. */
    fun isJson(text: String): Boolean = runCatching { Json.parseToJsonElement(text) }.isSuccess
}
