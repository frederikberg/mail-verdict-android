package com.frederikberg.mailverdict.kit.assistant

import com.frederikberg.mailverdict.contract.Chip
import com.frederikberg.mailverdict.contract.ChipKind
import com.frederikberg.mailverdict.kit.contacts.ConnectionPage

/**
 * Where tapping a chip leads. A missing thing, a kind this app does not know and a kind with nothing to
 * show on a phone lead nowhere, and the chip is then drawn as its label only.
 */
sealed interface ChipTarget {
    /** A message, opened in the reader; a conversation chip names one of its messages. */
    data class Message(
        val messageId: String,
    ) : ChipTarget

    /** A small read-only sheet of the event: the chip already carries enough to draw its first lines. */
    data class Event(
        val chip: Chip,
    ) : ChipTarget

    data class Contact(
        val contactId: String,
    ) : ChipTarget

    data class Order(
        val orderId: String,
    ) : ChipTarget

    /** A rule, shown as its sentence, with the way into the rules page. */
    data class Rule(
        val stageId: String,
        val sentence: String?,
    ) : ChipTarget

    data class Folder(
        val accountId: String,
        val folderId: String,
        val name: String,
    ) : ChipTarget

    data class Account(
        val accountId: String,
    ) : ChipTarget

    /** A web address, shown before it is opened. */
    data class Link(
        val url: String,
    ) : ChipTarget

    /** A page of the calendar and contacts areas, where those are part of the app ([com.frederikberg.mailverdict.kit.contacts.Connections.page]). */
    data class Page(
        val page: ConnectionPage,
    ) : ChipTarget

    data object None : ChipTarget

    companion object {
        fun of(chip: Chip): ChipTarget {
            if (chip.missing) return None
            return when (chip.kind) {
                ChipKind.Mail, ChipKind.Thread -> Message(chip.id)
                ChipKind.Event -> Event(chip)
                ChipKind.Contact -> Contact(chip.id)
                ChipKind.Order -> Order(chip.id)
                ChipKind.Rule -> Rule(chip.id, chip.detail)
                ChipKind.Folder -> chip.accountId?.let { Folder(it, chip.id, chip.label) } ?: None
                // A calendar and contacts server has no screen on the phone.
                ChipKind.Account -> if (chip.dav) None else Account(chip.id)
                ChipKind.Link -> chip.url?.takeIf(AssistantMarkdown::isSafeLink)?.let(::Link) ?: None
                else -> None
            }
        }
    }
}
