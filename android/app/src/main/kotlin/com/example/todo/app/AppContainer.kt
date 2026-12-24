package com.example.todo.app

import android.content.Context
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.todo.data.OfflineFirstTodoRepository
import com.example.todo.data.local.TodoLocalDataSource
import com.example.todo.data.remote.RetrofitTodoRemoteDataSource
import com.example.todo.domain.AddTodo
import com.example.todo.domain.DeleteDoneTodos
import com.example.todo.domain.DeleteTodo
import com.example.todo.domain.ObserveToday
import com.example.todo.domain.ObserveTodos
import com.example.todo.domain.RenameTodo
import com.example.todo.domain.SetTodoDone
import com.example.todo.domain.SetTodoDueDate
import com.example.todo.domain.SyncTodos
import com.example.todo.presentation.TodoListViewModel
import java.time.Clock
import java.time.ZoneId
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** Creates and connects everything. One in a process: the database file and the running sync must be the only ones. */
class AppContainer(context: Context) {
    private val clock = Clock.systemUTC()

    private val repository = OfflineFirstTodoRepository(
        local = TodoLocalDataSource.open(context),
        remote = RetrofitTodoRemoteDataSource(BuildConfig.TODO_SERVER_URL),
        // Never cancelled: it lives as long as the process.
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    )

    val todoListViewModelFactory: ViewModelProvider.Factory = viewModelFactory {
        initializer {
            TodoListViewModel(
                observeTodos = ObserveTodos(repository),
                addTodo = AddTodo(repository, clock, newId = { UUID.randomUUID().toString() }),
                renameTodo = RenameTodo(repository, clock),
                setTodoDone = SetTodoDone(repository, clock),
                setTodoDueDate = SetTodoDueDate(repository, clock),
                deleteTodo = DeleteTodo(repository, clock),
                deleteDoneTodos = DeleteDoneTodos(repository, clock),
                syncTodos = SyncTodos(repository),
                observeToday = ObserveToday(clock, zone = { ZoneId.systemDefault() }),
            )
        }
    }
}
