package com.example.todo.domain

import java.time.Clock

/** Creates a to-do. Throws [TodoError.InvalidTitle]. */
class AddTodo(
    private val repository: TodoRepository,
    private val clock: Clock,
    /** Makes a new UUID in lowercase. */
    private val newId: () -> String,
) {
    suspend operator fun invoke(title: String) {
        repository.save(
            Todo(
                id = newId(),
                title = cleanTitle(title),
                isDone = false,
                updatedAt = firstUpdatedAt(clock.instant()),
                dueDate = null,
                deleted = false,
            ),
        )
    }
}
