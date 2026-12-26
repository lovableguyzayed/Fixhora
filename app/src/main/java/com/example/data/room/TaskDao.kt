package com.example.data.room

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/** A review as stored, with the full name of its author; null for a guest. */
data class ReviewRow(
  val taskId: Int,
  val rating: Int,
  val review: String,
  val confirmedAt: Long?,
  val authorName: String?,
)

@Dao
interface TaskDao {

  /** Every task that has actually been posted. Drafts are private to their author. */
  @Query("SELECT * FROM tasks WHERE status != 'draft' ORDER BY createdAt DESC, id DESC")
  fun getAllPostedTasks(): Flow<List<TaskEntity>>

  @Query("SELECT * FROM tasks WHERE status = :status ORDER BY createdAt DESC, id DESC")
  fun getTasksByStatus(status: TaskStatus): Flow<List<TaskEntity>>

  /** Number of posted tasks; used to decide whether demo data still needs seeding. */
  @Query("SELECT COUNT(*) FROM tasks WHERE status != 'draft'") suspend fun countPostedTasks(): Int

  /**
   * What one customer has posted, newest first.
   *
   * Drafts are excluded: an unfinished draft belongs to the post wizard, not to a list of things
   * the customer has actually asked for.
   */
  @Query("SELECT * FROM tasks WHERE ownerId = :ownerId AND status != 'draft' ORDER BY createdAt DESC, id DESC")
  fun getTasksForOwner(ownerId: String): Flow<List<TaskEntity>>

  /** Every row one user owns, drafts included: what deleting their account has to remove. */
  @Query("SELECT * FROM tasks WHERE ownerId = :ownerId")
  suspend fun allTasksOwnedBy(ownerId: String): List<TaskEntity>

  /**
   * Hands tasks over from one owner to another, and changes nothing else about them. A task among
   * [ids] that [from] does not own is left alone.
   */
  @Query("UPDATE tasks SET ownerId = :to WHERE id IN (:ids) AND ownerId = :from")
  suspend fun changeOwner(ids: List<Int>, from: String, to: String)

  /** Every job one helper has taken, in any state. */
  @Query("SELECT * FROM tasks WHERE acceptedByHelperId = :helperId")
  suspend fun tasksAcceptedBy(helperId: String): List<TaskEntity>

  /**
   * Every star rating customers have given this helper, for the average shown on their card. Stars
   * they gave themselves, which older builds allowed, are left out.
   */
  @Query("SELECT rating FROM tasks WHERE acceptedByHelperId = :helperId AND ownerId != :helperId AND rating IS NOT NULL")
  fun observeRatingsFor(helperId: String): Flow<List<Int?>>

  /**
   * What customers wrote about this helper for others to read, latest first. Leaves out the same rows
   * as [observeRatingsFor], and reviews whose author was not told that they would be shown.
   */
  @Query(
    "SELECT tasks.id AS taskId, tasks.rating AS rating, tasks.review AS review, " +
      "tasks.confirmedAt AS confirmedAt, users.fullName AS authorName " +
      "FROM tasks LEFT JOIN users ON users.id = tasks.ownerId " +
      "WHERE tasks.acceptedByHelperId = :helperId AND tasks.ownerId != :helperId AND tasks.reviewShared = 1 " +
      "AND tasks.rating BETWEEN 1 AND 5 AND TRIM(tasks.review) != '' " +
      "ORDER BY tasks.confirmedAt DESC, tasks.id DESC"
  )
  fun observeReviewsFor(helperId: String): Flow<List<ReviewRow>>

  /** One task as it is right now, for changes that must not act on a stale copy. */
  @Query("SELECT * FROM tasks WHERE id = :id") suspend fun findById(id: Int): TaskEntity?

  @Query("SELECT * FROM tasks WHERE id = :id") fun observeTask(id: Int): Flow<TaskEntity?>

  /** A customer has at most one draft in flight at a time. */
  @Query("SELECT * FROM tasks WHERE status = 'draft' AND ownerId = :ownerId LIMIT 1")
  suspend fun getDraftTask(ownerId: String): TaskEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertTask(task: TaskEntity): Long

  @Update suspend fun updateTask(task: TaskEntity)

  @Query("DELETE FROM tasks WHERE id = :id") suspend fun deleteTaskById(id: Int)
}
