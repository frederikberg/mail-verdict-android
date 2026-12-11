package com.frederikberg.mailverdict.kit.assistant

import com.frederikberg.mailverdict.contract.AssistantItem

/**
 * The items of one chat as the app holds them: one copy per id, always the one with the higher
 * version, in transcript order. A read and the live stream can deliver the same item in either order;
 * whichever is newer wins, so a slow read never puts back an item the stream already moved on from.
 */
data class AssistantTranscript(
    private val byId: Map<String, AssistantItem> = emptyMap(),
) {
    /** Transcript order: by `seq`, the server's place for each item. */
    val items: List<AssistantItem> by lazy { byId.values.sortedBy { it.seq } }

    /** The smallest `seq` held, which is where paging back continues; null while empty. */
    val oldestSeq: Int? get() = byId.values.minOfOrNull { it.seq }

    /** The highest version among the items held. */
    val newestVersion: Int get() = byId.values.maxOfOrNull { it.version } ?: 0

    operator fun get(id: String): AssistantItem? = byId[id]

    fun merge(incoming: Collection<AssistantItem>): AssistantTranscript {
        if (incoming.isEmpty()) return this
        val next = byId.toMutableMap()
        for (item in incoming) {
            val held = next[item.id]
            if (held == null || item.version >= held.version) next[item.id] = item
        }
        return AssistantTranscript(next)
    }

    fun merge(item: AssistantItem): AssistantTranscript = merge(listOf(item))
}
