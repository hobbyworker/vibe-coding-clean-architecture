package com.example.todo.domain

import java.time.Clock
import kotlinx.coroutines.flow.first

/** Marks every to-do that is done at this moment deleted, all of them or none. */
class DeleteDoneTodos(private val repository: TodoRepository, private val clock: Clock) {
    suspend operator fun invoke() {
        repository.change {
            val done = repository.observe().first().filter { it.isDone }
            if (done.isEmpty()) return@change
            val now = clock.instant()
            repository.saveAll(done.map { it.copy(deleted = true, updatedAt = it.nextUpdatedAt(now)) })
        }
    }
}
