package com.example.todo.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.todo.domain.AddTodo
import com.example.todo.domain.DeleteTodo
import com.example.todo.domain.ObserveTodos
import com.example.todo.domain.RenameTodo
import com.example.todo.domain.SetTodoDone
import com.example.todo.domain.SyncTodos
import com.example.todo.domain.TodoError
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private val SYNC_INTERVAL = 60.seconds

/** What the screen shows and what the user can do. Call it on the main thread. */
class TodoListViewModel(
    observeTodos: ObserveTodos,
    private val addTodo: AddTodo,
    private val renameTodo: RenameTodo,
    private val setTodoDone: SetTodoDone,
    private val deleteTodo: DeleteTodo,
    private val syncTodos: SyncTodos,
) : ViewModel() {
    private val _state = MutableStateFlow(TodoListState())
    val state: StateFlow<TodoListState> = _state.asStateFlow()

    /** Held while a change is saved. A use case reads a to-do and saves it whole, so two at once could lose one. */
    private val saving = Mutex()
    private var adding: Job? = null
    private var periodicSync: Job? = null

    init {
        viewModelScope.launch {
            observeTodos().collect { todos ->
                _state.update { state -> state.copy(items = todos.map { TodoItem(it.id, it.title, it.isDone) }) }
            }
        }
    }

    /** The screen came to the front: sync now and then every 60 seconds. */
    fun onForeground() {
        if (periodicSync?.isActive == true) return
        periodicSync = viewModelScope.launch {
            while (true) {
                sync()
                delay(SYNC_INTERVAL)
            }
        }
    }

    /** The screen left the front. A sync that is running goes on. */
    fun onBackground() {
        periodicSync?.cancel()
    }

    fun editNewTitle(title: String) = _state.update { it.copy(newTitle = title, newTitleProblem = null) }

    fun add() {
        // The field is emptied when the to-do is saved, so a second press before that would add it twice.
        if (adding?.isActive == true) return
        val title = _state.value.newTitle
        adding = change(
            save = { addTodo(title) },
            // What the user typed in the meantime stays.
            onSaved = { if (it.newTitle == title) it.copy(newTitle = "", newTitleProblem = null) else it },
            onInvalidTitle = { it.copy(newTitleProblem = Problem.InvalidTitle) },
        )
    }

    fun setDone(id: String, isDone: Boolean) {
        change(save = { setTodoDone(id, isDone) })
    }

    fun delete(id: String) {
        change(save = { deleteTodo(id) })
    }

    fun openRename(item: TodoItem) = _state.update { it.copy(rename = RenameDialog(item.id, item.title)) }

    fun editRename(title: String) = _state.update { it.copy(rename = it.rename?.copy(title = title, problem = null)) }

    fun closeRename() = _state.update { it.copy(rename = null) }

    fun confirmRename() {
        val (id, title) = _state.value.rename ?: return
        // The user may have closed the dialog, and opened one for another to-do, before the change was saved.
        fun TodoListState.withDialog(dialog: (RenameDialog) -> RenameDialog?) =
            if (rename?.id == id) copy(rename = dialog(rename)) else this
        change(
            save = { renameTodo(id, title) },
            onSaved = { state -> state.withDialog { null } },
            onInvalidTitle = { state -> state.withDialog { it.copy(problem = Problem.InvalidTitle) } },
            onNotFound = { state -> state.withDialog { null } },
        )
    }

    /**
     * The one path of every change the user makes: save, then sync without waiting for it. Changes are saved one at
     * a time, in the order they were made, and also when the screen closes meanwhile.
     */
    private fun change(
        save: suspend () -> Unit,
        onSaved: (TodoListState) -> TodoListState = { it },
        onInvalidTitle: (TodoListState) -> TodoListState = { it },
        // The to-do is already gone from the list.
        onNotFound: (TodoListState) -> TodoListState = { it },
    ): Job = viewModelScope.launch {
        try {
            withContext(NonCancellable) { saving.withLock { save() } }
            _state.update(onSaved)
            sync()
        } catch (_: TodoError.InvalidTitle) {
            _state.update(onInvalidTitle)
        } catch (_: TodoError.NotFound) {
            _state.update(onNotFound)
        }
    }

    private fun sync() {
        viewModelScope.launch {
            val problem = try {
                syncTodos()
                null
            } catch (_: TodoError.SyncFailed) {
                Problem.SyncFailed
            }
            _state.update { it.copy(syncProblem = problem) }
        }
    }
}
