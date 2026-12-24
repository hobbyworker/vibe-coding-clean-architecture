package com.example.todo.presentation

import java.time.LocalDate

/** Everything the screen draws. */
data class TodoListState(
    /** In the order they are shown, or null until the list is read for the first time. */
    val items: List<TodoItem>? = null,
    /** What is typed in the field above the list. */
    val newTitle: String = "",
    /** What is wrong with [newTitle], shown at the field. */
    val newTitleProblem: Problem? = null,
    /** The open rename dialog, or null. */
    val rename: RenameDialog? = null,
    /** The open date picker, or null. */
    val dueDatePicker: DueDatePicker? = null,
    /** The open question whether to delete the done to-dos, or null. */
    val deleteDone: DeleteDoneDialog? = null,
    /** Set from a failed sync until one succeeds. */
    val syncProblem: Problem? = null,
) {
    /** How many to-dos in the list are done. */
    val doneCount: Int get() = items.orEmpty().count { it.isDone }
}

data class TodoItem(
    val id: String,
    val title: String,
    val isDone: Boolean,
    val dueDate: LocalDate? = null,
    val isOverdue: Boolean = false,
)

/** [dueDate] is the one the to-do had when the picker was opened. */
data class DueDatePicker(val id: String, val dueDate: LocalDate?)

/** [count] is how many to-dos are done now, never 0. */
data class DeleteDoneDialog(val count: Int)

data class RenameDialog(
    val id: String,
    /** What is typed in the dialog. */
    val title: String,
    /** What is wrong with [title], shown in the dialog. */
    val problem: Problem? = null,
)

/** What the screen tells the user went wrong. The words are in the app. */
enum class Problem { InvalidTitle, SyncFailed }
