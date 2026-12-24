package com.example.todo.data

import com.example.todo.data.remote.FakeTodoServer
import com.example.todo.domain.TodoError
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** What a sync does beyond the scenarios: joining, cancellation, and failures halfway. */
@RunWith(RobolectricTestRunner::class)
class OfflineFirstTodoRepositoryTest {
    private val server = FakeTodoServer()
    private val device = Device("device", server)
    private val repository = device.repository

    /** Set by a pull that has begun; the pull waits for [finishPull]. */
    private val pullBegan = CompletableDeferred<Unit>()
    private val finishPull = CompletableDeferred<Unit>()

    private fun holdPull() {
        server.onPull = {
            pullBegan.complete(Unit)
            finishPull.await()
        }
    }

    @After
    fun close() = device.close()

    @Test
    fun `a sync that is asked for while one runs joins it`() = runTest {
        holdPull()
        val first = async { repository.sync() }
        pullBegan.await()
        // Undispatched: it has joined when this line is done.
        val second = async(start = CoroutineStart.UNDISPATCHED) { repository.sync() }

        finishPull.complete(Unit)
        first.await()
        second.await()

        assertEquals(1, server.pulls.size)

        repository.sync()
        assertEquals(2, server.pulls.size)
    }

    @Test
    fun `everyone who joined gets the failure, and the next sync starts anew`() = runTest {
        holdPull()
        val first = async { runCatching { repository.sync() } }
        pullBegan.await()
        val second = async(start = CoroutineStart.UNDISPATCHED) { runCatching { repository.sync() } }

        finishPull.completeExceptionally(TodoError.SyncFailed())

        assertIs<TodoError.SyncFailed>(first.await().exceptionOrNull())
        assertIs<TodoError.SyncFailed>(second.await().exceptionOrNull())

        server.onPull = {}
        repository.sync()
        assertEquals(1, server.pulls.size)
    }

    @Test
    fun `a cancelled caller does not stop the sync or the others who wait for it`() = runTest {
        repository.save(testTodo(1))
        holdPull()
        val first = launch { repository.sync() }
        pullBegan.await()
        val second = async(start = CoroutineStart.UNDISPATCHED) { repository.sync() }

        first.cancel()
        first.join()
        assertTrue(second.isActive)
        finishPull.complete(Unit)
        second.await()

        assertTrue(first.isCancelled)
        assertEquals(1, server.pulls.size)
        assertEquals(1, device.local.cursor())
    }

    @Test
    fun `when the second push fails, only the marks of the first are cleared`() = runTest {
        val todos = (1..501).map { testTodo(it) }
        for (todo in todos) repository.save(todo)
        server.onPush = { if (server.pushes.size == 1) throw TodoError.SyncFailed() }

        assertFailsWith<TodoError.SyncFailed> { repository.sync() }

        assertEquals(1, server.pushes.size)
        assertEquals(notKnown(*todos.toTypedArray()) - server.pushes.single().toSet(), device.local.pending())
        assertEquals(1, device.local.pending().size)
        assertEquals(emptyList(), server.pulls)
    }

    @Test
    fun `a change another device sent before this push still arrives`() = runTest {
        server.push(known(testTodo(1)))
        repository.save(testTodo(2))

        repository.sync()

        assertEquals(listOf(0L), server.pulls)
        assertEquals(listOf(testTodo(2), testTodo(1)), device.list())
    }

    @Test
    fun `an error of the database is thrown as it is and later syncs still run`() = runTest {
        device.local.close()

        repeat(2) {
            val error = assertNotNull(runCatching { repository.sync() }.exceptionOrNull())
            assertFalse(error is TodoError)
        }
        assertTrue(device.scope.isActive)
    }
}
