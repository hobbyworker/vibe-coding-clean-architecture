package com.example.todo.data.local

import androidx.room3.Dao
import androidx.room3.Database
import androidx.room3.Entity
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.RoomDatabase
import androidx.room3.Transaction
import androidx.room3.Upsert
import kotlinx.coroutines.flow.Flow

/** A row of the list: a to-do and whether the server still has to get it. */
@Entity(tableName = "todos")
internal data class TodoEntity(
    @PrimaryKey val id: String,
    val title: String,
    val isDone: Boolean,
    /** Milliseconds since 1970 in UTC. */
    val updatedAt: Long,
    val deleted: Boolean,
    val pending: Boolean,
)

/** The latest revision a pull brought in. The table has one row, or none before the first pull. */
@Entity(tableName = "sync_cursor")
internal data class SyncCursorEntity(@PrimaryKey val id: Int = 0, val revision: Long)

@Database(entities = [TodoEntity::class, SyncCursorEntity::class], version = 1)
internal abstract class TodoDatabase : RoomDatabase() {
    abstract fun todoDao(): TodoDao
}

@Dao
internal interface TodoDao {
    @Query("SELECT * FROM todos WHERE deleted = 0 ORDER BY updatedAt DESC, id ASC")
    fun observe(): Flow<List<TodoEntity>>

    @Query("SELECT * FROM todos WHERE id = :id")
    suspend fun get(id: String): TodoEntity?

    @Query("SELECT * FROM todos WHERE pending = 1 ORDER BY updatedAt, id")
    suspend fun pending(): List<TodoEntity>

    @Query("SELECT id FROM todos WHERE pending = 1")
    suspend fun pendingIds(): List<String>

    @Query("SELECT revision FROM sync_cursor")
    suspend fun cursor(): Long?

    @Upsert
    suspend fun save(todo: TodoEntity)

    @Upsert
    suspend fun saveAll(todos: List<TodoEntity>)

    @Upsert
    suspend fun saveCursor(cursor: SyncCursorEntity)

    @Query("UPDATE todos SET pending = 0 WHERE id = :id AND updatedAt = :updatedAt")
    suspend fun clearPending(id: String, updatedAt: Long)

    @Transaction
    suspend fun clearPending(sent: List<TodoEntity>) {
        for (todo in sent) clearPending(todo.id, todo.updatedAt)
    }

    @Transaction
    suspend fun applyPull(todos: List<TodoEntity>, cursor: SyncCursorEntity) {
        val pending = pendingIds().toSet()
        saveAll(todos.filterNot { it.id in pending })
        saveCursor(cursor)
    }
}
