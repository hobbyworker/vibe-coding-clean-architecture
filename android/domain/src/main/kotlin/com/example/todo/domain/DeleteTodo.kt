package com.example.todo.domain

import java.time.Clock

/** Marks a to-do deleted, so that the deletion can reach the other devices. Throws [TodoError.NotFound]. */
class DeleteTodo(private val repository: TodoRepository, private val clock: Clock) {
    suspend operator fun invoke(id: String) {
        repository.change {
            val todo = repository.getExisting(id)
            repository.save(todo.copy(deleted = true, updatedAt = todo.nextUpdatedAt(clock.instant())))
        }
    }
}
