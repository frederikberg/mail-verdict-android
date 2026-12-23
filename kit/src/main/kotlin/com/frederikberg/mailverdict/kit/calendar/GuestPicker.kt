package com.frederikberg.mailverdict.kit.calendar

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Picking an event's guests: every pick and every removal reaches the event at once, so however the person
 * leaves (Done, Back, a swipe down) what they picked is on it. A removed guest comes back with Undo, and an
 * address still in the field when Done is pressed is added, not dropped. Nothing is mailed here: that is asked
 * when the event is saved. The iPhone kit's `MVGuestPicker`.
 */
class GuestPicker(
    guests: List<EventForm.Guest>,
    private val onChange: (List<EventForm.Guest>) -> Unit,
) {
    /** A guest just removed and where they stood. */
    data class Removed(
        val guest: EventForm.Guest,
        val index: Int,
    )

    data class State(
        val guests: List<EventForm.Guest>,
        val removed: Removed? = null,
    )

    private val _state = MutableStateFlow(State(guests))
    val state: StateFlow<State> = _state.asStateFlow()

    val guests: List<EventForm.Guest> get() = _state.value.guests

    fun add(guest: EventForm.Guest) {
        val now = _state.value
        if (now.guests.any { it.id == guest.id }) {
            _state.value = now.copy(removed = null)
            return
        }
        _state.value = State(now.guests + guest)
        onChange(guests)
    }

    fun remove(guest: EventForm.Guest) {
        val now = _state.value
        val index = now.guests.indexOfFirst { it.id == guest.id }.takeIf { it >= 0 } ?: return
        _state.value = State(now.guests.filterIndexed { i, _ -> i != index }, Removed(now.guests[index], index))
        onChange(guests)
    }

    fun undoRemoval() {
        val now = _state.value
        val removed = now.removed ?: return
        if (now.guests.any { it.id == removed.guest.id }) {
            _state.value = now.copy(removed = null)
            return
        }
        val list = now.guests.toMutableList().apply { add(minOf(removed.index, size), removed.guest) }
        _state.value = State(list)
        onChange(guests)
    }

    /** Done: an address still in the field is added before the picker goes. Answers whether it was, so the field can be emptied. */
    fun finish(
        query: String,
        known: List<String>,
    ): Boolean {
        val typed = typedAddress(query, known) ?: return false
        add(EventForm.Guest(typed))
        return true
    }

    companion object {
        /** What was typed, when it reads as an address none of [known] (the suggestions shown) holds. */
        fun typedAddress(
            query: String,
            known: List<String>,
        ): String? {
            val text = query.trim()
            if ('@' !in text || '.' !in text || ' ' in text) return null
            if (known.any { it.equals(text, ignoreCase = true) }) return null
            return text
        }
    }
}
