package com.example.data.room

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ChatDao {
    @Query("SELECT * FROM chat_messages WHERE taskId = :taskId ORDER BY timestamp DESC")
    fun getMessagesForTask(taskId: Int): Flow<List<ChatMessageEntity>>

    /** The end of the thread as it is right now, newest first. */
    @Query("SELECT * FROM chat_messages WHERE taskId = :taskId ORDER BY timestamp DESC, id DESC LIMIT :limit")
    suspend fun latestMessages(taskId: Int, limit: Int): List<ChatMessageEntity>

    @Query("DELETE FROM chat_messages WHERE taskId = :taskId")
    suspend fun deleteMessagesForTask(taskId: Int)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessage(message: ChatMessageEntity)

    /** Tasks with at least one message, so a question asked before acceptance has a thread. */
    @Query("SELECT DISTINCT taskId FROM chat_messages")
    fun taskIdsWithMessages(): Flow<List<Int>>
}
