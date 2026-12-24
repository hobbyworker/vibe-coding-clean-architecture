package com.example.todo.data

import com.example.todo.data.remote.FakeTodoServer
import com.example.todo.domain.ObserveToday
import com.example.todo.domain.TodoError
import com.example.todo.domain.isOverdue
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The scenarios A1–A20 of spec/scenarios.md. */
@RunWith(RobolectricTestRunner::class)
class AppScenariosTest {
    private val server = FakeTodoServer()
    private val a = Device("a", server)
    private val b = Device("b", server)

    @After
    fun close() {
        a.close()
        b.close()
    }

    @Test
    fun `a01_an added to-do is on top at once and pending`() = runTest {
        a.add("Buy milk")
        a.clock.now = START.plusSeconds(1)

        a.add("Buy tea")

        assertEquals(listOf("Buy tea", "Buy milk"), a.titles())
        assertEquals(listOf("Buy milk", "Buy tea"), a.pendingTitles())
        assertTrue(server.pushes.isEmpty())
    }

    @Test
    fun `a02_a title of only spaces is refused and not saved`() = runTest {
        assertFailsWith<TodoError.InvalidTitle> { a.add("   ") }

        assertEquals(emptyList(), a.list())
        assertEquals(emptyList(), a.local.pending())
    }

    @Test
    fun `a03_rename, done and delete change the list at once`() = runTest {
        a.add("Buy milk")
        val id = a.idOf("Buy milk")

        a.rename(id, "Buy tea")
        assertEquals(listOf("Buy tea"), a.titles())

        a.setDone(id, true)
        assertEquals(listOf(true), a.list().map { it.isDone })

        a.delete(id)
        assertEquals(emptyList(), a.list())
    }

    @Test
    fun `a04_changes made while the server is unreachable are sent once it is back`() = runTest {
        a.add("Buy milk")
        a.sync()
        server.reachable = false
        a.rename(a.idOf("Buy milk"), "Buy oat milk")
        a.clock.now = START.plusSeconds(1)
        a.add("Buy tea")

        assertFailsWith<TodoError.SyncFailed> { a.sync() }
        assertEquals(listOf("Buy oat milk", "Buy tea"), a.pendingTitles())

        server.reachable = true
        a.sync()

        assertEquals(emptyList(), a.pendingTitles())
        assertEquals(listOf("Buy oat milk", "Buy tea"), server.todos.map { it.title })
        assertEquals(listOf("Buy tea", "Buy oat milk"), a.titles())
    }

    @Test
    fun `a05_a to-do added on one device appears on the other`() = runTest {
        a.add("Buy milk")
        a.sync()

        b.sync()

        assertEquals(a.list(), b.list())
        assertEquals(listOf("Buy milk"), b.titles())
        assertEquals(emptyList(), b.pendingTitles())
    }

    @Test
    fun `a06_the rename the server received last wins on both devices`() = runTest {
        a.add("Buy milk")
        a.sync()
        b.sync()
        val id = a.idOf("Buy milk")
        // A's change is the newer one by its clock: only the order at the server counts.
        a.clock.now = START.plusSeconds(60)
        a.rename(id, "From A")
        b.rename(id, "From B")

        a.sync()
        b.sync()
        a.sync()

        assertEquals(listOf("From B"), a.titles())
        assertEquals(listOf("From B"), b.titles())
    }

    @Test
    fun `a07_a pull does not overwrite a pending change, which is sent next and wins`() = runTest {
        a.add("Buy milk")
        a.sync()
        b.sync()
        val id = a.idOf("Buy milk")
        b.rename(id, "From B")
        b.sync()
        // The push of this sync has nothing to send; the change comes between it and the pull.
        server.onPull = { a.rename(id, "From A") }

        a.sync()

        assertEquals(listOf("From A"), a.titles())
        assertEquals(listOf("From A"), a.pendingTitles())
        assertEquals(listOf("From B"), server.todos.map { it.title })

        server.onPull = {}
        a.sync()
        b.sync()

        assertEquals(listOf("From A"), a.titles())
        assertEquals(listOf("From A"), b.titles())
    }

