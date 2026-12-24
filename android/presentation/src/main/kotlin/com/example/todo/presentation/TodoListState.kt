package com.example.todo.presentation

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
    /** Set from a failed sync until one succeeds. */
    val syncProblem: Problem? = null,
)

data class TodoItem(val id: String, val title: String, val isDone: Boolean)

data class RenameDialog(
    val id: String,
    /** What is typed in the dialog. */
    val title: String,
    /** What is wrong with [title], shown in the dialog. */
    val problem: Problem? = null,
)

/** What the screen tells the user went wrong. The words are in the app. */
enum class Problem { InvalidTitle, SyncFailed }
