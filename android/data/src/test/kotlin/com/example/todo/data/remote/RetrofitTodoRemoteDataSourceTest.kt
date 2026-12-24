package com.example.todo.data.remote

import com.example.todo.data.START
import com.example.todo.data.known
import com.example.todo.data.notKnown
import com.example.todo.data.testId
import com.example.todo.data.testTodo
import com.example.todo.domain.TodoError
import java.time.Duration
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.SocketEffect
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class RetrofitTodoRemoteDataSourceTest {
    private val server = MockWebServer()
    private val remote by lazy {
        RetrofitTodoRemoteDataSource(server.url("/").toString(), timeout = Duration.ofMillis(500))
    }

    private val todoJson = """{"id":"${testId(1)}","title":"우유 🥛","isDone":true,""" +
        """"updatedAt":"2026-01-01T00:00:00.123Z","deleted":false,"revision":7}"""

    @Before
    fun start() = server.start()

    @After
    fun close() = server.close()

    private fun answer(body: String, code: Int = 200) = server.enqueue(
        MockResponse.Builder().code(code).addHeader("Content-Type", "application/json").body(body).build(),
    )

    private suspend fun assertBothFail(prepare: () -> Unit) {
        prepare()
        assertFailsWith<TodoError.SyncFailed> { remote.push(known(testTodo(1))) }
        prepare()
        assertFailsWith<TodoError.SyncFailed> { remote.pull(0) }
    }

    @Test
    fun `a push sends whole to-dos in the form of the API`() = runTest {
        answer("""{"changes":[$todoJson],"latestRevision":7}""")

        remote.push(notKnown(testTodo(1, "우유 🥛").copy(isDone = true, updatedAt = START)))

        val request = server.takeRequest()
        assertEquals("POST /todos/changes", "${request.method} ${request.target}")
        assertTrue(request.headers["Content-Type"].orEmpty().startsWith("application/json"))
        val expected = """{"changes":[{"id":"${testId(1)}","title":"우유 🥛","isDone":true,""" +
            """"updatedAt":"2026-01-01T00:00:00.123Z","deleted":false}]}"""
        assertEquals(Json.parseToJsonElement(expected), Json.parseToJsonElement(request.body!!.utf8()))
    }

    @Test
    fun `a pull asks for what is after the cursor and reads the answer`() = runTest {
        answer("""{"changes":[$todoJson],"latestRevision":9}""")

        val pulled = remote.pull(since = 6)

        assertEquals("GET /todos/changes?since=6", server.takeRequest().let { "${it.method} ${it.target}" })
        val todo = testTodo(1, "우유 🥛").copy(isDone = true, updatedAt = START)
        assertEquals(PulledChanges(notKnown(todo), latestRevision = 9), pulled)
    }

    @Test
    fun `a due date is sent as a date, as null, or not at all`() = runTest {
        val dated = testTodo(1).copy(dueDate = LocalDate.parse("2026-12-31"))
        answer("""{"changes":[],"latestRevision":7}""")

        remote.push(known(dated, testTodo(2)) + notKnown(testTodo(3)))

        val body = Json.parseToJsonElement(server.takeRequest().body!!.utf8()).jsonObject
        val sent = body.getValue("changes").jsonArray.map { it.jsonObject }
        assertEquals(listOf(JsonPrimitive("2026-12-31"), JsonNull, null), sent.map { it["dueDate"] })
        assertEquals(listOf(true, true, false), sent.map { "dueDate" in it })
    }

    @Test
    fun `a due date is read as a date, as none, or as not known`() = runTest {
        val json = listOf(""","dueDate":"2026-12-31"}""", ""","dueDate":null}""", "}").map { todoJson.dropLast(1) + it }
        answer("""{"changes":$json,"latestRevision":7}""")

        val changes = remote.pull(0).changes

        assertEquals(listOf(LocalDate.parse("2026-12-31"), null, null), changes.map { it.todo.dueDate })
        assertEquals(listOf(true, true, false), changes.map { it.dueDateKnown })
    }

    @Test
    fun `a due date that is not a date is syncFailed`() = runTest {
        for (value in listOf("\"soon\"", "\"2026-02-30\"", "20261231")) {
            answer("""{"changes":[${todoJson.dropLast(1)},"dueDate":$value}],"latestRevision":7}""")
            assertFailsWith<TodoError.SyncFailed>(value) { remote.pull(0) }
        }
    }

    @Test
    fun `fields the app does not know are ignored`() = runTest {
        val newerTodo = todoJson.dropLast(1) + ""","priority":1,"tags":[{"name":"home"}]}"""
        val body = """{"changes":[$newerTodo],"latestRevision":9,"serverTime":{"zone":null}}"""
        val todo = testTodo(1, "우유 🥛").copy(isDone = true, updatedAt = START)

        answer(body)
        remote.push(notKnown(todo))
        answer(body)

        assertEquals(PulledChanges(notKnown(todo), latestRevision = 9), remote.pull(0))
    }

    @Test
    fun `a missing field is syncFailed even next to an unknown one`() = runTest {
        val withoutTitle = todoJson.replace("\"title\"", "\"name\"")

        assertBothFail { answer("""{"changes":[$withoutTitle],"latestRevision":7}""") }
    }

    @Test
    fun `an answer other than 2xx is syncFailed`() = runTest {
        for (code in listOf(400, 404, 500)) {
            assertBothFail { answer("""{"error":{"code":"invalid_request","message":"No."}}""", code) }
        }
    }

    @Test
    fun `an answer the app cannot read is syncFailed`() = runTest {
        for (body in listOf("", "<html>", "[]", "{}", """{"changes":[{}],"latestRevision":1}""")) {
            assertBothFail { answer(body) }
        }
        assertBothFail { server.enqueue(MockResponse.Builder().code(204).build()) }

        answer("""{"changes":[${todoJson.replace("2026-01-01T", "yesterday ")}],"latestRevision":7}""")
        assertFailsWith<TodoError.SyncFailed> { remote.pull(0) }
    }

    @Test
    fun `no answer in time is syncFailed`() = runTest {
        assertBothFail { server.enqueue(MockResponse.Builder().onResponseStart(SocketEffect.Stall).build()) }
    }

    @Test
    fun `no connection is syncFailed`() = runTest {
        remote // The address is taken while the server still runs.
        server.close()

        assertBothFail {}
    }

    @Test
    fun `a cancelled call stays cancelled`() = runTest {
        server.enqueue(MockResponse.Builder().onResponseStart(SocketEffect.Stall).build())
        val thrown = CompletableDeferred<Throwable>()
        val pull = async(Dispatchers.IO) {
            try {
                remote.pull(0)
            } catch (error: Throwable) {
                thrown.complete(error)
                throw error
            }
        }
        withContext(Dispatchers.IO) { server.takeRequest() }

        pull.cancel()

        assertTrue(thrown.await() is CancellationException)
    }
}
