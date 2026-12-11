package com.frederikberg.mailverdict.kit.assistant

import com.frederikberg.mailverdict.contract.Chip
import com.frederikberg.mailverdict.contract.ChipKind
import com.frederikberg.mailverdict.contract.ReceiptRow
import com.frederikberg.mailverdict.contract.ReceiptStatus
import org.junit.Assert.assertEquals
import org.junit.Test

class ReceiptLinesTest {
    private fun moved(
        id: String,
        subject: String,
        call: String?,
        folder: String = "Newsletters",
        status: ReceiptStatus = ReceiptStatus.Ok,
    ) = ReceiptRow(
        id = id,
        sentence = "Moved “$subject” to $folder",
        chips = listOf(Chip(ChipKind.Mail, "m-$id", subject)),
        status = status,
        at = "2026-12-11T14:00:00+00:00",
        callId = call,
    )

    @Test
    fun rowsOfOneCallFoldIntoOneLineAndEveryRowStaysOnExactlyOneLine() {
        val rows =
            listOf(
                moved("a", "Deals", "c1"),
                moved("b", "Week 49", "c1"),
                moved("c", "Sale", "c1"),
                moved("d", "Broken", "c1", status = ReceiptStatus.Failed),
                moved("e", "Late deal", "c2"),
                moved("f", "Old", null),
                moved("g", "Older", null),
            )

        val lines = ReceiptLines.of(rows)

        assertEquals(
            listOf(
                "Moved 3 mails to Newsletters" to "abc",
                "Moved “Broken” to Newsletters" to "d",
                "Moved “Late deal” to Newsletters" to "e",
                "Moved “Old” to Newsletters" to "f",
                "Moved “Older” to Newsletters" to "g",
            ),
            lines.map { line -> line.sentence to line.rows.joinToString("") { it.id } },
        )
    }

    @Test
    fun oneCallSayingDifferentThingsFoldsUnderItsFirstSentence() {
        val rows = listOf(moved("a", "Deals", "c1"), moved("b", "Invoice", "c1", folder = "Receipts"))

        assertEquals(listOf("Moved “Deals” to Newsletters and 1 more"), ReceiptLines.of(rows).map { it.sentence })
    }
}
