package com.frederikberg.mailverdict.kit.reader

import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/** Where a find match lies in an HTML page, in the page's own CSS pixels from the top of the document. */
data class MatchBounds(
    val top: Float,
    val height: Float,
)

/**
 * Finds where the web view's find put its active match. The web view only reports which match is
 * active, and a web view as tall as its page has nothing to scroll, so the position is read from the
 * page: the script selects the same match with the page's own text search (same engine, same order
 * and case rules as the web view's find) and reports the selection's box, then clears the selection.
 */
object HtmlFindLocator {
    /** A script evaluating to `[top, height]` of the [ordinal]-th (from 0) match of [query], or `null` when there is none. */
    fun script(
        query: String,
        ordinal: Int,
    ): String {
        val literal = Json.encodeToString(String.serializer(), query)
        return "(function(q,n){var s=window.getSelection();s.removeAllRanges();var ok=true;" +
            "for(var i=0;i<=n&&ok;i++){ok=window.find(q,false,false,false);}" +
            "var r=null;if(ok&&s.rangeCount>0){var b=s.getRangeAt(0).getBoundingClientRect();" +
            "r=[b.top+window.pageYOffset,b.height];}" +
            "s.removeAllRanges();return r;})($literal,$ordinal)"
    }

    /** The script's result as `evaluateJavascript` hands it over: a JSON array, or `null`. */
    fun parse(result: String?): MatchBounds? {
        val numbers =
            result
                ?.trim()
                ?.removeSurrounding("[", "]")
                ?.split(',')
                ?.map { it.trim().toFloatOrNull() }
        if (numbers == null || numbers.size != 2) return null
        val (top, height) = numbers
        return if (top != null && height != null) MatchBounds(top, height) else null
    }
}
