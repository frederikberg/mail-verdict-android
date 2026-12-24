package com.frederikberg.mailverdict.debug

import android.util.Log
import fi.iki.elonen.NanoHTTPD
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.time.LocalDate

/**
 * Loopback HTTP server for driving a debug build from `adb forward`:
 * - `/health` answers while the process is alive
 * - `/state` is the app's current wiring and whether it is signed in
 * - `/logs?level=WARN` is the in-memory log, filtered to that level and above
 * - `/calendar/select?day=2028-10-16` selects that day in the calendar, which moves the List, the strip and the
 *   grids to it, however far away it is
 *
 * Handlers run on the server's own worker thread. A route that touches Compose state must hop to
 * the main looper first.
 */
class DebugServer(
    /** The wiring the app reports about itself, read on every request. */
    private val appState: () -> JsonObject,
    private val logs: RingBufferLogTree,
    private val versionName: String,
    port: Int,
    /** Selects a day in the signed-in person's calendar; false when nobody is signed in. */
    private val selectDay: (LocalDate) -> Boolean = { false },
) : NanoHTTPD("127.0.0.1", port) {
    override fun serve(session: IHTTPSession): Response {
        if (session.method != Method.GET) return json(Response.Status.METHOD_NOT_ALLOWED, error("GET only"))
        return when (session.uri) {
            "/health" -> json(Response.Status.OK, buildJsonObject { put("status", "ok") })
            "/state" ->
                json(
                    Response.Status.OK,
                    JsonObject(appState() + ("versionName" to JsonPrimitive(versionName))),
                )
            "/logs" -> logs(session.parameters["level"]?.firstOrNull())
            "/calendar/select" -> select(session.parameters["day"]?.firstOrNull())
            else -> json(Response.Status.NOT_FOUND, error("no route ${session.uri}"))
        }
    }

    private fun logs(level: String?): Response {
        val priority = if (level == null) Log.VERBOSE else PRIORITIES[level.uppercase()]
        if (priority == null) return json(Response.Status.BAD_REQUEST, error("unknown level $level"))
        val entries =
            logs.entries(priority).map {
                buildJsonObject {
                    put("level", PRIORITIES.entries.first { (_, p) -> p == it.priority }.key)
                    put("tag", it.tag)
                    put("message", it.message)
                }
            }
        return json(Response.Status.OK, JsonArray(entries))
    }

    private fun select(text: String?): Response {
        val day =
            text?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                ?: return json(Response.Status.BAD_REQUEST, error("day must be YYYY-MM-DD, was $text"))
        if (!selectDay(day)) return json(Response.Status.CONFLICT, error("not signed in"))
        return json(Response.Status.OK, buildJsonObject { put("selected", day.toString()) })
    }

    private fun error(message: String) = buildJsonObject { put("error", message) }

    private fun json(
        status: Response.IStatus,
        body: kotlinx.serialization.json.JsonElement,
    ): Response = newFixedLengthResponse(status, "application/json", body.toString())

    private companion object {
        val PRIORITIES =
            linkedMapOf(
                "VERBOSE" to Log.VERBOSE,
                "DEBUG" to Log.DEBUG,
                "INFO" to Log.INFO,
                "WARN" to Log.WARN,
                "ERROR" to Log.ERROR,
            )
    }
}