    @Test
    fun `a08_a sync that fails while pulling loses nothing`() = runTest {
        b.add("From B")
        b.sync()
        a.sync()
        val cursor = a.local.cursor()
        b.add("From B later")
        b.sync()
        a.add("From A")
        server.onPull = { throw TodoError.SyncFailed() }

        assertFailsWith<TodoError.SyncFailed> { a.sync() }

        assertEquals(setOf("From B", "From B later", "From A"), server.todos.map { it.title }.toSet())
        assertEquals(cursor, a.local.cursor())
        assertEquals(setOf("From B", "From A"), a.titles().toSet())

        server.onPull = {}
        a.sync()

        assertEquals(setOf("From B", "From B later", "From A"), a.titles().toSet())
        assertEquals(server.latestRevision, a.local.cursor())
    }

    @Test
    fun `a09_a change made while the to-do is being sent stays pending for the next sync`() = runTest {
        a.add("Buy milk")
        val id = a.idOf("Buy milk")
        server.onPush = { a.rename(id, "Buy tea") }

        a.sync()

        assertEquals(listOf("Buy milk"), server.todos.map { it.title })
        assertEquals(listOf("Buy tea"), a.titles())
        assertEquals(listOf("Buy tea"), a.pendingTitles())

        server.onPush = {}
        a.sync()

        assertEquals(listOf("Buy tea"), server.todos.map { it.title })
        assertEquals(emptyList(), a.pendingTitles())
    }

    @Test
    fun `a10_the list and the marks are still there after the app is closed and opened`() = runTest {
        a.add("Sent")
        a.sync()
        a.clock.now = START.plusSeconds(1)
        a.add("Pending")
        a.close()

        Device("a", server).use { reopened ->
            assertEquals(listOf("Pending", "Sent"), reopened.titles())
            assertEquals(listOf("Pending"), reopened.pendingTitles())
        }
    }

    @Test
    fun `a11_more than 500 pending to-dos go in several pushes`() = runTest {
        for (number in 1..501) a.repository.save(testTodo(number))

        a.sync()

        assertEquals(listOf(500, 1), server.pushes.map { it.size })
        assertEquals((1..501).map(::testId).toSet(), server.todos.map { it.id }.toSet())
        assertEquals(emptyList(), a.local.pending())
    }

    @Test
    fun `a12_a to-do deleted on one device disappears from the other`() = runTest {
        a.add("Buy milk")
        a.sync()
        b.sync()
        assertEquals(listOf("Buy milk"), b.titles())

        a.delete(a.idOf("Buy milk"))
        a.sync()
        b.sync()

        assertEquals(emptyList(), b.list())
        assertEquals(listOf(true), server.todos.map { it.deleted })
    }

    @Test
    fun `a13_a due date that is set, changed and removed reaches the other device`() = runTest {
        a.add("Buy milk")
        val id = a.idOf("Buy milk")
        a.sync()

        for (dueDate in listOf(DAY, DAY.plusDays(1), null)) {
            a.setDueDate(id, dueDate)
            assertEquals(listOf(dueDate), a.list().map { it.dueDate })
            assertEquals(listOf("Buy milk"), a.pendingTitles())

            a.sync()
            b.sync()

            assertEquals(a.list(), b.list())
            assertEquals(listOf(dueDate), b.list().map { it.dueDate })
        }
    }

    @Test
    fun `a14_a to-do is overdue when its day has passed and it is not done`() = runTest {
        a.clock.now = Instant.parse("2026-12-31T23:59:59Z")
        for ((title, dueDate) in mapOf(
            "yesterday" to DAY.minusDays(1),
            "today" to DAY,
            "tomorrow" to DAY.plusDays(1),
            "done" to DAY.minusDays(1),
        )) {
            a.add(title)
            a.setDueDate(a.idOf(title), dueDate)
        }
        a.setDone(a.idOf("done"), true)
        val today = ObserveToday(a.clock, zone = { ZoneOffset.UTC })
        suspend fun overdue() = today().first().let { day -> a.list().filter { it.isOverdue(day) }.map { it.title } }

        assertEquals(listOf("yesterday"), overdue())

        a.clock.now = Instant.parse("2027-01-01T00:00:00Z")
        assertEquals(setOf("yesterday", "today"), overdue().toSet())
    }

    @Test
    fun `a15_an update from before due dates keeps everything and fetches the due dates`() = runTest {
        val milk = testTodo(1, "Milk")
        // Another device set this due date; the old app dropped it and moved its cursor past it.
        server.push(known(milk.copy(dueDate = DAY)))
        val mine = testTodo(2, "Mine")
        createVersion1("old", listOf(milk to false, mine to true), cursor = server.latestRevision)

        Device("old", server).use { updated ->
            assertEquals(listOf(mine, milk), updated.list())
            assertEquals(notKnown(mine), updated.local.pending())

            updated.sync()

            assertEquals(listOf(mine, milk.copy(dueDate = DAY)), updated.list())
            assertEquals(emptyList(), updated.local.pending())
            assertEquals(server.latestRevision, updated.local.cursor())
        }
    }

