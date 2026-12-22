package com.frederikberg.mailverdict.reader

import android.content.Context
import android.webkit.WebView
import com.frederikberg.mailverdict.AppGraph
import com.frederikberg.mailverdict.kit.reader.MailScheme
import com.frederikberg.mailverdict.kit.reader.ReaderAppearance
import com.frederikberg.mailverdict.kit.reader.ReaderArea
import com.frederikberg.mailverdict.kit.reader.SchemeChoiceStorage
import com.frederikberg.mailverdict.kit.reader.SchemeChoices
import com.frederikberg.mailverdict.kit.session.Connection
import com.frederikberg.mailverdict.maillist.mailArea
import org.json.JSONArray
import org.json.JSONObject

/** The reader's stores of [connection], kept for as long as it lasts. */
fun AppGraph.readerArea(
    connection: Connection,
    context: Context,
): ReaderArea =
    connectionStores.get(connection, ReaderArea::class) { scope ->
        ReaderArea(
            connection,
            mailArea(connection),
            scope,
            SchemeChoices(PreferenceSchemeStorage(context.applicationContext)),
            ReaderAppearance.requested(WebView.getCurrentWebViewPackage()?.versionName),
        )
    }

/**
 * The per-message scheme choices in the app's preferences, as one JSON list, oldest first. The key the
 * canvas choices of the earlier rendering were kept under is removed rather than read: they were made
 * against other output.
 */
private class PreferenceSchemeStorage(
    context: Context,
) : SchemeChoiceStorage {
    private val prefs = context.getSharedPreferences("reader", Context.MODE_PRIVATE)

    override fun load(): List<Pair<String, MailScheme>> {
        if (prefs.contains(RETIRED_KEY)) prefs.edit().remove(RETIRED_KEY).apply()
        return runCatching {
            val array = JSONArray(prefs.getString(KEY, "[]"))
            (0 until array.length()).mapNotNull { index ->
                val entry = array.getJSONObject(index)
                val scheme =
                    MailScheme.entries.firstOrNull { it.name == entry.getString("scheme") } ?: return@mapNotNull null
                entry.getString("id") to scheme
            }
        }.getOrDefault(emptyList())
    }

    override fun save(choices: List<Pair<String, MailScheme>>) {
        val array = JSONArray()
        choices.forEach { (id, scheme) -> array.put(JSONObject().put("id", id).put("scheme", scheme.name)) }
        prefs.edit().putString(KEY, array.toString()).apply()
    }

    private companion object {
        const val KEY = "message_schemes"
        const val RETIRED_KEY = "canvas_choices"
    }
}
