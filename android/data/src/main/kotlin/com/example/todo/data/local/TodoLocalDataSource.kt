package com.example.todo.data.local

import android.content.Context
import androidx.room3.Room
import androidx.sqlite.driver.AndroidSQLiteDriver
import com.example.todo.data.TodoChange
import com.example.todo.data.TodoMapper
import com.example.todo.domain.Todo
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** The device database: the to-dos, which of them are pending, and the sync cursor. Its errors are thrown as they are. */
class TodoLocalDataSource internal constructor(private val database: TodoDatabase) {
    private val dao = database.todoDao()

    /** The to-dos that are not deleted, newest `updatedAt` first and equal times by `id`. */
    fun observe(): Flow<List<Todo>> = dao.observe()
        .map { todos -> todos.map(TodoMapper::toTodo) }
        // Room also emits when only a pending mark or a deleted to-do changed.
        .distinctUntilChanged()

    /** The to-do with this id, also when it is deleted, or null. */
    suspend fun get(id: String): Todo? = dao.get(id)?.let(TodoMapper::toTodo)

    /**
     * Saves changes the user made, all or none, and marks them pending. A due date is known when the user set one, or
     * when it was known before.
     */
    suspend fun savePending(todos: List<Todo>) = dao.savePending(
        todos.map { TodoMapper.toEntity(TodoChange(it, dueDateKnown = it.dueDate != null), pending = true) },
    )

    /** The to-dos the server still has to get, deleted ones included, oldest change first. */
    suspend fun pending(): List<TodoChange> = dao.pending().map(TodoMapper::toChange)

    /** Clears the marks of the to-dos the server accepted, except those that changed after they were [sent]. */
    suspend fun clearPending(sent: List<TodoChange>) =
        dao.clearPending(sent.map { TodoMapper.toEntity(it, pending = true) })

    /** The latest revision a pull brought in, 0 before the first one. */
    suspend fun cursor(): Long = dao.cursor() ?: 0

    /** Saves what a pull brought in, except to-dos that are pending here, and moves the cursor. */
    suspend fun applyPull(changes: List<TodoChange>, latestRevision: Long) = dao.applyPull(
        changes.map { TodoMapper.toEntity(it, pending = false) },
        SyncCursorEntity(revision = latestRevision),
    )

    fun close() = database.close()

    companion object {
        /** Opens the database file [name], and creates it the first time. Open each file only once in a process. */
        fun open(context: Context, name: String = "todo.db"): TodoLocalDataSource = TodoLocalDataSource(
            Room.databaseBuilder<TodoDatabase>(context, name)
                .setDriver(AndroidSQLiteDriver())
                .addMigrations(ADD_DUE_DATE)
                .build(),
        )
    }
}
