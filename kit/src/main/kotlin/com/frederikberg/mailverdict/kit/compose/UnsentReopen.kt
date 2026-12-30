package com.frederikberg.mailverdict.kit.compose

import com.frederikberg.mailverdict.contract.UnsentMessageResponse
import com.frederikberg.mailverdict.kit.format.MailFormat
import com.frederikberg.mailverdict.kit.net.ApiError
import java.io.IOException
import java.util.UUID

/**
 * Takes a message the server gave up on back to the phone: its text and files become a mail kept here, which the
 * composer then opens like any other. Nothing is kept unless every file that is still there came along.
 */
class UnsentReopen(
    private val backend: ComposerBackend,
    private val recovery: ComposeRecovery,
) {
    sealed interface Result {
        /** The kept mail to open. */
        data class Ready(
            val id: String,
        ) : Result

        data class Failed(
            val message: String,
        ) : Result
    }

    suspend fun takeUp(outboxId: String): Result {
        // Taken up before and put aside: what was written since then counts.
        recovery.all().firstOrNull { it.outboxId == outboxId }?.let { return Result.Ready(it.id) }
        return try {
            val row = backend.unsent(outboxId)
            val id = "outbox-$outboxId"
            recovery.write(id, contentOf(row, outboxId), isKnown = true)
            Result.Ready(id)
        } catch (e: ApiError) {
            Result.Failed(
                when {
                    e.statusCode == NOT_FOUND -> GONE
                    e is ApiError.Detail && e.statusCode == CONFLICT -> e.detail
                    else -> "$NOT_OPENED ${e.userMessage}"
                },
            )
        } catch (_: IOException) {
            Result.Failed("$NOT_OPENED This phone has no room to keep it.")
        }
    }

    private suspend fun contentOf(
        row: UnsentMessageResponse,
        outboxId: String,
    ): RecoveryContent {
        val book = AddressBook(backend.accounts(), backend.identities())
        val every = IdentityRules.pickable(book.accounts, book.identities)
        val sentAs = ComposeAddresses.email(row.fromAddr.orEmpty())
        val from =
            every.firstOrNull { it.accountId == row.accountId && it.address.equals(sentAs, ignoreCase = true) }
                ?: IdentityRules.defaultAddress(every, row.accountId)

        val parsed = row.bodyHtml?.let { ComposeHtml.split(it) }
        val authored = parsed?.let { ComposeHtmlParser.parse(it.first) }
        val quote = parsed?.second
        val document = authored?.document ?: ComposeDocument.fromText(row.bodyText.orEmpty())
        val quotedText =
            quote
                ?.let {
                    ComposeReply
                        .draftQuotedText(row.bodyText, it.attribution)
                        .ifEmpty { ComposeReply.quotedPlainText(it) }
                }.orEmpty()

        val shown = document.referencedContentIds.toSet()
        val files = mutableListOf<ComposeAttachment>()
        val images = authored?.images.orEmpty().toMutableList()
        val missing = mutableListOf<String>()
        for (summary in row.attachments) {
            val name = summary.filename ?: "attachment"
            try {
                val raw = backend.unsentAttachment(outboxId, summary.id)
                val type = summary.contentType ?: raw.contentType
                val contentId = summary.contentId
                if (contentId != null && contentId in shown) {
                    images += ComposeInlineImage(contentId, name, type, raw.data)
                } else {
                    files += ComposeAttachment(name, type, raw.data)
                }
            } catch (e: ApiError) {
                if (e.statusCode != NOT_FOUND) throw e
                missing += name
            }
        }
        return RecoveryContent(
            to = row.to,
            cc = row.cc.orEmpty(),
            bcc = row.bcc.orEmpty(),
            names =
                (row.to + row.cc.orEmpty())
                    .filter { '<' in it }
                    .associate { ComposeAddresses.email(it).lowercase() to MailFormat.senderName(it) },
            subject = row.subject.orEmpty(),
            document = document,
            quote = quote,
            quotedText = quotedText,
            attachments = files,
            inlineImages = images,
            unrestored = missing,
            origin =
                when {
                    row.replacesMessageId != null -> {
                        ComposeOrigin(ComposeOrigin.Kind.Draft, row.replacesMessageId)
                    }

                    row.inReplyTo != null -> {
                        ComposeOrigin(ComposeOrigin.Kind.Reply)
                    }

                    else -> {
                        ComposeOrigin()
                    }
                },
            from = from,
            accountId = row.accountId,
            inReplyTo = row.inReplyTo,
            references = row.references,
            replacesMessageId = row.replacesMessageId,
            // Not the key it was sent with: under that one the server answers with the message it gave up.
            sendKey = UUID.randomUUID().toString(),
            outboxId = outboxId,
            mayHaveArrived = row.mayHaveBeenSent,
        )
    }

    private companion object {
        const val NOT_FOUND = 404
        const val CONFLICT = 409
        const val GONE = "This message is not on the server any more."
        const val NOT_OPENED = "Could not open the message."
    }
}
