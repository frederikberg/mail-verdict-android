package com.frederikberg.mailverdict.kit.search

import com.frederikberg.mailverdict.kit.format.MailFormat
import java.time.Instant
import java.time.ZoneId

/** A hit prepared for one list row, so the composable only draws. */
data class SearchRowData(
    val id: String,
    val sender: String,
    val date: String,
    val subject: String,
    /** The snippet in order, with the matched words marked; their text carries no markers. */
    val snippet: List<SnippetRun>,
    val isUnread: Boolean,
    val isFlagged: Boolean,
    val hasAttachments: Boolean,
    val isSpam: Boolean,
    val threadCount: Int?,
    /** The sender's display name: what the avatar's initials come from. */
    val avatarName: String,
    /** The sender's lower-cased address; empty when the message carries none. Keys the photo index. */
    val avatarEmail: String,
) {
    /** What the avatar's colour is derived from: the address where there is one, the name otherwise. */
    val avatarIdentity: String get() = avatarEmail.ifEmpty { avatarName }
}

/** A stretch of a snippet; [matched] marks the words the query found. */
data class SnippetRun(
    val text: String,
    val matched: Boolean,
)

object SearchRowFormat {
    fun row(
        hit: SearchHit,
        now: Instant,
        zone: ZoneId,
    ) = SearchRowData(
        id = hit.id,
        sender = senderLabel(hit.fromAddr),
        date = MailFormat.listDate(hit.receivedAt, now, zone),
        subject =
            hit.subject
                ?.trim()
                .orEmpty()
                .ifEmpty { NO_SUBJECT },
        snippet = snippetRuns(hit.snippet),
        isUnread = !hit.isSeen,
        isFlagged = hit.isFlagged,
        hasAttachments = hit.hasAttachments,
        isSpam = hit.verdictIsSpam == true,
        threadCount = hit.threadCount?.takeIf { it > 1 },
        avatarName = MailFormat.senderName(hit.fromAddr),
        avatarEmail = MailFormat.email(hit.fromAddr).trim().lowercase(),
    )

    /**
     * The server marks matched words in a snippet as `**word**`. Anything else, including a lone `**`,
     * stays as text.
     */
    fun snippetRuns(snippet: String?): List<SnippetRun> {
        val text = snippet?.replace(WHITESPACE, " ")?.trim().orEmpty()
        if (text.isEmpty()) return emptyList()
        val runs = ArrayList<SnippetRun>()
        var rest = text
        while (rest.isNotEmpty()) {
            val open = rest.indexOf(MARK)
            val close = if (open >= 0) rest.indexOf(MARK, open + MARK.length) else -1
            if (open < 0 || close < 0) {
                runs += SnippetRun(rest, false)
                break
            }
            if (open > 0) runs += SnippetRun(rest.substring(0, open), false)
            runs += SnippetRun(rest.substring(open + MARK.length, close), true)
            rest = rest.substring(close + MARK.length)
        }
        return runs.filter { it.text.isNotEmpty() }
    }

    /** `"Ada Lovelace" <ada@example.com>` shows as the name; a bare address stays as it is. */
    fun senderLabel(from: String?): String {
        val raw = from?.trim().orEmpty()
        if (raw.isEmpty()) return UNKNOWN_SENDER
        val name =
            raw
                .substringBefore('<')
                .trim()
                .trim('"')
                .trim()
        return name.ifEmpty { raw.removePrefix("<").removeSuffix(">") }
    }

    private const val MARK = "**"
    private val WHITESPACE = Regex("\\s+")
    private const val NO_SUBJECT = "(no subject)"
    private const val UNKNOWN_SENDER = "Unknown sender"
}
