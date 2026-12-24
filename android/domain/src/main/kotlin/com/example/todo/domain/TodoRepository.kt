package com.example.todo.domain

import kotlinx.coroutines.flow.Flow

/** What the use cases need from storage. */
interface TodoRepository {
    /**
     * The to-dos that are not deleted, newest `updatedAt` first and equal times by `id`: now, and again whenever
     * they change.
     */
    fun observe(): Flow<List<Todo>>

    /** The to-do with this id, also when it is deleted, or null. */
    suspend fun get(id: String): Todo?

    /** Saves a change the user made, as a whole to-do, and marks it pending. */
    suspend fun save(todo: Todo)

    /** Like [save] for several to-dos: all of them are saved, or none. */
    suspend fun saveAll(todos: List<Todo>)

    /**
     * Runs [block], which reads to-dos and saves what the user changed in them. Nothing a sync brings in is stored
     * meanwhile, so what [block] saves is made from what is stored. Do not call [change] or [sync] in [block].
     */
    suspend fun change(block: suspend () -> Unit)

    /**
     * Sends the pending changes, then fetches the changes other devices made. Joins a sync that is already running.
     * Throws [TodoError.SyncFailed].
     */
    suspend fun sync()
}

/** The to-do the user wants to change. Throws [TodoError.NotFound] when it does not exist or is deleted. */
internal suspend fun TodoRepository.getExisting(id: String): Todo =
    get(id)?.takeUnless { it.deleted } ?: throw TodoError.NotFound()
