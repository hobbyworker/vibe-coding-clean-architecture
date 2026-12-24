package com.example.todo.data

import com.example.todo.domain.Todo
import java.time.Instant

val START: Instant = Instant.parse("2026-01-01T00:00:00.123Z")

/** A UUID that ends in [number]. */
fun testId(number: Int): String = "00000000-0000-4000-8000-%012d".format(number)

/** A to-do that was changed [number] milliseconds after [START]. */
fun testTodo(number: Int, title: String = "To-do $number") =
    Todo(testId(number), title, isDone = false, updatedAt = START.plusMillis(number.toLong()), deleted = false)
