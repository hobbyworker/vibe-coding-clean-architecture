package com.example.todo.domain

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/** Keeps the to-dos in memory. It has no server: [onSync] is what a sync does. */
class FakeTodoRepository(vararg initial: Todo) : TodoRepository {
    private val todos = MutableStateFlow(initial.associateBy { it.id })

    /** Every to-do given to [save] or [saveAll], in order. */
    val saved = mutableListOf<Todo>()

    /** How many times [sync] was called. */
    var syncCount = 0
        private set

    /** Runs in every [sync]. Throw [TodoError.SyncFailed] here to make it fail, or suspend to keep it running. */
    var onSync: suspend () -> Unit = {}

    override fun observe(): Flow<List<Todo>> = todos
        .map { all ->
            all.values.filterNot { it.deleted }.sortedWith(compareByDescending<Todo> { it.updatedAt }.thenBy { it.id })
        }
        .distinctUntilChanged()

    override suspend fun get(id: String): Todo? = todos.value[id]

    override suspend fun save(todo: Todo) {
        saved += todo
        put(todo)
    }

    override suspend fun saveAll(todos: List<Todo>) {
        saved += todos
        this.todos.update { it + todos.associateBy(Todo::id) }
    }

    override suspend fun change(block: suspend () -> Unit) = block()

    override suspend fun sync() {
        syncCount++
        onSync()
    }

    /** Stores a to-do as if it came from another device: it does not count as [saved]. */
    fun put(todo: Todo) = todos.update { it + (todo.id to todo) }
}
