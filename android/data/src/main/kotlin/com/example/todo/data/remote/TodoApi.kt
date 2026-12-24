package com.example.todo.data.remote

import kotlinx.serialization.Serializable
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Query

/** The part of spec/openapi.yaml the app calls. */
internal interface TodoApi {
    @POST("todos/changes")
    suspend fun pushChanges(@Body push: PushJson): Response<ChangesJson>

    @GET("todos/changes")
    suspend fun getChanges(@Query("since") since: Long): Response<ChangesJson>
}

/** A to-do as the app sends it. */
@Serializable
internal data class TodoChangeJson(
    val id: String,
    val title: String,
    val isDone: Boolean,
    val updatedAt: String,
    val dueDate: DueDateJson = DueDateJson.NotKnown,
    val deleted: Boolean,
)

/** A to-do as the server returns it. */
@Serializable
internal data class TodoJson(
    val id: String,
    val title: String,
    val isDone: Boolean,
    val updatedAt: String,
    val dueDate: DueDateJson = DueDateJson.NotKnown,
    val deleted: Boolean,
    val revision: Long,
)

@Serializable
internal data class PushJson(val changes: List<TodoChangeJson>)

@Serializable
internal data class ChangesJson(val changes: List<TodoJson>, val latestRevision: Long)