    @Test
    fun `a16_a rename before the first sync after the update keeps the due date on the server`() = runTest {
        val milk = testTodo(1, "Milk")
        server.push(known(milk.copy(dueDate = DAY)))
        createVersion1("old", listOf(milk to false), cursor = server.latestRevision)

        Device("old", server).use { updated ->
            updated.rename(milk.id, "Oat milk")
            updated.sync()

            assertEquals(listOf("Oat milk" to DAY), server.todos.map { it.title to it.dueDate })
            assertEquals(server.todos, updated.list())
        }
    }

    @Test
    fun `a17_with a server from before due dates a change with one holds up the sync`() = runTest {
        server.knowsDueDates = false
        a.add("Milk")
        a.sync()
        a.rename(a.idOf("Milk"), "Oat milk")
        a.sync()
        assertEquals(listOf("Oat milk"), server.todos.map { it.title })
        assertEquals(emptyList(), a.pendingTitles())

        a.setDueDate(a.idOf("Oat milk"), DAY)
        a.clock.now = START.plusSeconds(1)
        a.add("Tea")
        b.add("From B")
        b.sync()
        assertFailsWith<TodoError.SyncFailed> { a.sync() }
        assertEquals(mapOf("Oat milk" to DAY, "Tea" to null), a.list().associate { it.title to it.dueDate })
        assertEquals(listOf("Oat milk", "Tea"), a.pendingTitles())
        assertEquals(setOf("Oat milk", "From B"), server.todos.map { it.title }.toSet())

        server.knowsDueDates = true
        a.sync()
        val all = mapOf("Oat milk" to DAY, "Tea" to null, "From B" to null)
        assertEquals(all, server.todos.associate { it.title to it.dueDate })
        assertEquals(all, a.list().associate { it.title to it.dueDate })
        assertEquals(emptyList(), a.pendingTitles())
    }

    @Test
    fun `a18_deleting the done to-dos leaves the others and reaches the other device`() = runTest {
        for (title in listOf("Milk", "Tea", "Eggs")) a.add(title)
        a.setDone(a.idOf("Milk"), true)
        a.setDone(a.idOf("Tea"), true)
        a.sync()
        b.sync()
        assertEquals(setOf("Milk", "Tea", "Eggs"), b.titles().toSet())
        val eggs = a.list().single { it.title == "Eggs" }

        a.deleteDone()
        assertEquals(listOf(eggs), a.list())
        assertEquals(setOf("Milk", "Tea"), a.pendingTitles().toSet())

        a.sync()
        b.sync()
        assertEquals(emptyList(), a.pendingTitles())
        assertEquals(listOf(eggs), b.list())
        assertEquals(
            mapOf("Milk" to true, "Tea" to true, "Eggs" to false),
            server.todos.associate { it.title to it.deleted },
        )
    }

    @Test
    fun `a19_deleting the done to-dos when none is done changes nothing`() = runTest {
        a.add("Milk")
        a.sync()
        val before = a.list()

        a.deleteDone()

        assertEquals(before, a.list())
        assertEquals(emptyList(), a.local.pending())
    }

    @Test
    fun `a20_deleting the done to-dos before the first sync after the update keeps the due date on the server`() = runTest {
        val milk = testTodo(1, "Milk").copy(isDone = true)
        val tea = testTodo(2, "Tea").copy(isDone = true)
        server.push(known(milk.copy(dueDate = DAY), tea))
        createVersion1("old", listOf(milk to false, tea to false), cursor = server.latestRevision)

        Device("old", server).use { updated ->
            updated.deleteDone()
            assertEquals(listOf(false, false), updated.local.pending().map { it.dueDateKnown })
            updated.sync()

            assertEquals(emptyList(), updated.list())
            assertEquals(
                setOf(Triple("Milk", true, DAY), Triple("Tea", true, null)),
                server.todos.map { Triple(it.title, it.deleted, it.dueDate) }.toSet(),
            )
        }
    }

    private companion object {
        val DAY: LocalDate = LocalDate.parse("2026-12-31")
    }
}
