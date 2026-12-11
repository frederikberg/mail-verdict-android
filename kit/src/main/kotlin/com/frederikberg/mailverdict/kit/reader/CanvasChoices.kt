package com.frederikberg.mailverdict.kit.reader

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Where the per-message canvas choices are kept between runs. */
interface CanvasChoiceStorage {
    /** Oldest first. */
    fun load(): List<Pair<String, Canvas>>

    fun save(choices: List<Pair<String, Canvas>>)
}

object NoCanvasChoiceStorage : CanvasChoiceStorage {
    override fun load(): List<Pair<String, Canvas>> = emptyList()

    override fun save(choices: List<Pair<String, Canvas>>) = Unit
}

/**
 * The dark or light canvas someone chose for one message's HTML body. Kept per message rather than
 * per sender, as on the web: whether dark rendering looks right is a property of one message's own
 * markup. Capped, so the record cannot grow with the mailbox.
 */
class CanvasChoices(
    private val storage: CanvasChoiceStorage,
) {
    private val _choices = MutableStateFlow(storage.load().takeLast(CAPACITY).toMap())

    /** Message id to the canvas chosen for it; a message absent here uses [ReaderDocument.pickCanvas]. */
    val choices: StateFlow<Map<String, Canvas>> = _choices.asStateFlow()

    /** Switches [messageId] to the other canvas from the one it shows now. */
    @Synchronized
    fun toggle(
        messageId: String,
        showing: Canvas,
    ) {
        val next = if (showing == Canvas.Dark) Canvas.Light else Canvas.Dark
        val entries = (_choices.value - messageId).toList() + (messageId to next)
        val kept = entries.takeLast(CAPACITY)
        _choices.value = kept.toMap()
        storage.save(kept)
    }

    companion object {
        const val CAPACITY = 2000
    }
}
