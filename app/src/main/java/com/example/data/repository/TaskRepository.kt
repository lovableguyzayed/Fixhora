package com.example.data.repository

import androidx.room.withTransaction
import com.example.data.room.AppDatabase
import com.example.data.room.JobOfferEntity
import com.example.data.room.TaskEntity
import com.example.data.room.TaskStatus
import com.example.data.room.changesTheJob
import com.example.data.room.declinedByHelper
import com.example.data.room.declinedHelperIds
import com.example.data.room.isOpenToHelpers
import com.example.data.room.isOwnedBy
import com.example.data.room.replacingHelper
import com.example.data.room.wasReplaced
import com.example.data.room.withFormOf
import com.example.data.room.withoutDeclineBy
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map

class TaskRepository(private val database: AppDatabase) {

  private val taskDao = database.taskDao()

  private val offerDao = database.jobOfferDao()

  private val safetyDao = database.safetyDao()

  /** Tasks a helper can still pick up. */
  val openTasks: Flow<List<TaskEntity>> = taskDao.getTasksByStatus(TaskStatus.SUBMITTED)

  /** Every posted task, in any state. Drafts stay private to their author. */
  val allPostedTasks: Flow<List<TaskEntity>> = taskDao.getAllPostedTasks()

  /** What one customer has posted, newest first. Their own drafts are not included. */
  fun tasksForOwner(ownerId: String): Flow<List<TaskEntity>> = taskDao.getTasksForOwner(ownerId)

  /** The ratings customers have given [helperId], watched. */
  fun ratingsFor(helperId: String): Flow<List<Int>> =
    taskDao.observeRatingsFor(helperId).map { it.filterNotNull() }

  /** One task, watched. Emits null once the row is gone, so a detail screen can close itself. */
  fun observeTask(id: Int): Flow<TaskEntity?> = taskDao.observeTask(id)

  suspend fun getDraftTask(ownerId: String): TaskEntity? = taskDao.getDraftTask(ownerId)

  /**
   * Writes the in-progress draft, replacing the owner's previous one.
   *
   * Read-then-write runs inside a transaction so that two rapid autosaves cannot both miss the
   * existing draft and leave two rows behind.
   */
  suspend fun saveDraft(task: TaskEntity) {
    database.withTransaction {
      val existing = taskDao.getDraftTask(task.ownerId)
      val draft = task.copy(status = TaskStatus.DRAFT)
      if (existing == null) {
        taskDao.insertTask(draft)
      } else {
        taskDao.updateTask(draft.copy(id = existing.id, createdAt = existing.createdAt))
      }
    }
  }

  /**
   * Posts the task.
   *
   * The draft row is promoted in place rather than copied to a new row and deleted, so there is no
   * window in which the task exists twice, and no way for a failure between the two writes to
   * leave an orphaned draft behind.
   */
  suspend fun submitTask(task: TaskEntity) {
    database.withTransaction {
      val existing = taskDao.getDraftTask(task.ownerId)
      val posted = task.copy(status = TaskStatus.SUBMITTED)
      if (existing == null) {
        taskDao.insertTask(posted.copy(createdAt = System.currentTimeMillis()))
      } else {
        taskDao.updateTask(posted.copy(id = existing.id, createdAt = System.currentTimeMillis()))
      }
    }
  }

  /**
   * Changes what a posted task says. Returns false, changing nothing, once somebody has been chosen
   * for it, or if it is not [ownerId]'s.
   *
   * Helpers who offered said yes to the job as it was. If it is now a different one, see
   * [changesTheJob], their offers go and they can offer again.
   */
  suspend fun editTask(taskId: Int, ownerId: String, form: TaskEntity): Boolean =
    database.withTransaction {
      val task = taskDao.findById(taskId)
      if (task == null || !task.isOpenToHelpers() || !task.isOwnedBy(ownerId)) {
        false
      } else {
        if (task.changesTheJob(form)) offerDao.deleteForTask(taskId)
        taskDao.updateTask(task.withFormOf(form))
        true
      }
    }

  /**
   * Posts [task] as a new one. Unlike [submitTask] it leaves the owner's unfinished form alone, since
   * this did not come from it.
   */
  suspend fun postAgain(task: TaskEntity) {
    taskDao.insertTask(task.copy(id = 0, status = TaskStatus.SUBMITTED, createdAt = System.currentTimeMillis()))
  }

