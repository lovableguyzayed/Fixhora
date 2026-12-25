package com.example.data.room

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface TaskDao {
    @Query("SELECT * FROM tasks WHERE status != 'draft' ORDER BY id DESC")
    fun getAllTasks(): Flow<List<TaskEntity>>

    @Query("SELECT * FROM tasks WHERE status = :status ORDER BY id DESC")
    fun getTasksByStatus(status: String): Flow<List<TaskEntity>>

    @Query("SELECT * FROM tasks WHERE status = 'draft' LIMIT 1")
    suspend fun getDraftTask(): TaskEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTask(task: TaskEntity): Long

    @Update
    suspend fun updateTask(task: TaskEntity)

    @Query("DELETE FROM tasks WHERE id = :id")
    suspend fun deleteTaskById(id: Int)

    /** Saves the task and removes the draft together, so neither can be lost or doubled. */
    @Transaction
    suspend fun submitTask(task: TaskEntity) {
        insertTask(task)
        getDraftTask()?.let { deleteTaskById(it.id) }
    }

    /** The latest task with contact details, used to fill in the name and number next time. */
    @Query("SELECT * FROM tasks WHERE status != 'draft' AND customerPhone != '' ORDER BY id DESC LIMIT 1")
    suspend fun getLastTaskWithContact(): TaskEntity?

    // Matches only the exact text older builds generated for sample tasks.
    @Query(
        "DELETE FROM tasks WHERE status != 'draft' AND photoUris = '' " +
            "AND descriptionTitle = 'Urgent ' || categoryId || ' needed' " +
            "AND descriptionDetails LIKE 'This is a detailed description for test task %. " +
            "I need some help with ' || categoryId || ' right away.'"
    )
    suspend fun deleteSampleTasks()
}
