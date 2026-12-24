package com.example.todo.domain

/** Sends the pending changes, then fetches the changes other devices made. Throws [TodoError.SyncFailed]. */
class SyncTodos(private val repository: TodoRepository) {
    suspend operator fun invoke() = repository.sync()
}
