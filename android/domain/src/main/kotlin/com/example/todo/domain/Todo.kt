package com.example.todo.domain

import java.time.Instant
import java.time.LocalDate
import java.time.temporal.ChronoUnit

const val MAX_TITLE_LENGTH = 200

// The 25 characters with the Unicode White_Space property. Kotlin's trim() without an argument is not the same:
// it also removes U+001C–U+001F.
private const val WHITESPACE =
    "\u0009\u000a\u000b\u000c\u000d\u0020\u0085\u00a0\u1680" +
        "\u2000\u2001\u2002\u2003\u2004\u2005\u2006\u2007\u2008\u2009\u200a" +
        "\u2028\u2029\u202f\u205f\u3000"

data class Todo(
    /** A UUID in lowercase. */
    val id: String,
    /** As [cleanTitle] returns it. */
    val title: String,
    val isDone: Boolean,
    /** Whole milliseconds. */
    val updatedAt: Instant,
    /** In the years 0001–9999, or null when there is none. */
    val dueDate: LocalDate?,
    val deleted: Boolean,
)

/** Whether the to-do should have been done before [today]. One due today is not overdue. */
fun Todo.isOverdue(today: LocalDate): Boolean = !isDone && dueDate != null && dueDate < today

/** The title as it is saved: trimmed, 1–200 code points, no half of a surrogate pair. Throws [TodoError.InvalidTitle]. */
fun cleanTitle(title: String): String {
    val trimmed = title.trim { it in WHITESPACE }
    val length = trimmed.codePointCount(0, trimmed.length)
    // codePoints() joins every pair, so a surrogate that is still there is on its own.
    val hasUnpairedSurrogate = trimmed.codePoints().anyMatch { it in 0xD800..0xDFFF }
    if (length !in 1..MAX_TITLE_LENGTH || hasUnpairedSurrogate) throw TodoError.InvalidTitle()
    return trimmed
}

/** The `updatedAt` of a to-do created at [now]. */
internal fun firstUpdatedAt(now: Instant): Instant = now.truncatedTo(ChronoUnit.MILLIS)

/** The `updatedAt` of this to-do when the user changes it at [now]: always later than the one it has. */
internal fun Todo.nextUpdatedAt(now: Instant): Instant = maxOf(firstUpdatedAt(now), updatedAt.plusMillis(1))
