package com.example.todo.domain

import java.time.Clock

/** Marks a to-do done or not done. Throws [TodoError.NotFound]. */
class SetTodoDone(private val repository: TodoRepository, private val clock: Clock) {
    suspend operator fun invoke(id: String, isDone: Boolean) {
        repository.change {
            val todo = repository.getExisting(id)
            if (todo.isDone == isDone) return@change
            repository.save(todo.copy(isDone = isDone, updatedAt = todo.nextUpdatedAt(clock.instant())))
        }
    }
}
