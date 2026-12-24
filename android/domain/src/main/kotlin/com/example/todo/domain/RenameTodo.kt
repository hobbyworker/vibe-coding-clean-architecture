package com.example.todo.domain

import java.time.Clock

/** Gives a to-do another title. Throws [TodoError.InvalidTitle] and [TodoError.NotFound]. */
class RenameTodo(private val repository: TodoRepository, private val clock: Clock) {
    suspend operator fun invoke(id: String, title: String) {
        val newTitle = cleanTitle(title)
        repository.change {
            val todo = repository.getExisting(id)
            if (todo.title == newTitle) return@change
            repository.save(todo.copy(title = newTitle, updatedAt = todo.nextUpdatedAt(clock.instant())))
        }
    }
}