  suspend fun discardDraft(ownerId: String) {
    database.withTransaction { taskDao.getDraftTask(ownerId)?.let { taskDao.deleteTaskById(it.id) } }
  }

  /**
   * Removes a task and its conversation in one step.
   *
   * Messages reference the task only by id, with no foreign key to cascade, so deleting the row
   * alone would leave a thread behind that a later task reusing the id could inherit.
   */
  suspend fun deleteTask(taskId: Int) {
    database.withTransaction {
      database.chatDao().deleteMessagesForTask(taskId)
      offerDao.deleteForTask(taskId)
      taskDao.deleteTaskById(taskId)
    }
  }

  // ------------------------------------------------------------------ tasks posted as a guest

  /**
   * What was posted on this phone without an account and could be [userId]'s, newest first.
   *
   * A job this account took as a helper is left out: somebody else posted it, and moving it here
   * would make it a job they are doing for themselves. So is one the customer took them off, and
   * everything once either has blocked the other: saying "mine" opens the address, and that must not
   * be a way around being kept from it.
   */
  fun guestTasksFor(userId: String): Flow<List<TaskEntity>> =
    combine(taskDao.getTasksForOwner(TaskEntity.GUEST_OWNER_ID), safetyDao.observeApartFrom(userId)) { tasks, apart ->
      if (TaskEntity.GUEST_OWNER_ID in apart) emptyList() else tasks.filter { it.couldBePostedBy(userId) }
    }

  private fun TaskEntity.couldBePostedBy(userId: String) = acceptedByHelperId != userId && !wasReplaced(userId)

  /** The unfinished guest form, if it can come along: [userId]'s own unfinished form is never replaced. */
  suspend fun guestDraftFor(userId: String): Int? =
    if (taskDao.getDraftTask(userId) != null) null else taskDao.getDraftTask(TaskEntity.GUEST_OWNER_ID)?.id

  /**
   * Makes the guest tasks among [ids] [userId]'s. Only the owner changes: the threads, the offers and
   * the helper already chosen belong to the task and stay with it. [returnToGuest] undoes it.
   *
   * Whoever they blocked as a guest comes along, or that person would see the same tasks again.
   */
  suspend fun claimGuestTasks(ids: Collection<Int>, userId: String) =
    database.withTransaction {
      if (safetyDao.countBlocksBetween(TaskEntity.GUEST_OWNER_ID, userId) > 0) return@withTransaction
      changeOwner(ids, from = TaskEntity.GUEST_OWNER_ID, to = userId) { it.couldBePostedBy(userId) }
      safetyDao.copyBlocks(from = TaskEntity.GUEST_OWNER_ID, to = userId)
    }

  /** Takes [claimGuestTasks] back for the same [ids]. */
  suspend fun returnToGuest(ids: Collection<Int>, userId: String) =
    database.withTransaction {
      changeOwner(ids, from = userId, to = TaskEntity.GUEST_OWNER_ID)
      safetyDao.removeCopiedBlocks(from = TaskEntity.GUEST_OWNER_ID, to = userId)
    }

  private suspend fun changeOwner(
    ids: Collection<Int>,
    from: String,
    to: String,
    mayMove: (TaskEntity) -> Boolean = { true },
  ) {
    database.withTransaction {
      // One unfinished form each: a second would be hidden behind the first.
      val receiverHasDraft = taskDao.getDraftTask(to) != null
      val moving =
        ids
          .mapNotNull { taskDao.findById(it) }
          .filterNot { it.status == TaskStatus.DRAFT && receiverHasDraft }
          .filter(mayMove)
          .map { it.id }
      if (moving.isNotEmpty()) taskDao.changeOwner(moving, from, to)
    }
  }

  // ------------------------------------------------------------------ offers

  /** Everyone who wants [taskId], first to ask first. */
  fun offersFor(taskId: Int): Flow<List<JobOfferEntity>> = offerDao.observeForTask(taskId)

  /** The tasks [helperId] has offered to do. */
  fun offeredTaskIds(helperId: String): Flow<List<Int>> = offerDao.observeTaskIdsFor(helperId)

  /** How many helpers want each task; tasks nobody wants yet are absent. */
  val offerCounts: Flow<Map<Int, Int>> =
    offerDao.observeCounts().map { counts -> counts.associate { it.taskId to it.offers } }

