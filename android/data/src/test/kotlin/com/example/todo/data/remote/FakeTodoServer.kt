package com.example.todo.data.remote

import com.example.todo.data.TodoChange
import com.example.todo.domain.Todo
import com.example.todo.domain.TodoError

/** The server in memory. Several devices may share one. */
class FakeTodoServer : TodoRemoteDataSource {
    private data class Stored(val todo: Todo, val revision: Long)

    private val stored = mutableMapOf<String, Stored>()

    var latestRevision = 0L
        private set

    /** Every to-do the server keeps, deleted ones included, in the order of their revisions. */
    val todos: List<Todo> get() = changesAfter(0).map { it.todo }

    /** The pushes the server accepted. */
    val pushes = mutableListOf<List<TodoChange>>()

    /** The `since` of every pull it answered. */
    val pulls = mutableListOf<Long>()

    /** Whether the server can be reached at all. */
    var reachable = true

    /** False for a server from before due dates: it refuses them in a push and does not send them. */
    var knowsDueDates = true

    /** Runs in every push, before the server stores it. Throw [TodoError.SyncFailed] here to make it fail. */
    var onPush: suspend (List<TodoChange>) -> Unit = {}

    /** Runs in every pull, before the server reads its list. Throw [TodoError.SyncFailed] here to make it fail. */
    var onPull: suspend () -> Unit = {}

    override suspend fun push(changes: List<TodoChange>) {
        failIfUnreachable()
        onPush(changes)
        if (changes.size !in 1..MAX_PUSH_SIZE) throw TodoError.SyncFailed()
        if (!knowsDueDates && changes.any { it.dueDateKnown }) throw TodoError.SyncFailed()
        pushes += changes
        for ((todo, dueDateKnown) in changes) {
            val dueDate = if (dueDateKnown) todo.dueDate else stored[todo.id]?.todo?.dueDate
            stored[todo.id] = Stored(todo.copy(dueDate = dueDate), ++latestRevision)
        }
    }

    override suspend fun pull(since: Long): PulledChanges {
        failIfUnreachable()
        onPull()
        pulls += since
        return PulledChanges(changesAfter(since), latestRevision)
    }

    private fun changesAfter(revision: Long): List<TodoChange> =
        stored.values.filter { it.revision > revision }.sortedBy { it.revision }.map { TodoChange(it.todo, knowsDueDates) }

    private fun failIfUnreachable() {
        if (!reachable) throw TodoError.SyncFailed()
    }
}
