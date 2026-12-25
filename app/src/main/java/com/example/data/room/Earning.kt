package com.example.data.room

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/**
 * Money a helper says they were paid for a job. The app moves no money, so this is their own note.
 *
 * Kept apart from the task because the task is the customer's to delete, and that must not take the
 * helper's total down with it. It names neither the customer nor the work.
 */
@Entity(tableName = "earnings", primaryKeys = ["taskId", "helperId"], indices = [Index(value = ["helperId"])])
data class EarningEntity(
  val taskId: Int,
  val helperId: String,
  /** Whole rupees. */
  val amount: Int,
  val paidAt: Long = System.currentTimeMillis(),
)

@Dao
interface EarningDao {

  /** Tapping twice is one payment. */
  @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insert(earning: EarningEntity)

  @Query("SELECT * FROM earnings WHERE taskId = :taskId AND helperId = :helperId")
  suspend fun find(taskId: Int, helperId: String): EarningEntity?

  @Query("SELECT * FROM earnings WHERE helperId = :helperId")
  fun observeFor(helperId: String): Flow<List<EarningEntity>>

  @Query("DELETE FROM earnings WHERE taskId = :taskId AND helperId = :helperId")
  suspend fun delete(taskId: Int, helperId: String)

  @Query("DELETE FROM earnings WHERE helperId = :helperId") suspend fun deleteByHelper(helperId: String)
}