  /**
   * [helperId] says they can do the job. Nothing about the customer is revealed by it. Does nothing
   * on a job that is no longer open, for a helper the customer has already replaced on it, for the
   * customer themselves, or when either of the two has blocked the other.
   */
  suspend fun offerToHelp(taskId: Int, helperId: String) {
    database.withTransaction {
      val task = taskDao.findById(taskId) ?: return@withTransaction
      if (!task.isOpenToHelpers() || task.isOwnedBy(helperId) || task.wasReplaced(helperId)) {
        return@withTransaction
      }
      if (safetyDao.countBlocksBetween(task.ownerId, helperId) > 0) return@withTransaction
      // Offering after an earlier "not for me" takes that back.
      if (helperId in task.declinedHelperIds()) taskDao.updateTask(task.withoutDeclineBy(helperId))
      offerDao.insert(JobOfferEntity(taskId, helperId))
    }
  }

  suspend fun withdrawOffer(taskId: Int, helperId: String) = offerDao.delete(taskId, helperId)

  /** "Not for me": out of this helper's feed, together with any offer they had made. */
  suspend fun declineJob(taskId: Int, helperId: String) {
    database.withTransaction {
      offerDao.delete(taskId, helperId)
      taskDao.findById(taskId)?.let { taskDao.updateTask(it.declinedByHelper(helperId)) }
    }
  }

  /**
   * The customer picks [helperId], which is what gives them the job, the address and the number.
   *
   * Returns false, changing nothing, if that helper has taken the offer back or the job is no longer
   * open, if they would be choosing themselves, or if either has blocked the other. The other offers
   * are kept, in case this helper drops out.
   */
  suspend fun chooseHelper(taskId: Int, helperId: String): Boolean =
    database.withTransaction {
      val task = taskDao.findById(taskId)
      if (
        task == null ||
          !task.isOpenToHelpers() ||
          task.isOwnedBy(helperId) ||
          offerDao.find(taskId, helperId) == null ||
          safetyDao.countBlocksBetween(task.ownerId, helperId) > 0
      ) {
        false
      } else {
        taskDao.updateTask(
          task.copy(status = TaskStatus.ACCEPTED, acceptedByHelperId = helperId, cancelReason = null)
        )
        true
      }
    }

  // ------------------------------------------------------------------ leaving a job

  /**
   * The helper gives up a job they had taken: it opens to everyone else again, and the customer is
   * told why it went back to waiting. Does nothing if [helperId] no longer holds it.
   */
  suspend fun releaseByHelper(taskId: Int, helperId: String) {
    reopen(taskId) { task ->
      if (task.acceptedByHelperId != null && task.acceptedByHelperId != helperId) null
      else task.declinedByHelper(helperId).copy(cancelReason = TaskEntity.HELPER_LEFT)
    }
  }

  /**
   * The customer looks for someone else, because the helper who took the job did not come or could
   * not do it. That helper cannot take it a second time.
   */
  suspend fun replaceHelper(taskId: Int) {
    reopen(taskId) { task ->
      val replaced = task.acceptedByHelperId
      (if (replaced == null) task else task.replacingHelper(replaced)).copy(cancelReason = null)
    }
  }

  /**
   * Puts a job someone is holding back on the open list.
   *
   * The row is read again inside the transaction, so a job finished a moment ago is not reopened.
   * The thread is removed with it: messages belong to the task rather than to one helper, and the
   * next helper must not read a conversation the customer had with somebody else.
   */
  private suspend fun reopen(taskId: Int, change: (TaskEntity) -> TaskEntity?) {
    database.withTransaction {
      val task = taskDao.findById(taskId) ?: return@withTransaction
      if (!task.status.isActiveEngagement) return@withTransaction
      val changed = change(task) ?: return@withTransaction
      task.acceptedByHelperId?.let { offerDao.delete(taskId, it) }
      taskDao.updateTask(changed.copy(status = TaskStatus.SUBMITTED, acceptedByHelperId = null))
      database.chatDao().deleteMessagesForTask(taskId)
    }
  }

  /** Writes [task] as given — for changes beyond the status, such as who took it. */
  suspend fun updateTask(task: TaskEntity) {
    taskDao.updateTask(task)
  }

  suspend fun updateTaskStatus(task: TaskEntity, newStatus: TaskStatus) {
    taskDao.updateTask(task.copy(status = newStatus))
  }
}
