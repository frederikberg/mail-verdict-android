package com.frederikberg.mailverdict.reader

import android.content.Context
import com.frederikberg.mailverdict.AppGraph
import com.frederikberg.mailverdict.kit.reader.Canvas
import com.frederikberg.mailverdict.kit.reader.CanvasChoiceStorage
import com.frederikberg.mailverdict.kit.reader.CanvasChoices
import com.frederikberg.mailverdict.kit.reader.ReaderArea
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
            CanvasChoices(PreferenceCanvasStorage(context.applicationContext)),
        )
    }

/** The per-message canvas choices in the app's preferences, as one JSON list, oldest first. */
private class PreferenceCanvasStorage(
    context: Context,
) : CanvasChoiceStorage {
    private val prefs = context.getSharedPreferences("reader", Context.MODE_PRIVATE)

    override fun load(): List<Pair<String, Canvas>> =
        runCatching {
            val array = JSONArray(prefs.getString(KEY, "[]"))
            (0 until array.length()).mapNotNull { index ->
                val entry = array.getJSONObject(index)
                val canvas =
                    Canvas.entries.firstOrNull { it.name == entry.getString("canvas") } ?: return@mapNotNull null
                entry.getString("id") to canvas
            }
        }.getOrDefault(emptyList())

    override fun save(choices: List<Pair<String, Canvas>>) {
        val array = JSONArray()
        choices.forEach { (id, canvas) -> array.put(JSONObject().put("id", id).put("canvas", canvas.name)) }
        prefs.edit().putString(KEY, array.toString()).apply()
    }

    private companion object {
        const val KEY = "canvas_choices"
    }
}
