package com.frederikberg.mailverdict.kit.reader

import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode

/** The page one message body is drawn in, and the colour the web view paints before the page does. */
data class ReaderPage(
    val html: String,
    val background: String,
)

/**
 * Builds the document a message body is shown in. The server has already sanitized the HTML, so this
 * adds only what presentation needs: the scheme an adaptive body is drawn in, a stylesheet that keeps
 * images and tables inside the screen, the first reply quote folded behind a toggle that needs no script,
 * and phone numbers in the text made into `tel:` links.
 *
 * An adaptive body carries its own colours, each paired with a dark counterpart, and draws one or the
 * other by the `--mv-flow` variable set on the page here; it holds no `prefers-color-scheme` rule, so
 * the web view's own idea of the scheme plays no part. Any other body is drawn as written on white, the
 * one canvas every sender's design is made for.
 */
object ReaderDocument {
    private const val LIGHT_CANVAS = "#ffffff"
    private const val DARK_CANVAS = "#09090b"

    fun page(
        body: ReaderBody.Html,
        scheme: MailScheme,
    ): ReaderPage {
        val content = linkPhoneNumbers(collapseReplyQuote(body.html))
        val adaptive = body.isAdaptive
        val html =
            "<!doctype html><html><head><meta charset=\"utf-8\">" +
                "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">" +
                "<style>${if (adaptive) adaptiveCss(scheme) else plainCss}</style></head><body>$content</body></html>"
        val background = if (adaptive && scheme == MailScheme.Dark) DARK_CANVAS else LIGHT_CANVAS
        return ReaderPage(html, background)
    }

    /** Class names mail clients give a reply's quoted original (Gmail, Thunderbird, Yahoo, ProtonMail); never a generic "quote", which an editorial pull-quote carries. */
    private val replyQuoteClass =
        Regex("""\b(?:gmail_quote|moz-cite-prefix|yahoo_quoted|protonmail_quote)\b""", RegexOption.IGNORE_CASE)
    private const val ANCESTOR_DEPTH = 2

    /** Wraps the first reply quote in a collapsed `<details>`; every other part of the body is left exactly as the server sent it. */
    fun collapseReplyQuote(html: String): String {
        if (!html.contains("blockquote", ignoreCase = true)) return html
        val document = Jsoup.parseBodyFragment(html)
        document.outputSettings().prettyPrint(false)
        val quote =
            document.body().select("blockquote").firstOrNull { isReplyQuote(it, document.body()) } ?: return html
        quote.before(
            "<details class=\"mv-quote\"><summary class=\"mv-quote-toggle\">&bull;&bull;&bull;</summary></details>",
        )
        val details = quote.previousElementSibling() ?: return html
        details.appendChild(quote)
        return document.body().html()
    }

    /** Text never inside a link already, a script or a stylesheet. */
    private val skippedParents = setOf("a", "script", "style", "title", "textarea")

    /** Wraps each phone number of the body's text in a `tel:` link; the markup around it is left as the server sent it. */
    fun linkPhoneNumbers(html: String): String {
        if (html.count(Char::isDigit) < 7) return html
        val document = Jsoup.parseBodyFragment(html)
        document.outputSettings().prettyPrint(false)
        val texts = mutableListOf<TextNode>()
        document.body().traverse { node: Node, _: Int ->
            if (node is TextNode && !node.insideSkipped()) texts += node
        }
        var changed = false
        for (node in texts) {
            val text = node.wholeText
            val phones = PhoneNumbers.find(text)
            if (phones.isEmpty()) continue
            changed = true
            var at = 0
            for (phone in phones) {
                if (phone.start > at) node.before(TextNode(text.substring(at, phone.start)))
                node.before(Element("a").attr("href", phone.url).appendText(text.substring(phone.start, phone.end)))
                at = phone.end
            }
            if (at < text.length) node.before(TextNode(text.substring(at)))
            node.remove()
        }
        return if (changed) document.body().html() else html
    }

    private fun Node.insideSkipped(): Boolean {
        var parent = parentNode()
        while (parent != null) {
            if (parent is Element && parent.normalName() in skippedParents) return true
            parent = parent.parentNode()
        }
        return false
    }

    private fun isReplyQuote(
        blockquote: Element,
        root: Element,
    ): Boolean {
        if (blockquote.attr("type").equals("cite", ignoreCase = true)) return true
        var node: Element? = blockquote
        var depth = 0
        while (node != null && node !== root && depth <= ANCESTOR_DEPTH) {
            if (replyQuoteClass.containsMatchIn(node.className())) return true
            node = node.parent()
            depth++
        }
        return false
    }

    /** Layout only: what keeps a mail inside the screen, the same for both forms of a body. */
    private val layoutCss =
        """
        html, body { margin: 0; padding: 0; }
        body {
          padding: 0 16px;
          font: 16px/1.55 sans-serif;
          word-wrap: break-word;
          overflow-wrap: break-word;
        }
        img { max-width: 100%; height: auto; }
        table { max-width: 100%; border-collapse: collapse; }
        td, th { padding: 4px 8px; }
        blockquote { border-left-width: 3px; border-left-style: solid; margin: 0.5em 0; padding: 0.25em 1em; }
        pre { padding: 8px 12px; border-radius: 4px; overflow-x: auto; font-size: 13px; }
        hr { border-style: none; border-top-style: solid; border-top-width: 1px; margin: 1em 0; }
        details.mv-quote > summary {
          list-style: none; display: inline-block; padding: 0.1em 0.9em; border-radius: 999px; margin: 0.4em 0;
        }
        details.mv-quote > summary::-webkit-details-marker { display: none; }
        """.trimIndent()

    /** A body as written, on white, with the default colours a mail without its own is written against. */
    private val plainCss =
        layoutCss + "\n" +
            """
            body { color: #18181b; background: $LIGHT_CANVAS; }
            a { color: #2563eb; }
            blockquote { border-left-color: #d4d4d8; color: #71717a; }
            pre { background: #f4f4f5; }
            hr { border-top-color: #e4e4e7; }
            details.mv-quote > summary { background: #e4e4e7; color: #3f3f46; }
            """.trimIndent()

    /**
     * An adaptive body in [scheme]. Its default colours for text, links, quotes, code and rules come with
     * the body, in the server's own stylesheet, so nothing here sets them; only the margin around the body
     * and the quote toggle, which the server never sees, are given a pair of their own.
     */
    private fun adaptiveCss(scheme: MailScheme): String =
        """
        :root { --mv-flow: ${scheme.name.lowercase()}; color-scheme: var(--mv-flow); }
        body { color: light-dark(#18181b, #f4f4f5); background: light-dark($LIGHT_CANVAS, $DARK_CANVAS); }
        details.mv-quote > summary { background: light-dark(#e4e4e7, #3f3f46); color: light-dark(#3f3f46, #e4e4e7); }
        """.trimIndent() + "\n" + layoutCss
}
