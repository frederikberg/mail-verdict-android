package com.frederikberg.mailverdict.kit.assistant

import com.frederikberg.mailverdict.contract.ChipKind
import com.frederikberg.mailverdict.contract.ReceiptRow
import com.frederikberg.mailverdict.contract.ReceiptStatus

/** One line of a receipt: a row on its own, or the rows one call of the assistant made, folded together. */
data class ReceiptLine(
    /** The rows the line stands for, in transcript order. */
    val rows: List<ReceiptRow>,
    /** A single row's own sentence, or the folded one. */
    val sentence: String,
) {
    val isFolded: Boolean get() = rows.size > 1
}

/**
 * How a receipt's rows are shown. One call that files 25 mails writes 25 rows saying the same thing about a
 * different mail; consecutive rows of one call (`call_id`) with the same outcome fold into one line. A failed
 * row never folds: each says what went wrong with its own thing.
 */
object ReceiptLines {
    private val plural =
        mapOf(
            ChipKind.Mail to "mails",
            ChipKind.Thread to "conversations",
            ChipKind.Event to "events",
            ChipKind.Contact to "contacts",
            ChipKind.Order to "orders",
        )

    /** The server writes a mail's subject, an event's title and the like in curly quotes. */
    private val quoted = Regex("“[^”]*”")

    fun of(rows: List<ReceiptRow>): List<ReceiptLine> {
        val lines = mutableListOf<ReceiptLine>()
        var run = mutableListOf<ReceiptRow>()

        fun end() {
            if (run.isNotEmpty()) lines += ReceiptLine(run, sentence(run))
            run = mutableListOf()
        }
        for (row in rows) {
            val previous = run.lastOrNull()
            if (previous != null && foldable(row) && row.callId == previous.callId && row.status == previous.status) {
                run += row
            } else {
                end()
                run += row
                if (!foldable(row)) end()
            }
        }
        end()
        return lines
    }

    private fun foldable(row: ReceiptRow): Boolean = row.callId != null && row.status != ReceiptStatus.Failed

    /**
     * "Moved 25 mails to Newsletters" when every row says the same thing about one thing of a kind, with only
     * its quoted name differing; otherwise the first row's sentence and how many more there are.
     */
    private fun sentence(rows: List<ReceiptRow>): String {
        val first = rows.first()
        if (rows.size == 1) return first.sentence
        val kind = first.chips.singleOrNull()?.kind
        val noun = plural[kind]
        val template = quoted.replaceFirst(first.sentence, "\u0000")
        val same =
            noun != null &&
                template != first.sentence &&
                rows.all {
                    it.chips.singleOrNull()?.kind == kind &&
                        quoted.replaceFirst(it.sentence, "\u0000") == template
                }
        return if (same) {
            template.replace(
                "\u0000",
                "${rows.size} $noun",
            )
        } else {
            "${first.sentence} and ${rows.size - 1} more"
        }
    }
}
