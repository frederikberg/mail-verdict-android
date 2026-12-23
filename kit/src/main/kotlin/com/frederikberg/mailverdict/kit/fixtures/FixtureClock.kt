package com.frederikberg.mailverdict.kit.fixtures

import java.time.Duration
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

/**
 * The clock of a fixture run's calendar: it starts at 14:02 on the day the run starts, in [zone] (the minute
 * the design draws its screens at), and moves on in real time from there. The fixture events are placed
 * around [start], so every run tells the same story whatever the hour: two events over, one running, the next
 * within the hour and an evening still to come, all on one day. The iPhone app's fixture runs start at the
 * same minute.
 */
class FixtureClock(
    val zone: ZoneId = ZoneId.systemDefault(),
    private val real: () -> Instant = Instant::now,
) {
    private val startedAt = real()

    val start: Instant =
        startedAt
            .atZone(zone)
            .toLocalDate()
            .atTime(DESIGN_MINUTE)
            .atZone(zone)
            .toInstant()

    fun now(): Instant = start + Duration.between(startedAt, real())

    companion object {
        val DESIGN_MINUTE: LocalTime = LocalTime.of(14, 2)
    }
}
