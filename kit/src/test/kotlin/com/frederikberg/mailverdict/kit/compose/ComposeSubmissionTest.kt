package com.frederikberg.mailverdict.kit.compose

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ComposeSubmissionTest {
    private fun input(
        document: ComposeDocument,
        attachments: List<ComposeAttachment> = emptyList(),
        images: List<ComposeInlineImage> = emptyList(),
    ) = SubmissionInput(
        accountId = "a1",
        kind = "send",
        to = listOf("a@b.test"),
        cc = emptyList(),
        bcc = emptyList(),
        subject = "S",
        document = document,
        authoredHtml = null,
        quote = null,
        quotedText = "",
        inReplyTo = null,
        references = null,
        identityId = null,
        replacesMessageId = null,
        attachments = attachments,
        inlineImages = images.associateBy { it.contentId },
        idempotencyKey = "k",
    )

    private fun image(id: String) = ComposeInlineImage(id, "$id.png", "image/png", id.toByteArray())

    private fun imageRun(id: String) = ComposeRun(ComposeInline.Image(ComposeImageRef(id)))

    /** The server pairs `inline_attachment_content_ids` with the uploaded files by position, so a misalignment attaches a picked file as an inline image or the other way round. */
    @Test
    fun uploadsAndContentIdsLineUpPositionForPosition() {
        val file = ComposeAttachment("report.pdf", "application/pdf", "pdf".toByteArray())
        val document =
            ComposeDocument(
                listOf(
                    ComposeBlock(runs = listOf(imageRun("second"))),
                    ComposeBlock(runs = listOf(ComposeRun.text("x"), imageRun("first"))),
                ),
            )
        val (request, uploads) =
            ComposeSubmission.build(
                input(document, listOf(file), listOf(image("first"), image("second"), image("deleted"))),
            )
        assertEquals(listOf("report.pdf", "second.png", "first.png"), uploads.map { it.filename })
        assertEquals(listOf(null, "second", "first"), request.inlineAttachmentContentIds)
        assertTrue(request.bodyHtml!!.contains("src=\"cid:second\""))
    }

    /** A body referencing an image whose bytes are gone must not send a `cid:` nothing resolves. */
    @Test
    fun anImageWithoutBytesIsNeitherReferencedNorUploaded() {
        val document = ComposeDocument(listOf(ComposeBlock(runs = listOf(ComposeRun.text("hi"), imageRun("gone")))))
        val (request, uploads) = ComposeSubmission.build(input(document))
        assertTrue(uploads.isEmpty())
        assertNull(request.inlineAttachmentContentIds)
        assertEquals("<p>hi</p>", request.bodyHtml)
    }
}
