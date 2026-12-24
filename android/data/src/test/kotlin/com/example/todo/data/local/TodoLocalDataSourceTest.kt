package com.example.todo.data.local

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.example.todo.data.START
import com.example.todo.data.known
import com.example.todo.data.notKnown
import com.example.todo.data.testId
import com.example.todo.data.testTodo
import com.example.todo.domain.Todo
import com.example.todo.domain.TodoError
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TodoLocalDataSourceTest {
    private var local = open()

    private fun open() = TodoLocalDataSource.open(ApplicationProvider.getApplicationContext(), "test.db")

    @After
    fun close() = local.close()

    @Test
    fun `a new database is empty and its cursor is 0`() = runTest {
        assertEquals(emptyList(), local.observe().first())
        assertEquals(emptyList(), local.pending())
        assertEquals(0, local.cursor())
        assertNull(local.get(testId(1)))
    }

    @Test
    fun `a change is saved whole and marked pending`() = runTest {
        local.applyPull(known(testTodo(1)), latestRevision = 1)
        val changed = testTodo(1, "Changed").copy(isDone = true, updatedAt = START.plusMillis(9), deleted = true)

        local.savePending(listOf(changed))

        assertEquals(changed, local.get(testId(1)))
        assertEquals(known(changed), local.pending())
    }

    @Test
    fun `the list is newest first, equal times by id, without deleted ones`() = runTest {
        val old = testTodo(1)
        val twin = testTodo(2).copy(updatedAt = START.plusMillis(3))
        val new = testTodo(3)
        val deleted = testTodo(4).copy(deleted = true)
        for (todo in listOf(new, deleted, old, twin)) local.savePending(listOf(todo))

        assertEquals(listOf(twin, new, old), local.observe().first())
    }

    @Test
    fun `the list is emitted again when it changes, and not when only a mark does`() = runTest {
        val lists = Channel<List<Todo>>(Channel.UNLIMITED)
        backgroundScope.launch { local.observe().collect(lists::send) }
        assertEquals(emptyList(), lists.receive())

        local.savePending(listOf(testTodo(1)))
        assertEquals(listOf(testTodo(1)), lists.receive())

        local.clearPending(notKnown(testTodo(1)))
        local.savePending(listOf(testTodo(2)))
        assertEquals(listOf(testTodo(2), testTodo(1)), lists.receive())
    }

    @Test
    fun `only the to-dos that did not change since they were sent lose their mark`() = runTest {
        val sent = listOf(testTodo(1), testTodo(2))
        for (todo in sent + testTodo(3)) local.savePending(listOf(todo))
        val changedAgain = testTodo(2, "Changed again").copy(updatedAt = START.plusMillis(9))
        local.savePending(listOf(changedAgain))

        local.clearPending(notKnown(*sent.toTypedArray()))

        assertEquals(notKnown(testTodo(3), changedAgain), local.pending())
    }

    @Test
    fun `a pull is saved with its cursor, except what is pending here`() = runTest {
        local.applyPull(known(testTodo(1), testTodo(2)), latestRevision = 2)
        val mine = testTodo(1, "Mine").copy(updatedAt = START.plusMillis(9))
        local.savePending(listOf(mine))
        val theirs = testTodo(2, "Theirs")

        local.applyPull(known(testTodo(1, "Theirs"), theirs, testTodo(3)), latestRevision = 5)

        assertEquals(listOf(mine, testTodo(3), theirs), local.observe().first())
        assertEquals(known(mine), local.pending())
        assertEquals(5, local.cursor())
    }

    @Test
    fun `a write that fails halfway changes nothing`() = runTest {
        local.savePending(listOf(testTodo(1)))
        local.savePending(listOf(testTodo(2)))
        failInDatabase("INSERT ON sync_cursor")
        failInDatabase("UPDATE OF title ON todos WHEN OLD.id = '${testId(2)}'")
        failInDatabase("UPDATE OF pending ON todos WHEN OLD.id = '${testId(2)}'")

        assertNotNull(runCatching { local.applyPull(known(testTodo(3)), latestRevision = 3) }.exceptionOrNull())
        assertNotNull(runCatching { local.clearPending(notKnown(testTodo(1), testTodo(2))) }.exceptionOrNull())

        val deleted = listOf(testTodo(1), testTodo(2)).map { it.copy(deleted = true) }
        assertNotNull(runCatching { local.savePending(deleted) }.exceptionOrNull())

        assertNull(local.get(testId(3)))
        assertEquals(0, local.cursor())
        assertEquals(notKnown(testTodo(1), testTodo(2)), local.pending())
    }

    /** Makes the database refuse the write that [event] describes. */
    private fun failInDatabase(event: String) {
        local.close()
        val file = ApplicationProvider.getApplicationContext<Context>().getDatabasePath("test.db")
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READWRITE).use {
            val name = "fail_${event.hashCode().toUInt()}"
            it.execSQL("CREATE TRIGGER $name BEFORE $event BEGIN SELECT RAISE(ABORT, 'test'); END")
        }
        local = open()
    }

    @Test
    fun `the list, the marks and the cursor survive closing the database`() = runTest {
        local.applyPull(known(testTodo(1)), latestRevision = 7)
        local.savePending(listOf(testTodo(2)))
        local.close()

        local = open()

        assertEquals(listOf(testTodo(2), testTodo(1)), local.observe().first())
        assertEquals(notKnown(testTodo(2)), local.pending())
        assertEquals(7, local.cursor())
    }

    @Test
    fun `a due date is known once the server sent it or the user set it, and stays known`() = runTest {
        val day = LocalDate.parse("2026-12-31")
        local.savePending(listOf(testTodo(1)))
        assertEquals(notKnown(testTodo(1)), local.pending())

        local.savePending(listOf(testTodo(1).copy(dueDate = day)))
        assertEquals(known(testTodo(1).copy(dueDate = day)), local.pending())
        local.savePending(listOf(testTodo(1)))
        assertEquals(known(testTodo(1)), local.pending())

        local.applyPull(known(testTodo(2).copy(dueDate = day)), latestRevision = 1)
        assertEquals(day, local.get(testId(2))?.dueDate)
        local.savePending(listOf(testTodo(2)))
        assertEquals(known(testTodo(1), testTodo(2)), local.pending())
    }

    @Test
    fun `an error of the database is thrown as it is`() = runTest {
        local.close()

        val error = assertNotNull(runCatching { local.savePending(listOf(testTodo(1))) }.exceptionOrNull())

        assertFalse(error is TodoError)
    }
}
