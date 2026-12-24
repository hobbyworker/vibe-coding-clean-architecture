package com.example.todo.domain

/** What can go wrong for the user. Anything else that is thrown is a bug or a broken device. */
sealed class TodoError(message: String, cause: Throwable? = null) : Exception(message, cause) {
    /** The title breaks the title rule. Nothing is saved. */
    class InvalidTitle : TodoError("A title must have 1 to $MAX_TITLE_LENGTH characters.")

    /** There is no to-do with that id, or it is deleted. */
    class NotFound : TodoError("There is no such to-do.")

    /** The server could not be reached, refused the request, or gave an answer the app cannot read. */
    class SyncFailed(cause: Throwable? = null) : TodoError("The sync failed.", cause)
}
