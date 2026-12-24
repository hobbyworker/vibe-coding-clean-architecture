package com.example.todo.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.example.todo.domain.Todo
import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Creates the database file of the device [name] as the app from before due dates left it, from the schema Room
 * exported then. [todos] are the to-dos and whether each is pending.
 */
fun createVersion1(name: String, todos: List<Pair<Todo, Boolean>>, cursor: Long) {
    val schema = Json.parseToJsonElement(File("schemas/com.example.todo.data.local.TodoDatabase/1.json").readText())
        .jsonObject.getValue("database").jsonObject
    val file = ApplicationProvider.getApplicationContext<Context>().getDatabasePath("$name.db")
    file.parentFile!!.mkdirs()
    SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
        for (entity in schema.getValue("entities").jsonArray.map { it.jsonObject }) {
            val table = entity.getValue("tableName").jsonPrimitive.content
            db.execSQL(entity.getValue("createSql").jsonPrimitive.content.replace("\${TABLE_NAME}", table))
        }
        for (query in schema.getValue("setupQueries").jsonArray) db.execSQL(query.jsonPrimitive.content)
        for ((todo, pending) in todos) {
            db.execSQL(
                "INSERT INTO todos (id, title, isDone, updatedAt, deleted, pending) VALUES (?, ?, ?, ?, ?, ?)",
                arrayOf<Any>(todo.id, todo.title, todo.isDone, todo.updatedAt.toEpochMilli(), todo.deleted, pending)
                    .map { if (it is Boolean) (if (it) 1 else 0) else it }.toTypedArray(),
            )
        }
        db.execSQL("INSERT INTO sync_cursor (id, revision) VALUES (0, ?)", arrayOf<Any>(cursor))
        db.version = 1
    }
}
