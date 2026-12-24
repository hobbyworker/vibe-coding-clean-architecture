package com.example.todo.domain

import kotlinx.coroutines.flow.Flow

/** The current list, updated whenever it changes. */
class ObserveTodos(private val repository: TodoRepository) {
    operator fun invoke(): Flow<List<Todo>> = repository.observe()
}
