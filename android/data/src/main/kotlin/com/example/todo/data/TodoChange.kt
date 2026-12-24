package com.example.todo.data

import com.example.todo.domain.Todo

/**
 * A to-do as the app sends it to the server or receives it. When the due date is not known, the sender said nothing
 * about it: `todo.dueDate` is null, and the server keeps the one it has.
 */
data class TodoChange(val todo: Todo, val dueDateKnown: Boolean)
