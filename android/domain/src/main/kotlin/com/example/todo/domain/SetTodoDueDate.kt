package com.example.todo.domain

import java.time.Clock
import java.time.LocalDate

/** Gives a to-do a due date, or removes it with null. Throws [TodoError.NotFound]. */
class SetTodoDueDate(private val repository: TodoRepository, private val clock: Clock) {
    suspend operator fun invoke(id: String, dueDate: LocalDate?) {
        val todo = repository.getExisting(id)
        if (todo.dueDate == dueDate) return
        repository.save(todo.copy(dueDate = dueDate, updatedAt = todo.nextUpdatedAt(clock.instant())))
    }
}
