package com.frederikberg.mailverdict.kit.calendar

import java.net.URI

/** Web links inside an event's plain-text location or notes, and the one among them that joins a video meeting. */
object EventLinks {
    sealed interface Part {
        data class Text(
            val text: String,
        ) : Part

        data class Url(
            val url: String,
        ) : Part
    }

    data class MeetingLink(
        val url: String,
        val label: String,
    )

    private val url = Regex("""\bhttps?://[^\s<>"]+""", RegexOption.IGNORE_CASE)

    /** Punctuation a sentence glues onto a link, which is not part of it. */
    private const val TRAILING = ".,;:!?)]'}"

    /** The text cut into plain runs and links, in order. */
    fun split(text: String): List<Part> {
        val parts = mutableListOf<Part>()
        var last = 0
        for (match in url.findAll(text)) {
            var end = match.range.last + 1
            while (end > match.range.first && text[end - 1] in TRAILING) end--
            if (match.range.first > last) parts += Part.Text(text.substring(last, match.range.first))
            parts += Part.Url(text.substring(match.range.first, end))
            last = end
        }
        if (last < text.length) parts += Part.Text(text.substring(last))
        return parts
    }

    private class Service(
        val domains: List<String>,
        val label: String,
    )

    private val services =
        listOf(
            Service(listOf("meet.google.com"), "Join Google Meet"),
            Service(listOf("zoom.us"), "Join Zoom meeting"),
            Service(listOf("teams.microsoft.com", "teams.live.com"), "Join Teams meeting"),
            Service(listOf("webex.com"), "Join Webex meeting"),
            Service(listOf("meet.jit.si"), "Join Jitsi meeting"),
            Service(listOf("whereby.com"), "Join Whereby meeting"),
        )

    /** The first video-meeting link in [texts], matched on its host or a subdomain of it, never a lookalike. */
    fun meetingLink(texts: List<String?>): MeetingLink? {
        for (text in texts.filterNotNull()) {
            for (part in split(text)) {
                if (part !is Part.Url) continue
                val host = runCatching { URI(part.url).host }.getOrNull()?.lowercase() ?: continue
                val service =
                    services.firstOrNull { service ->
                        service.domains.any { host == it || host.endsWith(".$it") }
                    } ?: continue
                return MeetingLink(part.url, service.label)
            }
        }
        return null
    }
}
