package com.example.todo.domain

import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

/** A clock that stands still until a test sets [now]. */
class TestClock(@Volatile var now: Instant = Instant.parse("2026-01-01T00:00:00Z")) : Clock() {
    /** Runs whenever the time is asked for. The use cases do that after they read a to-do and before they save it. */
    @Volatile
    var onInstant: () -> Unit = {}

    override fun instant(): Instant {
        onInstant()
        return now
    }

    override fun getZone(): ZoneId = ZoneOffset.UTC

    override fun withZone(zone: ZoneId): Clock = throw UnsupportedOperationException("The app uses UTC only.")
}
