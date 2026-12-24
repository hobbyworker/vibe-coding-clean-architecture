package com.example.todo.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.todo.domain.AddTodo
import com.example.todo.domain.DeleteDoneTodos
import com.example.todo.domain.DeleteTodo
import com.example.todo.domain.ObserveToday
import com.example.todo.domain.ObserveTodos
import com.example.todo.domain.RenameTodo
import com.example.todo.domain.SetTodoDone
import com.example.todo.domain.SetTodoDueDate
import com.example.todo.domain.SyncTodos
import com.example.todo.domain.Todo
import com.example.todo.domain.TodoError
import com.example.todo.domain.isOverdue
import java.time.LocalDate
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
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
    private val setTodoDueDate: SetTodoDueDate,
    private val deleteTodo: DeleteTodo,
    private val deleteDoneTodos: DeleteDoneTodos,
    private val syncTodos: SyncTodos,
    private val observeToday: ObserveToday,
) : ViewModel() {
    private val _state = MutableStateFlow(TodoListState())
    val state: StateFlow<TodoListState> = _state.asStateFlow()

    /** Held while a change is saved. A use case reads a to-do and saves it whole, so two at once could lose one. */
    private val saving = Mutex()
    private var adding: Job? = null
    private var inFront: Job? = null

    /** Followed while the screen is in front; null until it is read for the first time. */
    private val today = MutableStateFlow<LocalDate?>(null)

    init {
        viewModelScope.launch {
            today.value = observeToday().first()
            combine(observeTodos(), today.filterNotNull()) { todos, today -> todos.map { it.toItem(today) } }
                .collect { items -> _state.update { it.copy(items = items).withDeleteDone(open = it.deleteDone != null) } }
        }
    }

    /** The dialog follows the list: it shows the number of done to-dos, and is closed when there is none. */
    private fun TodoListState.withDeleteDone(open: Boolean) =
        copy(deleteDone = if (open && doneCount > 0) DeleteDoneDialog(doneCount) else null)

    private fun Todo.toItem(today: LocalDate) = TodoItem(id, title, isDone, dueDate, isOverdue(today))

    /** The screen came to the front: follow the date, and sync now and then every 60 seconds. */
    fun onForeground() {
        if (inFront?.isActive == true) return
        inFront = viewModelScope.launch {
            launch { observeToday().collect { today.value = it } }
            while (true) {
                sync()
                delay(SYNC_INTERVAL)
            }
        }
    }

    /** The screen left the front. A sync that is running goes on. */
    fun onBackground() {
        inFront?.cancel()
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

    fun openDeleteDone() = _state.update { it.withDeleteDone(open = true) }

    fun closeDeleteDone() = _state.update { it.withDeleteDone(open = false) }

    fun confirmDeleteDone() {
        // A second press, or one after the last done to-do was gone.
        if (_state.value.deleteDone == null) return
        closeDeleteDone()
        change(save = { deleteDoneTodos() })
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

    fun openDueDate(item: TodoItem) = _state.update { it.copy(dueDatePicker = DueDatePicker(item.id, item.dueDate)) }

    fun closeDueDate() = _state.update { it.copy(dueDatePicker = null) }

    /** Saves the date chosen in the picker, or removes the due date with null. */
    fun confirmDueDate(dueDate: LocalDate?) {
        val id = _state.value.dueDatePicker?.id ?: return
        // Every date is a valid one, so the picker has no problem to show and need not wait.
        closeDueDate()
        change(save = { setTodoDueDate(id, dueDate) })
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
