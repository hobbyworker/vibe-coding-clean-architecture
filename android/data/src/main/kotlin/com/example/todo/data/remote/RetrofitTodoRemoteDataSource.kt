package com.example.todo.data.remote

import com.example.todo.data.TodoChange
import com.example.todo.data.TodoMapper
import com.example.todo.domain.TodoError
import java.io.IOException
import java.time.Duration
import java.time.format.DateTimeParseException
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

/** The server at [serverUrl], for example `http://10.0.2.2:8000`. [timeout] is for connecting and for each silence. */
class RetrofitTodoRemoteDataSource(
    serverUrl: String,
    timeout: Duration = Duration.ofSeconds(10),
) : TodoRemoteDataSource {
    /** A field the server added later must not stop the apps already installed. */
    private val json = Json { ignoreUnknownKeys = true }

    private val api = Retrofit.Builder()
        .baseUrl(serverUrl)
        .client(
            OkHttpClient.Builder().connectTimeout(timeout).readTimeout(timeout).writeTimeout(timeout).build(),
        )
        .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
        .build()
        .create(TodoApi::class.java)

    override suspend fun push(changes: List<TodoChange>) {
        // The answer is read, though not used: one the app cannot read does not count as accepted.
        call({ api.pushChanges(PushJson(changes.map(TodoMapper::toJson))) }) {}
    }

    override suspend fun pull(since: Long): PulledChanges = call({ api.getChanges(since) }) { answer ->
        PulledChanges(answer.changes.map(TodoMapper::toChange), answer.latestRevision)
    }

    /** Turns every way a request can fail into [TodoError.SyncFailed]. Cancellation passes. */
    private suspend fun <T> call(request: suspend () -> Response<ChangesJson>, read: (ChangesJson) -> T): T = try {
        val response = request()
        // An answer such as 204 is a success without a body.
        val answer = response.body() ?: throw IOException("The server answered ${response.code()} without changes.")
        read(answer)
    } catch (error: IOException) {
        throw TodoError.SyncFailed(error)
    } catch (error: SerializationException) {
        throw TodoError.SyncFailed(error)
    } catch (error: DateTimeParseException) {
        throw TodoError.SyncFailed(error)
    }
}
