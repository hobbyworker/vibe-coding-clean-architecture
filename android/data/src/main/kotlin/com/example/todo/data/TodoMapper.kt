package com.example.todo.data

import com.example.todo.data.local.TodoEntity
import com.example.todo.data.remote.TodoChangeJson
import com.example.todo.data.remote.TodoJson
import com.example.todo.domain.Todo
import java.time.Instant

/** Database model ↔ [Todo] ↔ API model. */
internal object TodoMapper {
    fun toTodo(entity: TodoEntity) = Todo(
        id = entity.id,
        title = entity.title,
        isDone = entity.isDone,
        updatedAt = Instant.ofEpochMilli(entity.updatedAt),
        deleted = entity.deleted,
    )

    fun toEntity(todo: Todo, pending: Boolean) = TodoEntity(
        id = todo.id,
        title = todo.title,
        isDone = todo.isDone,
        updatedAt = todo.updatedAt.toEpochMilli(),
        deleted = todo.deleted,
        pending = pending,
    )

    /** Throws [java.time.format.DateTimeParseException] when `updatedAt` is not a time. */
    fun toTodo(json: TodoJson) = Todo(
        id = json.id,
        title = json.title,
        isDone = json.isDone,
        updatedAt = Instant.parse(json.updatedAt),
        deleted = json.deleted,
    )

    fun toChangeJson(todo: Todo) = TodoChangeJson(
        id = todo.id,
        title = todo.title,
        isDone = todo.isDone,
        updatedAt = todo.updatedAt.toString(),
        deleted = todo.deleted,
    )
}
