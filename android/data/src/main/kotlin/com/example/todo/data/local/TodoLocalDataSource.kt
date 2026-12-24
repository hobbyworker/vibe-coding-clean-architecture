package com.example.todo.data.local

import android.content.Context
import androidx.room3.Room
import androidx.sqlite.driver.AndroidSQLiteDriver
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

    /** Saves a change the user made and marks it pending. */
    suspend fun savePending(todo: Todo) = dao.save(TodoMapper.toEntity(todo, pending = true))

    /** The to-dos the server still has to get, deleted ones included, oldest change first. */
    suspend fun pending(): List<Todo> = dao.pending().map(TodoMapper::toTodo)

    /** Clears the marks of the to-dos the server accepted, except those that changed after they were [sent]. */
    suspend fun clearPending(sent: List<Todo>) =
        dao.clearPending(sent.map { TodoMapper.toEntity(it, pending = true) })

    /** The latest revision a pull brought in, 0 before the first one. */
    suspend fun cursor(): Long = dao.cursor() ?: 0

    /** Saves what a pull brought in, except to-dos that are pending here, and moves the cursor. */
    suspend fun applyPull(todos: List<Todo>, latestRevision: Long) = dao.applyPull(
        todos.map { TodoMapper.toEntity(it, pending = false) },
        SyncCursorEntity(revision = latestRevision),
    )

    fun close() = database.close()

    companion object {
        /** Opens the database file [name], and creates it the first time. Open each file only once in a process. */
        fun open(context: Context, name: String = "todo.db"): TodoLocalDataSource = TodoLocalDataSource(
            Room.databaseBuilder<TodoDatabase>(context, name).setDriver(AndroidSQLiteDriver()).build(),
        )
    }
}
