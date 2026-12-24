package com.example.todo.domain

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.test.assertEquals
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class OverdueTest {
    private val today = LocalDate.parse("2026-03-01")

    private fun todo(dueDate: LocalDate?, isDone: Boolean = false) =
        Todo("id", "Tea", isDone, updatedAt = Instant.EPOCH, dueDate = dueDate, deleted = false)

    @Test
    fun `only a date before today that is not done is overdue`() {
        assertEquals(true, todo(today.minusDays(1)).isOverdue(today))
        assertEquals(false, todo(today).isOverdue(today))
        assertEquals(false, todo(today.plusDays(1)).isOverdue(today))
        assertEquals(false, todo(null).isOverdue(today))
        assertEquals(false, todo(today.minusDays(1), isDone = true).isOverdue(today))
    }

    @Test
    fun `today is the date in the time zone of the device and changes at midnight there`() = runTest {
        val clock = TestClock(Instant.parse("2026-02-28T14:59:30Z")) // 23:59:30 in Seoul
        val days = mutableListOf<LocalDate>()
        backgroundScope.launch { ObserveToday(clock, zone = { ZoneId.of("Asia/Seoul") })().toList(days) }
        runCurrent()
        assertEquals(listOf(today.minusDays(1)), days)

        clock.now = Instant.parse("2026-02-28T15:00:00Z")
        advanceTimeBy(29_999)
        runCurrent()
        assertEquals(1, days.size)
        advanceTimeBy(2)
        runCurrent()

        assertEquals(listOf(today.minusDays(1), today), days)
    }

    @Test
    fun `another time zone is noticed within a minute`() = runTest {
        val clock = TestClock(Instant.parse("2026-02-28T15:30:00Z"))
        var zone = ZoneId.of("UTC")
        val days = mutableListOf<LocalDate>()
        backgroundScope.launch { ObserveToday(clock, zone = { zone })().toList(days) }
        runCurrent()

        zone = ZoneId.of("Asia/Seoul")
        advanceTimeBy(60_002)

        assertEquals(listOf(today.minusDays(1), today), days)
    }
}
