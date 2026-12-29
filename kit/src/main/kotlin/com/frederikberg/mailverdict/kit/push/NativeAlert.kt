package com.frederikberg.mailverdict.kit.push

import com.frederikberg.mailverdict.contract.ContractJson
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException

/**
 * The plaintext inside a sealed native push: one alert, plus the ids of alerts the server wants a phone
 * to withdraw if it is still showing them.
 */
@Serializable
data class NativeAlert(
    @SerialName("alert_id") val alertId: String,
    val kind: String? = null,
    val title: String = "",
    val body: String? = null,
    val url: String? = null,
    val resolved: List<String> = emptyList(),
    @SerialName("object_id") val objectId: String? = null,
    @SerialName("recurrence_id") val recurrenceId: String? = null,
    val uid: String? = null,
    @SerialName("reminder_id") val reminderId: String? = null,
    @SerialName("fires_at") val firesAt: String? = null,
    val start: String? = null,
    val end: String? = null,
    @SerialName("all_day") val allDay: Boolean? = null,
    val place: String? = null,
    val link: String? = null,
    @SerialName("held_change") val heldChange: String? = null,
    val invitation: String? = null,
    val organizer: String? = null,
    val summary: String? = null,
    val overlap: String? = null,
    @SerialName("approval_id") val approvalId: String? = null,
) {
    /**
     * The notification to show, tagged with the alert id so a second push for the same alert replaces the
     * first. A reminder's and an invitation's own keys travel with it; every other kind has none.
     */
    fun toPayload() =
        PushPayload(
            title = title.ifBlank { null },
            body = body,
            url = url,
            tag = alertId,
            kind = kind,
            objectId = objectId,
            recurrenceId = recurrenceId,
            uid = uid,
            reminderId = reminderId,
            firesAt = firesAt,
            start = start,
            end = end,
            allDay = allDay,
            place = place,
            link = link,
            heldChange = heldChange,
            invitation = invitation,
            organizer = organizer,
            summary = summary,
            overlap = overlap,
            approvalId = approvalId,
        )

    companion object {
        fun parse(plaintext: ByteArray): NativeAlert =
            try {
                ContractJson.decodeFromString(serializer(), plaintext.decodeToString())
            } catch (e: SerializationException) {
                throw PushEnvelopeException("The sealed alert is not the expected JSON.")
            } catch (e: IllegalArgumentException) {
                throw PushEnvelopeException("The sealed alert is not the expected JSON.")
            }
    }
}
