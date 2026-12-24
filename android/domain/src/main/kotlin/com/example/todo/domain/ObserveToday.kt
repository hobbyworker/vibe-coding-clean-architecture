package com.example.todo.domain

import java.time.Clock
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow

/** Today's date on the device: now, at midnight, and within a minute when the clock or the time zone is changed. */
class ObserveToday(
    private val clock: Clock,
    /** The time zone of the device at this moment. */
    private val zone: () -> ZoneId,
) {
    operator fun invoke(): Flow<LocalDate> = flow {
        while (true) {
            val now = clock.instant().atZone(zone())
            val today = now.toLocalDate()
            emit(today)
            val untilMidnight = Duration.between(now, today.plusDays(1).atStartOfDay(now.zone))
            // One more millisecond, because toMillis() rounds down.
            delay(minOf(untilMidnight, LONGEST_WAIT).toMillis() + 1)
        }
    }.distinctUntilChanged()

    private companion object {
        val LONGEST_WAIT: Duration = Duration.ofMinutes(1)
    }
}
