package com.example.todo.data

import com.example.todo.data.local.TodoEntity
import com.example.todo.data.remote.DueDateJson
import com.example.todo.data.remote.TodoChangeJson
import com.example.todo.data.remote.TodoJson
import com.example.todo.domain.Todo
import java.time.Instant
import java.time.LocalDate

/** Database model ↔ [Todo] ↔ API model. */
internal object TodoMapper {
    fun toTodo(entity: TodoEntity) = Todo(
        id = entity.id,
        title = entity.title,
        isDone = entity.isDone,
        updatedAt = Instant.ofEpochMilli(entity.updatedAt),
        dueDate = entity.dueDate?.let(LocalDate::parse),
        deleted = entity.deleted,
    )

    fun toChange(entity: TodoEntity) = TodoChange(toTodo(entity), entity.dueDateKnown)

    fun toEntity(change: TodoChange, pending: Boolean) = TodoEntity(
        id = change.todo.id,
        title = change.todo.title,
        isDone = change.todo.isDone,
        updatedAt = change.todo.updatedAt.toEpochMilli(),
        dueDate = change.todo.dueDate?.toString(),
        dueDateKnown = change.dueDateKnown,
        deleted = change.todo.deleted,
        pending = pending,
    )

    /** Throws [java.time.format.DateTimeParseException] when `updatedAt` is not a time or `dueDate` not a date. */
    fun toChange(json: TodoJson) = TodoChange(
        Todo(
            id = json.id,
            title = json.title,
            isDone = json.isDone,
            updatedAt = Instant.parse(json.updatedAt),
            dueDate = json.dueDate.date?.let(LocalDate::parse),
            deleted = json.deleted,
        ),
        dueDateKnown = json.dueDate != DueDateJson.NotKnown,
    )

    fun toJson(change: TodoChange) = TodoChangeJson(
        id = change.todo.id,
        title = change.todo.title,
        isDone = change.todo.isDone,
        updatedAt = change.todo.updatedAt.toString(),
        dueDate = if (change.dueDateKnown) DueDateJson.Known(change.todo.dueDate?.toString()) else DueDateJson.NotKnown,
        deleted = change.todo.deleted,
    )
}
