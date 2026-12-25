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
  /** Whole rupees this helper asks for. Null only on an offer made before prices were asked for. */
  val price: Int? = null,
)

/** What a price can be, in whole rupees. */
val PRICE_RANGE = 1..9_999_999

/** How many helpers want one task. */
data class OfferCount(val taskId: Int, val offers: Int)

/** Leaves out an offer between two people when either has blocked the other. */
private const val NOT_BLOCKED =
  "NOT EXISTS (SELECT 1 FROM blocks " +
    "WHERE (blocks.blockerId = tasks.ownerId AND blocks.blockedId = job_offers.helperId) " +
    "OR (blocks.blockerId = job_offers.helperId AND blocks.blockedId = tasks.ownerId))"

@Dao
interface JobOfferDao {

  /** Tapping twice is one offer, and it keeps its place in the queue. */
  @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insert(offer: JobOfferEntity)

  @Query("SELECT * FROM job_offers WHERE taskId = :taskId AND helperId = :helperId")
  suspend fun find(taskId: Int, helperId: String): JobOfferEntity?

  /**
   * First to offer, first in the list. Leaves out an offer on one's own task, which 1.0.55 allowed:
   * it can no longer be chosen, so showing it would be showing a button that does nothing.
   */
  @Query(
    "SELECT job_offers.* FROM job_offers INNER JOIN tasks ON tasks.id = job_offers.taskId " +
      "WHERE job_offers.taskId = :taskId AND job_offers.helperId != tasks.ownerId AND " + NOT_BLOCKED + " " +
      "ORDER BY job_offers.createdAt, job_offers.helperId"
  )
  fun observeForTask(taskId: Int): Flow<List<JobOfferEntity>>

  @Query("SELECT * FROM job_offers WHERE helperId = :helperId")
  fun observeBy(helperId: String): Flow<List<JobOfferEntity>>

  @Query("UPDATE job_offers SET price = :price WHERE taskId = :taskId AND helperId = :helperId")
  suspend fun updatePrice(taskId: Int, helperId: String, price: Int)

  /** Counts the same offers [observeForTask] lists. */
  @Query(
    "SELECT job_offers.taskId AS taskId, COUNT(*) AS offers " +
      "FROM job_offers INNER JOIN tasks ON tasks.id = job_offers.taskId " +
      "WHERE job_offers.helperId != tasks.ownerId AND " + NOT_BLOCKED + " GROUP BY job_offers.taskId"
  )
  fun observeCounts(): Flow<List<OfferCount>>

  @Query("DELETE FROM job_offers WHERE taskId = :taskId AND helperId = :helperId")
  suspend fun delete(taskId: Int, helperId: String)

  @Query("DELETE FROM job_offers WHERE taskId = :taskId") suspend fun deleteForTask(taskId: Int)

  @Query("DELETE FROM job_offers WHERE helperId = :helperId") suspend fun deleteByHelper(helperId: String)
}
