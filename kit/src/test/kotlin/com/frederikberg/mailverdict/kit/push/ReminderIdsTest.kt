package com.frederikberg.mailverdict.kit.push

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

/**
 * The server's reminder ids (`reminder_ids.json`, the server's own fixture, vendored byte for byte) read the way this
 * phone reads every id it stores: its own, the same reminder whatever its time, and the time it fires.
 */
class ReminderIdsTest {
    private val fixture: JsonObject =
        Json.parseToJsonElement(javaClass.getResource("/reminder_ids.json")!!.readText()).jsonObject

    private fun JsonObject.text(name: String) = getValue(name).jsonPrimitive.content

    @Test
    fun theServersIdsReadAsTheirReminderAndTheirFiring() {
        val keys = fixture.getValue("keys").jsonArray.map { it.jsonObject.text("key") }
        val ids = fixture.getValue("ids").jsonArray.map { it.jsonObject }
        assertTrue("the fixture holds no ids", ids.isNotEmpty())
        for (key in keys) {
            assertTrue(key, ReminderName.isOwn(key))
            assertEquals(key, null, ReminderName.firesAt(key))
        }
        for (entry in ids) {
            val id = entry.text("id")
            val firesAt = Instant.parse(entry.text("fires_at"))
            assertTrue(id, ReminderName.isOwn(id))
            assertTrue("$id names a key of the fixture", ReminderName.key(id) in keys)
            assertEquals(id, firesAt, ReminderName.firesAt(id))
            // The phone's own names carry the time the way the server writes it.
            assertEquals(id, "${ReminderName.key(id)}@${ReminderName.stamp(firesAt)}", id)
        }
    }
}
