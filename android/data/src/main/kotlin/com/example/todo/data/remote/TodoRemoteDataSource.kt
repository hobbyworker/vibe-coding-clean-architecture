package com.example.todo.data.remote

import com.example.todo.data.TodoChange
import com.example.todo.domain.TodoError

/** The most to-dos the server takes in one push. */
const val MAX_PUSH_SIZE = 500

/** The server API. Both calls throw [TodoError.SyncFailed] when the server gives no answer the app can use. */
interface TodoRemoteDataSource {
    /**
     * Sends 1 to [MAX_PUSH_SIZE] changed to-dos. When this returns, the server has accepted them all. There is no
     * revision to return: taken as a cursor, it would skip the changes other devices made before this push.
     */
    suspend fun push(changes: List<TodoChange>)

    /** The to-dos whose revision is greater than [since], deleted ones included. */
    suspend fun pull(since: Long): PulledChanges
}

data class PulledChanges(val changes: List<TodoChange>, val latestRevision: Long)
