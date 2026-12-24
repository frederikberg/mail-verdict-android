package com.frederikberg.mailverdict.kit.calendar

import com.frederikberg.mailverdict.contract.CalendarCreateRequest
import com.frederikberg.mailverdict.contract.CalendarResponse
import com.frederikberg.mailverdict.contract.CalendarUpdateRequest
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import java.util.UUID

/**
 * A fixture run's calendar changes: each applied to the calendar as the calendar store holds it, as the server
 * would answer, so the list after a change shows it; a new calendar is made from the canned answer with its name,
 * colour and server. Each answer is handed to [keep], so a later read of the calendars answers it too.
 */
class FixtureCalendarManage(
    private val canned: CalendarManageBackend,
    private val keep: (CalendarResponse) -> Unit = {},
    private val current: (String) -> CalendarResponse?,
) : CalendarManageBackend {
    override suspend fun update(
        id: String,
        request: CalendarUpdateRequest,
    ): CalendarResponse = changed(id, request).also(keep)

    private suspend fun changed(
        id: String,
        request: CalendarUpdateRequest,
    ): CalendarResponse {
        val calendar = current(id) ?: return canned.update(id, request)
        val reminderMinutes = request.defaultReminderMinutes
        val remindersOn = request.remindersEnabled
        val notify = request.notifyReminders
        return calendar.copy(
            displayName = request.displayName ?: calendar.displayName,
            colorOverride =
                when (val color = request.colorOverride) {
                    null -> calendar.colorOverride
                    is JsonNull -> null
                    else -> (color as? JsonPrimitive)?.content
                },
            isVisible = request.isVisible ?: calendar.isVisible,
            isEnabled = request.isEnabled ?: calendar.isEnabled,
            defaultReminderMinutes =
                if (reminderMinutes ==
                    null
                ) {
                    calendar.defaultReminderMinutes
                } else {
                    (reminderMinutes as? JsonPrimitive)?.intOrNull
                },
            remindersEnabled =
                if (remindersOn == null) calendar.remindersEnabled else (remindersOn as? JsonPrimitive)?.booleanOrNull,
            notifyReminders =
                if (notify ==
                    null
                ) {
                    calendar.notifyReminders
                } else {
                    (notify as? JsonPrimitive)?.booleanOrNull ?: !calendar.readOnly
                },
        )
    }

    override suspend fun create(request: CalendarCreateRequest): CalendarResponse =
        canned
            .create(request)
            .copy(
                id = UUID.randomUUID().toString(),
                davAccountId = request.davAccountId,
                displayName = request.displayName,
                colorOverride = request.color,
                isVisible = true,
                isEnabled = true,
                readOnly = false,
                holdsEvents = true,
            ).also(keep)
}
