package com.example.todo.data

import com.example.todo.data.local.TodoLocalDataSource
import com.example.todo.data.remote.MAX_PUSH_SIZE
import com.example.todo.data.remote.TodoRemoteDataSource
import com.example.todo.domain.Todo
import com.example.todo.domain.TodoRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The local database is the source of truth; a sync exchanges changes with the server. Syncs run in [scope], so one
 * goes on when a caller that waits for it is cancelled.
 */
class OfflineFirstTodoRepository(
    private val local: TodoLocalDataSource,
    private val remote: TodoRemoteDataSource,
    private val scope: CoroutineScope,
) : TodoRepository {
    /** Held while a change is read and saved, and while a pull is stored; never while waiting for the server. */
    private val storing = Mutex()
    private val lock = Any()
    private var latestSync: Deferred<Result<Unit>>? = null

    override fun observe(): Flow<List<Todo>> = local.observe()

    override suspend fun get(id: String): Todo? = local.get(id)

    override suspend fun save(todo: Todo) = local.savePending(listOf(todo))

    override suspend fun saveAll(todos: List<Todo>) = local.savePending(todos)

    override suspend fun change(block: suspend () -> Unit) = storing.withLock { block() }

    override suspend fun sync() {
        val sync = synchronized(lock) {
            latestSync?.takeUnless { it.isCompleted }
                // Lazy, so that nothing runs while the lock is held; await() starts it. The error is a value here:
                // thrown inside async, it would cancel the scope.
                ?: scope.async(start = CoroutineStart.LAZY) { runCatching { pushThenPull() } }.also { latestSync = it }
        }
        sync.await().getOrThrow()
    }

    private suspend fun pushThenPull() {
        for (changes in local.pending().chunked(MAX_PUSH_SIZE)) {
            remote.push(changes)
            local.clearPending(changes)
        }
        val pulled = remote.pull(since = local.cursor())
        storing.withLock { local.applyPull(pulled.changes, pulled.latestRevision) }
    }
}
