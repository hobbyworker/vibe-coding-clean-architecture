package com.example.todo.data.remote

import com.example.todo.data.known
import com.example.todo.data.notKnown
import com.example.todo.domain.Todo
import java.time.Instant
import java.time.LocalDate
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
        val day = LocalDate.parse("2026-12-31")
        val milk = Todo(UUID.randomUUID().toString(), "우유 🥛", isDone = true, now, dueDate = day, deleted = false)
        val tea = Todo(UUID.randomUUID().toString(), "Tea", false, now.plusMillis(120), dueDate = null, deleted = true)

        remote.push(known(milk, tea))

        val pulled = remote.pull(since = before)
        assertEquals(known(milk, tea), pulled.changes)
        assertTrue(pulled.latestRevision >= before + 2)

        // Without its due date, as an app that does not know it sends it.
        remote.push(notKnown(milk.copy(dueDate = null)))
        assertEquals(known(milk), remote.pull(since = pulled.latestRevision).changes)
    }
}
