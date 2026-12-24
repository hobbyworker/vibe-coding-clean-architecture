package com.example.todo.data

import androidx.test.core.app.ApplicationProvider
import com.example.todo.data.local.TodoLocalDataSource
import com.example.todo.data.remote.TodoRemoteDataSource
import com.example.todo.domain.AddTodo
import com.example.todo.domain.DeleteDoneTodos
import com.example.todo.domain.DeleteTodo
import com.example.todo.domain.ObserveTodos
import com.example.todo.domain.RenameTodo
import com.example.todo.domain.SetTodoDone
import com.example.todo.domain.SetTodoDueDate
import com.example.todo.domain.SyncTodos
import com.example.todo.domain.TestClock
import com.example.todo.domain.Todo
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first

/** The app without its screen: the use cases on a real database, whose file is [name]. */
class Device(name: String, server: TodoRemoteDataSource) : AutoCloseable {
    val clock = TestClock(START)
    val local = TodoLocalDataSource.open(ApplicationProvider.getApplicationContext(), "$name.db")
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val repository = OfflineFirstTodoRepository(local, server, scope)

    val add = AddTodo(repository, clock, newId = { UUID.randomUUID().toString() })
    val rename = RenameTodo(repository, clock)
    val setDone = SetTodoDone(repository, clock)
    val setDueDate = SetTodoDueDate(repository, clock)
    val delete = DeleteTodo(repository, clock)
    val deleteDone = DeleteDoneTodos(repository, clock)
    val sync = SyncTodos(repository)

    suspend fun list(): List<Todo> = ObserveTodos(repository)().first()

    suspend fun titles(): List<String> = list().map { it.title }

    suspend fun pendingTitles(): List<String> = local.pending().map { it.todo.title }

    /** The id of the to-do in the list with this title. */
    suspend fun idOf(title: String): String = list().single { it.title == title }.id

    override fun close() {
        scope.cancel()
        local.close()
    }
}
