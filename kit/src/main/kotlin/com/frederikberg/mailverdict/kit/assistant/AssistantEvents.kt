package com.frederikberg.mailverdict.kit.assistant

import com.frederikberg.mailverdict.contract.AssistantChatDeletedEvent
import com.frederikberg.mailverdict.contract.AssistantChatEvent
import com.frederikberg.mailverdict.contract.AssistantItemEvent
import com.frederikberg.mailverdict.contract.AssistantNotesEvent
import com.frederikberg.mailverdict.contract.AssistantSecretsEvent
import com.frederikberg.mailverdict.contract.ContractJson
import com.frederikberg.mailverdict.contract.SseEventName
import com.frederikberg.mailverdict.kit.live.LiveEvent
import com.frederikberg.mailverdict.kit.live.LiveInvalidation
import kotlinx.serialization.KSerializer

/** One `assistant.*` event with its payload decoded, or [Unreadable] when the payload is not the published shape. */
sealed interface AssistantEvent {
    data class Chat(
        val payload: AssistantChatEvent,
    ) : AssistantEvent

    data class ChatDeleted(
        val payload: AssistantChatDeletedEvent,
    ) : AssistantEvent

    data class Item(
        val payload: AssistantItemEvent,
    ) : AssistantEvent

    data class Secrets(
        val payload: AssistantSecretsEvent,
    ) : AssistantEvent

    data class Notes(
        val payload: AssistantNotesEvent,
    ) : AssistantEvent

    /** A payload that did not decode: the store reads again rather than dropping the change. */
    data object Unreadable : AssistantEvent

    companion object {
        fun from(invalidation: LiveInvalidation.Assistant): AssistantEvent {
            fun <T> decode(
                serializer: KSerializer<T>,
                wrap: (T) -> AssistantEvent,
            ): AssistantEvent =
                runCatching { ContractJson.decodeFromString(serializer, invalidation.data) }
                    .map(wrap)
                    .getOrDefault(Unreadable)
            return when (invalidation.name) {
                SseEventName.AssistantChat -> decode(AssistantChatEvent.serializer(), ::Chat)
                SseEventName.AssistantChatDeleted -> decode(AssistantChatDeletedEvent.serializer(), ::ChatDeleted)
                SseEventName.AssistantItem -> decode(AssistantItemEvent.serializer(), ::Item)
                SseEventName.AssistantSecrets -> decode(AssistantSecretsEvent.serializer(), ::Secrets)
                SseEventName.AssistantNotes -> decode(AssistantNotesEvent.serializer(), ::Notes)
                else -> Unreadable
            }
        }
    }
}

/** What a batch of live events asks of an assistant store: the decoded assistant events, and whether to read everything again. */
internal class AssistantBatch(
    val events: List<AssistantEvent>,
    val resync: Boolean,
) {
    companion object {
        fun of(batch: List<LiveEvent>): AssistantBatch =
            AssistantBatch(
                events =
                    batch.mapNotNull {
                        (it.invalidation as? LiveInvalidation.Assistant)?.let(
                            AssistantEvent::from,
                        )
                    },
                resync = batch.any { it.invalidation is LiveInvalidation.Resync },
            )
    }
}
