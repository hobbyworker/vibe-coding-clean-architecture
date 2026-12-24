package com.example.todo.presentation

import androidx.lifecycle.viewModelScope
import com.example.todo.domain.AddTodo
import com.example.todo.domain.DeleteDoneTodos
import com.example.todo.domain.DeleteTodo
import com.example.todo.domain.FakeTodoRepository
import com.example.todo.domain.ObserveToday
import com.example.todo.domain.ObserveTodos
import com.example.todo.domain.RenameTodo
import com.example.todo.domain.SetTodoDone
import com.example.todo.domain.SetTodoDueDate
import com.example.todo.domain.SyncTodos
import com.example.todo.domain.TestClock
import com.example.todo.domain.Todo
import com.example.todo.domain.TodoError
import com.example.todo.domain.TodoRepository
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.yield
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TodoListViewModelTest {
    private val clock = TestClock()
    private val milk = todo("milk", "Milk", "2026-01-01T00:00:00Z")
    private val tea = todo("tea", "Tea", "2025-12-31T00:00:00Z")
    private val repository = FakeTodoRepository(milk, tea)

    // runTest takes its virtual time from this dispatcher.
    @Before
    fun setMain() = Dispatchers.setMain(StandardTestDispatcher())

    @After
    fun resetMain() = Dispatchers.resetMain()

    // --- The list ---

    @Test
    fun `the list is unknown until it is read`() = runTest {
        val viewModel = viewModel(FakeTodoRepository())
        assertNull(viewModel.state.value.items)

        runCurrent()

        assertEquals(emptyList(), viewModel.state.value.items)
    }

    @Test
    fun `the list follows changes from other devices`() = runTest {
        val viewModel = startedViewModel()
        assertEquals(listOf("Milk", "Tea"), viewModel.titles())

        repository.put(tea.copy(title = "Green tea", updatedAt = Instant.parse("2026-01-02T00:00:00Z")))
        repository.put(milk.copy(deleted = true))
        runCurrent()

        assertEquals(listOf(TodoItem("tea", "Green tea", isDone = false)), viewModel.state.value.items)
    }

    @Test
    fun `done and delete change the list and sync each time`() = runTest {
        val viewModel = startedViewModel()

        viewModel.setDone("tea", true)
        runCurrent()
        assertEquals(true, viewModel.state.value.items?.single { it.id == "tea" }?.isDone)
        assertEquals(1, repository.syncCount)

        viewModel.delete("tea")
        runCurrent()
        assertEquals(listOf("Milk"), viewModel.titles())
        assertEquals(2, repository.syncCount)
    }

    @Test
    fun `done and delete of a to-do that is already gone do nothing`() = runTest {
        val viewModel = startedViewModel()
        repository.put(tea.copy(deleted = true))

        viewModel.setDone("tea", true)
        viewModel.delete("tea")
        runCurrent()

        assertEquals(emptyList(), repository.saved)
        assertEquals(listOf("Milk"), viewModel.titles())
    }

    @Test
    fun `the list changes without waiting for the sync`() = runTest {
        repository.onSync = { awaitCancellation() }
        val viewModel = startedViewModel()

        viewModel.editNewTitle("Eggs")
        viewModel.add()
        runCurrent()
        viewModel.delete("tea")
        runCurrent()

        assertEquals(setOf("Eggs", "Milk"), viewModel.titles().toSet())
        assertEquals("", viewModel.state.value.newTitle)
    }

    // --- Adding ---

    @Test
    fun `a successful add empties the field and syncs`() = runTest {
        clock.now = Instant.parse("2026-01-03T00:00:00Z")
        val viewModel = startedViewModel()

        viewModel.editNewTitle("  Eggs ")
        viewModel.add()
        runCurrent()

        assertEquals(listOf("Eggs", "Milk", "Tea"), viewModel.titles())
        assertEquals("", viewModel.state.value.newTitle)
        assertEquals(1, repository.syncCount)
    }

    @Test
    fun `an invalid title stays in the field with the problem until it is edited`() = runTest {
        val viewModel = startedViewModel()

        viewModel.editNewTitle("   ")
        viewModel.add()
        runCurrent()

        assertEquals("   ", viewModel.state.value.newTitle)
        assertEquals(Problem.InvalidTitle, viewModel.state.value.newTitleProblem)
        assertNull(viewModel.state.value.rename)
        assertEquals(emptyList(), repository.saved)
        assertEquals(0, repository.syncCount)

        viewModel.editNewTitle("   E")
        assertNull(viewModel.state.value.newTitleProblem)
    }

    @Test
    fun `pressing add twice adds one to-do`() = runTest {
        val viewModel = startedViewModel()

        viewModel.editNewTitle("Eggs")
        viewModel.add()
        viewModel.add()
        runCurrent()

        assertEquals(listOf("Eggs"), repository.saved.map { it.title })
        assertNull(viewModel.state.value.newTitleProblem)
    }

    @Test
    fun `what is typed while a to-do is being added stays`() = runTest {
        val viewModel = startedViewModel()

        viewModel.editNewTitle("Eggs")
        viewModel.add()
        viewModel.editNewTitle("Bread")
        runCurrent()

        assertEquals(listOf("Eggs"), repository.saved.map { it.title })
        assertEquals("Bread", viewModel.state.value.newTitle)
    }

    // --- Renaming ---

    @Test
    fun `a rename starts with the title, and closes the dialog and syncs when saved`() = runTest {
        val viewModel = startedViewModel()

        viewModel.openRename(viewModel.item("tea"))
        assertEquals(RenameDialog("tea", "Tea"), viewModel.state.value.rename)
        viewModel.editRename("Green tea")
        viewModel.confirmRename()
        runCurrent()

        assertNull(viewModel.state.value.rename)
        assertEquals("Green tea", viewModel.item("tea").title)
        assertEquals(1, repository.syncCount)
    }

    @Test
    fun `an invalid title stays in the dialog, and the problem is not at the field`() = runTest {
        val viewModel = startedViewModel()

        viewModel.openRename(viewModel.item("tea"))
        viewModel.editRename(" ")
        viewModel.confirmRename()
        runCurrent()

        assertEquals(RenameDialog("tea", " ", Problem.InvalidTitle), viewModel.state.value.rename)
        assertNull(viewModel.state.value.newTitleProblem)
        assertEquals(emptyList(), repository.saved)

        viewModel.editRename(" G")
        assertEquals(RenameDialog("tea", " G"), viewModel.state.value.rename)
    }

    @Test
    fun `renaming a to-do that was deleted meanwhile closes the dialog`() = runTest {
        val viewModel = startedViewModel()

        viewModel.openRename(viewModel.item("tea"))
        repository.put(tea.copy(deleted = true))
        viewModel.editRename("Green tea")
        viewModel.confirmRename()
        runCurrent()

        assertNull(viewModel.state.value.rename)
        assertEquals(emptyList(), repository.saved)
        assertEquals(listOf("Milk"), viewModel.titles())
    }

    @Test
    fun `cancelling a rename changes nothing`() = runTest {
        val viewModel = startedViewModel()

        viewModel.openRename(viewModel.item("tea"))
        viewModel.editRename("Green tea")
        viewModel.closeRename()
        runCurrent()

        assertNull(viewModel.state.value.rename)
        assertEquals(emptyList(), repository.saved)
    }

    @Test
    fun `a rename that ends late leaves the dialog of another to-do open`() = runTest {
        val viewModel = startedViewModel()

        viewModel.openRename(viewModel.item("tea"))
        viewModel.editRename("Green tea")
        viewModel.confirmRename()
        viewModel.openRename(viewModel.item("milk"))
        runCurrent()

        assertEquals("Green tea", viewModel.item("tea").title)
        assertEquals(RenameDialog("milk", "Milk"), viewModel.state.value.rename)
    }

    // --- Due dates ---

    @Test
    fun `the picker starts with the due date, and saving or removing one closes it and syncs`() = runTest {
        val viewModel = startedViewModel()
        val day = LocalDate.parse("2026-01-31")

        viewModel.openDueDate(viewModel.item("tea"))
        assertEquals(DueDatePicker("tea", null), viewModel.state.value.dueDatePicker)
        viewModel.confirmDueDate(day)
        runCurrent()
        assertNull(viewModel.state.value.dueDatePicker)
        assertEquals(day, viewModel.item("tea").dueDate)
        assertEquals(1, repository.syncCount)

        viewModel.openDueDate(viewModel.item("tea"))
        assertEquals(DueDatePicker("tea", day), viewModel.state.value.dueDatePicker)
        viewModel.confirmDueDate(null)
        runCurrent()
        assertNull(viewModel.item("tea").dueDate)
        assertEquals(2, repository.syncCount)
    }

    @Test
    fun `closing the picker changes nothing, and a to-do deleted meanwhile is no problem`() = runTest {
        val viewModel = startedViewModel()

        viewModel.openDueDate(viewModel.item("tea"))
        viewModel.closeDueDate()
        viewModel.openDueDate(viewModel.item("tea"))
        repository.put(tea.copy(deleted = true))
        viewModel.confirmDueDate(LocalDate.parse("2026-01-31"))
        runCurrent()

        assertNull(viewModel.state.value.dueDatePicker)
        assertEquals(emptyList(), repository.saved)
    }

    @Test
    fun `a to-do becomes overdue at midnight while the screen is open`() = runTest {
        clock.now = Instant.parse("2026-01-01T23:59:30Z")
        repository.put(tea.copy(dueDate = LocalDate.parse("2026-01-01")))
        repository.put(milk.copy(dueDate = LocalDate.parse("2025-12-31")))
        val viewModel = startedViewModel()
        // Also before the screen may sync.
        assertEquals(listOf(true, false), viewModel.state.value.items?.map { it.isOverdue })

        viewModel.onForeground()
        runCurrent()
        clock.now = Instant.parse("2026-01-02T00:00:00Z")
        advanceTimeBy(31.seconds)
        assertEquals(listOf(true, true), viewModel.state.value.items?.map { it.isOverdue })

        viewModel.setDone("tea", true)
        runCurrent()
        assertEquals(false, viewModel.item("tea").isOverdue)
        viewModel.onBackground()
    }

    // --- Deleting the done to-dos ---

    @Test
    fun `confirming deletes the done to-dos, closes the dialog and syncs once`() = runTest {
        repository.put(tea.copy(isDone = true))
        val viewModel = startedViewModel()
        assertEquals(1, viewModel.state.value.doneCount)

        viewModel.openDeleteDone()
        assertEquals(DeleteDoneDialog(1), viewModel.state.value.deleteDone)
        viewModel.confirmDeleteDone()
        viewModel.confirmDeleteDone()
        runCurrent()

        assertNull(viewModel.state.value.deleteDone)
        assertEquals(listOf("Milk"), viewModel.titles())
        assertEquals(0, viewModel.state.value.doneCount)
        assertEquals(1, repository.syncCount)
    }

    @Test
    fun `cancelling deletes nothing, and the dialog does not open when nothing is done`() = runTest {
        val viewModel = startedViewModel()
        viewModel.openDeleteDone()
        assertNull(viewModel.state.value.deleteDone)

        repository.put(tea.copy(isDone = true))
        runCurrent()
        assertNull(viewModel.state.value.deleteDone)
        viewModel.openDeleteDone()
        viewModel.closeDeleteDone()
        runCurrent()

        assertNull(viewModel.state.value.deleteDone)
        assertEquals(emptyList(), repository.saved)
    }

    @Test
    fun `the number follows the list, and the dialog closes when no done to-do is left`() = runTest {
        repository.put(tea.copy(isDone = true))
        val viewModel = startedViewModel()
        viewModel.openDeleteDone()

        repository.put(milk.copy(isDone = true))
        runCurrent()
        assertEquals(DeleteDoneDialog(2), viewModel.state.value.deleteDone)

        repository.put(milk)
        repository.put(tea)
        runCurrent()
        assertNull(viewModel.state.value.deleteDone)
        viewModel.confirmDeleteDone()
        runCurrent()
        assertEquals(emptyList(), repository.saved)
    }

    // --- Saving ---

    @Test
    fun `changes to one to-do at the same time are all kept`() = runTest {
        // Lets another change in between the read and the save of a use case.
        val slow = object : TodoRepository by repository {
            override suspend fun get(id: String): Todo? = repository.get(id).also { yield() }
        }
        val viewModel = startedViewModel(slow)

        viewModel.setDone("tea", true)
        viewModel.openRename(viewModel.item("tea"))
        viewModel.editRename("Green tea")
        viewModel.confirmRename()
        runCurrent()

        assertEquals(TodoItem("tea", "Green tea", isDone = true), viewModel.item("tea"))
    }

    @Test
    fun `changes are saved when the screen closes before they are done`() = runTest {
        val gate = CompletableDeferred<Unit>()
        val slow = object : TodoRepository by repository {
            override suspend fun get(id: String): Todo? = repository.get(id).also { gate.await() }
        }
        val viewModel = startedViewModel(slow)

        viewModel.setDone("tea", true)
        viewModel.delete("milk")
        runCurrent()
        viewModel.viewModelScope.cancel()
        gate.complete(Unit)
        runCurrent()

        assertEquals(listOf("tea", "milk"), repository.saved.map { it.id })
    }

    // --- Syncing ---

    @Test
    fun `a failed sync is shown until one succeeds, and changes go on`() = runTest {
        repository.onSync = { throw TodoError.SyncFailed() }
        val viewModel = startedViewModel()

        viewModel.setDone("tea", true)
        runCurrent()
        assertEquals(Problem.SyncFailed, viewModel.state.value.syncProblem)

        viewModel.delete("milk")
        runCurrent()
        assertEquals(listOf("Tea"), viewModel.titles())
        assertEquals(Problem.SyncFailed, viewModel.state.value.syncProblem)

        repository.onSync = {}
        viewModel.setDone("tea", false)
        runCurrent()
        assertNull(viewModel.state.value.syncProblem)
    }

    @Test
    fun `syncs at once in front, then every 60 seconds, until it leaves`() = runTest {
        val viewModel = startedViewModel()
        assertEquals(0, repository.syncCount)

        viewModel.onForeground()
        runCurrent()
        assertEquals(1, repository.syncCount)
        advanceTimeBy(59.seconds)
        runCurrent()
        assertEquals(1, repository.syncCount)
        advanceTimeBy(1.seconds)
        runCurrent()
        assertEquals(2, repository.syncCount)

        viewModel.onBackground()
        advanceTimeBy(600.seconds)
        runCurrent()
        assertEquals(2, repository.syncCount)

        viewModel.onForeground()
        runCurrent()
        assertEquals(3, repository.syncCount)
        viewModel.onBackground()
    }

    @Test
    fun `the 60 seconds go on while syncs fail`() = runTest {
        repository.onSync = { throw TodoError.SyncFailed() }
        val viewModel = startedViewModel()

        viewModel.onForeground()
        runCurrent()
        assertNotNull(viewModel.state.value.syncProblem)
        repository.onSync = {}
        advanceTimeBy(60.seconds)
        runCurrent()

        assertNull(viewModel.state.value.syncProblem)
        viewModel.onBackground()
    }

    private fun viewModel(repository: TodoRepository) = TodoListViewModel(
        ObserveTodos(repository),
        AddTodo(repository, clock, newId = { "new" }),
        RenameTodo(repository, clock),
        SetTodoDone(repository, clock),
        SetTodoDueDate(repository, clock),
        DeleteTodo(repository, clock),
        DeleteDoneTodos(repository, clock),
        SyncTodos(repository),
        ObserveToday(clock, zone = { ZoneOffset.UTC }),
    )

    /** A view model that has read the list. */
    private fun TestScope.startedViewModel(from: TodoRepository = repository) =
        viewModel(from).also { runCurrent() }

    private fun TodoListViewModel.titles() = state.value.items.orEmpty().map { it.title }

    private fun TodoListViewModel.item(id: String) = state.value.items.orEmpty().single { it.id == id }

    private fun todo(id: String, title: String, updatedAt: String) =
        Todo(id, title, isDone = false, updatedAt = Instant.parse(updatedAt), dueDate = null, deleted = false)
}
