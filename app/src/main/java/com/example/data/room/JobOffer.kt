package com.example.data.room

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/**
 * "I can do it": one helper who wants one job.
 *
 * A helper used to take a job outright, and with it the customer's address and phone number, without
 * the customer being asked. Now they say they want it, and the customer picks. The row stays after
 * somebody else is picked, so if that helper drops out the others are still there to choose from.
 */
@Entity(tableName = "job_offers", primaryKeys = ["taskId", "helperId"], indices = [Index(value = ["helperId"])])
data class JobOfferEntity(
  val taskId: Int,
  val helperId: String,
  val createdAt: Long = System.currentTimeMillis(),
)

/** How many helpers want one task. */
data class OfferCount(val taskId: Int, val offers: Int)

@Dao
interface JobOfferDao {

  /** Tapping twice is one offer, and it keeps its place in the queue. */
  @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insert(offer: JobOfferEntity)

  @Query("SELECT * FROM job_offers WHERE taskId = :taskId AND helperId = :helperId")
  suspend fun find(taskId: Int, helperId: String): JobOfferEntity?

  /** First to offer, first in the list. */
  @Query("SELECT * FROM job_offers WHERE taskId = :taskId ORDER BY createdAt, helperId")
  fun observeForTask(taskId: Int): Flow<List<JobOfferEntity>>

  @Query("SELECT taskId FROM job_offers WHERE helperId = :helperId")
  fun observeTaskIdsFor(helperId: String): Flow<List<Int>>

  @Query("SELECT taskId, COUNT(*) AS offers FROM job_offers GROUP BY taskId")
  fun observeCounts(): Flow<List<OfferCount>>

  @Query("DELETE FROM job_offers WHERE taskId = :taskId AND helperId = :helperId")
  suspend fun delete(taskId: Int, helperId: String)

  @Query("DELETE FROM job_offers WHERE taskId = :taskId") suspend fun deleteForTask(taskId: Int)

  @Query("DELETE FROM job_offers WHERE helperId = :helperId") suspend fun deleteByHelper(helperId: String)
}
