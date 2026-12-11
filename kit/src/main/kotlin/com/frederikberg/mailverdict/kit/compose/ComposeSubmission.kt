package com.frederikberg.mailverdict.kit.compose

import com.frederikberg.mailverdict.contract.OutboxCreateRequest
import com.frederikberg.mailverdict.kit.api.OutboxUpload

/** Everything one Send or Save Draft carries, gathered from the composer. */
data class SubmissionInput(
    val accountId: String,
    /** `send` or `draft`. */
    val kind: String,
    val to: List<String>,
    val cc: List<String>,
    val bcc: List<String>,
    val subject: String,
    val document: ComposeDocument,
    /** The HTML of a body reopened unchanged: sent as it was, so formatting the editor cannot show survives. */
    val authoredHtml: String?,
    val quote: ComposeQuote?,
    val quotedText: String,
    val inReplyTo: String?,
    val references: List<String>?,
    val identityId: String?,
    val replacesMessageId: String?,
    val attachments: List<ComposeAttachment>,
    /** Inline images by content id; only the ones [document] still references are sent. */
    val inlineImages: Map<String, ComposeInlineImage> = emptyMap(),
    val idempotencyKey: String,
)

object ComposeSubmission {
    /**
     * The `POST /outbox` body and its files. `body_text` is the document as markdown-flavoured text
     * with the plain-text quote below it, `body_html` the document with the quote wrapper below it
     * (the server requires the text whenever the HTML is set). Picked files are uploaded first, then
     * every inline image the body still references, and `inline_attachment_content_ids` lines up with
     * that list position for position: null for a picked file, the content id for an inline image.
     * An image deleted from the body, or one whose bytes are gone, is neither uploaded nor referenced.
     */
    fun build(input: SubmissionInput): Pair<OutboxCreateRequest, List<OutboxUpload>> {
        val document = withoutMissingImages(input.document, input.inlineImages)
        val empty = document.isEmpty
        val inline = if (empty) emptyList() else document.referencedContentIds.mapNotNull { input.inlineImages[it] }
        val uploads =
            input.attachments.map { OutboxUpload(it.filename, it.contentType, it.data) } +
                inline.map { OutboxUpload(it.filename, it.contentType, it.data) }
        val contentIds =
            if (inline.isEmpty()) null else input.attachments.map { null } + inline.map { it.contentId }
        val html =
            if (input.authoredHtml != null && document == input.document) {
                input.authoredHtml + (input.quote?.let(ComposeHtml::quoteHtml).orEmpty())
            } else {
                ComposeHtmlSerializer.body(document, input.quote)
            }
        val request =
            OutboxCreateRequest(
                accountId = input.accountId,
                kind = input.kind,
                to = input.to,
                cc = input.cc,
                bcc = input.bcc,
                subject = input.subject,
                bodyText = (if (empty) "" else ComposeTextSerializer.text(document).trimEnd()) + input.quotedText,
                bodyHtml = html,
                inReplyTo = input.inReplyTo,
                references = input.references,
                identityId = input.identityId,
                replacesMessageId = input.replacesMessageId,
                inlineAttachmentContentIds = contentIds,
                idempotencyKey = input.idempotencyKey,
            )
        return request to uploads
    }

    private fun withoutMissingImages(
        document: ComposeDocument,
        available: Map<String, ComposeInlineImage>,
    ): ComposeDocument {
        if (document.referencedContentIds.all { it in available }) return document
        return ComposeDocument(
            document.blocks.map { block ->
                block.copy(
                    runs =
                        block.runs.filter {
                            (it.content as? ComposeInline.Image)?.ref?.contentId?.let(available::containsKey)
                                ?: true
                        },
                )
            },
        ).normalized()
    }
}
