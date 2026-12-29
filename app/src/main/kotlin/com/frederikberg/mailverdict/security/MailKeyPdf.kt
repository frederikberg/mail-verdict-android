package com.frederikberg.mailverdict.security

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.text.StaticLayout
import android.text.TextPaint
import com.frederikberg.mailverdict.kit.unlock.MailKey
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import java.io.ByteArrayOutputStream
import java.io.FileOutputStream
import java.io.IOException

/**
 * One page to print or file away: the key, its code, and what it is for. It is made in memory and written only where the
 * person says.
 */
object MailKeyPdf {
    // A4, in points.
    private const val WIDTH = 595
    private const val HEIGHT = 842
    private const val LEFT = 60f
    private const val CODE = 180f

    fun render(
        mailKey: MailKey,
        title: String,
        words: String,
    ): ByteArray {
        val document = PdfDocument()
        val page = document.startPage(PdfDocument.PageInfo.Builder(WIDTH, HEIGHT, 1).create())
        with(page.canvas) {
            drawText(title, LEFT, 92f, text(28f, Typeface.DEFAULT_BOLD))
            drawText(mailKey.text, LEFT, 146f, text(20f, Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)))
            drawCode(mailKey.compact, LEFT, 180f, CODE)
            save()
            translate(LEFT, 390f)
            StaticLayout.Builder
                .obtain(words, 0, words.length, text(14f, Typeface.DEFAULT), WIDTH - 2 * LEFT.toInt())
                .build()
                .draw(this)
            restore()
        }
        document.finishPage(page)
        return ByteArrayOutputStream().also(document::writeTo).toByteArray().also { document.close() }
    }

    /** The 25 characters and nothing else, as squares rather than a picture, so the code stays sharp on paper. */
    private fun Canvas.drawCode(
        text: String,
        left: Float,
        top: Float,
        size: Float,
    ) {
        val hints = mapOf(EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.Q, EncodeHintType.MARGIN to 0)
        val code = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, hints)
        val cell = size / code.width
        val ink = Paint().apply { color = Color.BLACK }
        for (y in 0 until code.height) {
            for (x in 0 until code.width) {
                if (code[x, y]) {
                    drawRect(
                        left + x * cell,
                        top + y * cell,
                        left + (x + 1) * cell,
                        top + (y + 1) * cell,
                        ink,
                    )
                }
            }
        }
    }

    private fun text(
        size: Float,
        face: Typeface,
    ) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = size
        typeface = face
        color = Color.BLACK
    }
}

/** Hands the page to the system's print dialog, and says once whether anything was printed. */
class MailKeyPrintAdapter(
    private val name: String,
    private val pdf: ByteArray,
    private val onFinished: () -> Unit,
) : PrintDocumentAdapter() {
    override fun onLayout(
        oldAttributes: PrintAttributes?,
        newAttributes: PrintAttributes,
        cancellationSignal: CancellationSignal,
        callback: LayoutResultCallback,
        extras: Bundle?,
    ) {
        val info =
            PrintDocumentInfo
                .Builder("$name.pdf")
                .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                .setPageCount(1)
                .build()
        callback.onLayoutFinished(info, oldAttributes != newAttributes)
    }

    override fun onWrite(
        pages: Array<out PageRange>,
        destination: ParcelFileDescriptor,
        cancellationSignal: CancellationSignal,
        callback: WriteResultCallback,
    ) {
        try {
            FileOutputStream(destination.fileDescriptor).use { it.write(pdf) }
            callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
        } catch (e: IOException) {
            callback.onWriteFailed(e.message)
        }
    }

    override fun onFinish() = onFinished()
}
