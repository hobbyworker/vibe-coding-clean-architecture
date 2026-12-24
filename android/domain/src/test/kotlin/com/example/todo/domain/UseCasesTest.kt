package com.example.todo.domain

import java.time.Instant
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Test

private const val ID = "00000000-0000-4000-8000-000000000001"
private const val OTHER_ID = "00000000-0000-4000-8000-000000000002"

class UseCasesTest {
    private val before = Instant.parse("2026-01-01T00:00:00.500Z")
    private val clock = TestClock(Instant.parse("2026-01-01T00:01:00.123456789Z"))
    private val nowInMillis = Instant.parse("2026-01-01T00:01:00.123Z")

    private val milk = Todo(ID, "Buy milk", isDone = false, updatedAt = before, deleted = false)
    private val repository = FakeTodoRepository(milk)

    private val add = AddTodo(repository, clock, newId = { OTHER_ID })
    private val rename = RenameTodo(repository, clock)
    private val setDone = SetTodoDone(repository, clock)
    private val delete = DeleteTodo(repository, clock)

    /** The use cases that change an existing to-do, each with a change that is really one. */
    private val changes: Map<String, suspend (String) -> Unit> = mapOf(
        "rename" to { id -> rename(id, "Buy tea") },
        "setDone" to { id -> setDone(id, true) },
        "delete" to { id -> delete(id) },
    )

    @OptIn(ExperimentalCoroutinesApi::class) // UnconfinedTestDispatcher
    @Test
    fun `observe gives the list and every change of it`() = runTest {
        val lists = mutableListOf<List<Todo>>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { ObserveTodos(repository)().toList(lists) }

        add("Buy tea")
        delete(ID)

        val tea = Todo(OTHER_ID, "Buy tea", isDone = false, updatedAt = nowInMillis, deleted = false)
        assertEquals(listOf(listOf(milk), listOf(tea, milk), listOf(tea)), lists)
    }

    @Test
    fun `equal times are ordered by id`() = runTest {
        repository.put(milk.copy(id = OTHER_ID))
        repository.put(milk.copy(id = ID.replaceFirst('0', 'a')))

        val ids = ObserveTodos(repository)().first().map { it.id }

        assertEquals(listOf(ID, OTHER_ID, ID.replaceFirst('0', 'a')), ids)
    }

    @Test
    fun `add saves a new to-do with a trimmed title and the time in milliseconds`() = runTest {
        add("  Buy tea\n")

        assertEquals(listOf(Todo(OTHER_ID, "Buy tea", isDone = false, nowInMillis, deleted = false)), repository.saved)
    }

    @Test
    fun `add refuses an invalid title and saves nothing`() = runTest {
        assertFailsWith<TodoError.InvalidTitle> { add("   ") }

        assertEquals(emptyList(), repository.saved)
    }

    @Test
    fun `rename saves the trimmed title`() = runTest {
        rename(ID, " Buy tea ")

        assertEquals(listOf(milk.copy(title = "Buy tea", updatedAt = nowInMillis)), repository.saved)
    }

    @Test
    fun `rename refuses an invalid title and saves nothing`() = runTest {
        assertFailsWith<TodoError.InvalidTitle> { rename(ID, "   ") }

        assertEquals(emptyList(), repository.saved)
    }

    @Test
    fun `rename to the same title after trimming saves nothing`() = runTest {
        rename(ID, "  Buy milk  ")

        assertEquals(emptyList(), repository.saved)
    }

    @Test
    fun `setDone saves both ways`() = runTest {
        setDone(ID, true)
        setDone(ID, false)

        val done = milk.copy(isDone = true, updatedAt = nowInMillis)
        assertEquals(listOf(done, done.copy(isDone = false, updatedAt = nowInMillis.plusMillis(1))), repository.saved)
    }

    @Test
    fun `setDone to the same value saves nothing`() = runTest {
        setDone(ID, false)

        assertEquals(emptyList(), repository.saved)
    }

    @Test
    fun `delete saves the to-do as deleted`() = runTest {
        delete(ID)

        assertEquals(listOf(milk.copy(deleted = true, updatedAt = nowInMillis)), repository.saved)
    }

    @Test
    fun `a to-do that does not exist or is deleted is not found`() = runTest {
        repository.put(milk.copy(deleted = true))

        for ((name, change) in changes) {
            assertFailsWith<TodoError.NotFound>("$name, deleted") { change(ID) }
            assertFailsWith<TodoError.NotFound>("$name, unknown") { change(OTHER_ID) }
        }
        // Changes that would change nothing are no exception.
        assertFailsWith<TodoError.NotFound> { rename(ID, milk.title) }
        assertFailsWith<TodoError.NotFound> { setDone(ID, milk.isDone) }
        assertEquals(emptyList(), repository.saved)
    }

    @Test
    fun `updatedAt grows by 1 ms when the clock stands still or goes back`() = runTest {
        val notLater = mapOf(
            "same time" to before,
            "later within the same millisecond" to before.plusNanos(999_999),
            "an hour back" to before.minusSeconds(3600),
        )
        for ((clockName, now) in notLater) {
            clock.now = now
            for ((name, change) in changes) {
                repository.put(milk)
                change(ID)
                assertEquals(before.plusMillis(1), repository.get(ID)?.updatedAt, "$name, $clockName")
            }
        }
    }

    @Test
    fun `sync asks the repository`() = runTest {
        SyncTodos(repository)()

        assertEquals(1, repository.syncCount)
    }

    @Test
    fun `sync passes the failure on`() = runTest {
        val failure = TodoError.SyncFailed()
        repository.onSync = { throw failure }

        assertSame(failure, assertFailsWith<TodoError.SyncFailed> { SyncTodos(repository)() })
    }
}
