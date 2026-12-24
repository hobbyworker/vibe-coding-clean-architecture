package com.example.todo.data.remote

import com.example.todo.domain.Todo
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The app's side of the API against the real server at TODO_SERVER_URL. Skipped when that is not set. */
@RunWith(RobolectricTestRunner::class)
class LiveServerTest {
    @Test
    fun `what is pushed comes back in a pull`() = runTest {
        val serverUrl = System.getenv("TODO_SERVER_URL").orEmpty()
        assumeTrue("TODO_SERVER_URL is not set", serverUrl.isNotEmpty())
        val remote = RetrofitTodoRemoteDataSource(serverUrl)
        val before = remote.pull(since = 0).latestRevision
        val now = Instant.now().truncatedTo(ChronoUnit.SECONDS)
        // Times with and without a fraction: Instant writes them in different lengths.
        val milk = Todo(UUID.randomUUID().toString(), "우유 🥛", isDone = true, updatedAt = now, deleted = false)
        val tea = Todo(UUID.randomUUID().toString(), "Tea", false, updatedAt = now.plusMillis(120), deleted = true)

        remote.push(listOf(milk, tea))

        val pulled = remote.pull(since = before)
        assertEquals(listOf(milk, tea), pulled.todos)
        assertTrue(pulled.latestRevision >= before + 2)
    }
}
