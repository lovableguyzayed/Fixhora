package com.example.data.repository

import androidx.room.withTransaction
import com.example.data.room.AppDatabase
import com.example.data.room.EarningEntity
import com.example.data.room.JobOfferEntity
import com.example.data.room.PRICE_RANGE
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

/** What a customer wrote about a helper. [firstName] is null for somebody without an account. */
data class HelperReview(
  val taskId: Int,
  val rating: Int,
  val text: String,
  val firstName: String?,
  val writtenAt: Long?,
)

class TaskRepository(private val database: AppDatabase) {

  private val taskDao = database.taskDao()

  private val offerDao = database.jobOfferDao()

  private val safetyDao = database.safetyDao()

  private val earningDao = database.earningDao()

  /** Tasks a helper can still pick up. */
  val openTasks: Flow<List<TaskEntity>> = taskDao.getTasksByStatus(TaskStatus.SUBMITTED)

  /** Every posted task, in any state. Drafts stay private to their author. */
  val allPostedTasks: Flow<List<TaskEntity>> = taskDao.getAllPostedTasks()

  /** What one customer has posted, newest first. Their own drafts are not included. */
  fun tasksForOwner(ownerId: String): Flow<List<TaskEntity>> = taskDao.getTasksForOwner(ownerId)

  /** The ratings customers have given [helperId], watched. */
  fun ratingsFor(helperId: String): Flow<List<Int>> =
    taskDao.observeRatingsFor(helperId).map { it.filterNotNull() }

  /**
   * The reviews of [helperId] that others may read, latest first. Only the first name of whoever wrote
   * one goes any further than this.
   */
  fun reviewsFor(helperId: String): Flow<List<HelperReview>> =
    taskDao.observeReviewsFor(helperId).map { rows ->
      rows.map { row ->
        HelperReview(
          taskId = row.taskId,
          rating = row.rating,
          text = row.review.trim(),
          firstName = row.authorName?.trim()?.split(Regex("\\s+"))?.first()?.ifEmpty { null },
          writtenAt = row.confirmedAt,
        )
      }
    }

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

  /** Every offer [helperId] has made. */
  fun offersBy(helperId: String): Flow<List<JobOfferEntity>> = offerDao.observeBy(helperId)

  /** How many helpers want each task; tasks nobody wants yet are absent. */
  val offerCounts: Flow<Map<Int, Int>> =
    offerDao.observeCounts().map { counts -> counts.associate { it.taskId to it.offers } }

  /**
   * [helperId] says they can do the job, and for how much. Nothing about the customer is revealed by
   * it. Offering again changes the price and keeps the place in the queue. Does nothing
   * on a job that is no longer open, for a helper the customer has already replaced on it, for the
   * customer themselves, or when either of the two has blocked the other.
   */
  suspend fun offerToHelp(taskId: Int, helperId: String, price: Int) {
    if (price !in PRICE_RANGE) return
    database.withTransaction {
      val task = taskDao.findById(taskId) ?: return@withTransaction
      if (!task.isOpenToHelpers() || task.isOwnedBy(helperId) || task.wasReplaced(helperId)) {
        return@withTransaction
      }
      if (safetyDao.countBlocksBetween(task.ownerId, helperId) > 0) return@withTransaction
      // Offering after an earlier "not for me" takes that back.
      if (helperId in task.declinedHelperIds()) taskDao.updateTask(task.withoutDeclineBy(helperId))
      offerDao.insert(JobOfferEntity(taskId, helperId, price = price))
      offerDao.updatePrice(taskId, helperId, price)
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
   * The customer picks [helperId], which is what gives them the job, the address and the number, and
   * makes their price the agreed one. [price] is what the customer was shown: if the helper has
   * changed it since, nothing happens and the new one is there to see. It is null for an offer from
   * before prices were asked for; that job has no price until one is proposed and accepted.
   *
   * Returns false, changing nothing, if that helper has taken the offer back or the job is no longer
   * open, if they would be choosing themselves, or if either has blocked the other. The other offers
   * are kept, in case this helper drops out.
   */
  suspend fun chooseHelper(taskId: Int, helperId: String, price: Int?): Boolean =
    database.withTransaction {
      val task = taskDao.findById(taskId)
      val offer = offerDao.find(taskId, helperId)
      if (
        task == null ||
          !task.isOpenToHelpers() ||
          task.isOwnedBy(helperId) ||
          offer == null ||
          offer.price != price ||
          safetyDao.countBlocksBetween(task.ownerId, helperId) > 0
      ) {
        false
      } else {
        taskDao.updateTask(
          task.copy(
            status = TaskStatus.ACCEPTED,
            acceptedByHelperId = helperId,
            cancelReason = null,
            agreedPrice = price,
            proposedPrice = null,
          )
        )
        true
      }
    }

  // ------------------------------------------------------------------ price and earnings

  /**
   * [helperId] asks for a different price on a job they hold. The agreed one stands until the
   * customer answers. Returns false, changing nothing, if the job is not theirs, is finished, or is
   * already paid for.
   */
  suspend fun proposePrice(taskId: Int, helperId: String, price: Int): Boolean =
    database.withTransaction {
      val task = taskDao.findById(taskId)
      if (
        price !in PRICE_RANGE ||
          task == null ||
          task.acceptedByHelperId != helperId ||
          !task.status.isActiveEngagement ||
          task.agreedPrice == price ||
          earningDao.find(taskId, helperId) != null
      ) {
        false
      } else {
        taskDao.updateTask(task.copy(proposedPrice = price))
        true
      }
    }

  /** The helper no longer asks for a different price. */
  suspend fun withdrawProposal(taskId: Int, helperId: String) {
    database.withTransaction {
      val task = taskDao.findById(taskId) ?: return@withTransaction
      if (task.acceptedByHelperId == helperId) taskDao.updateTask(task.copy(proposedPrice = null))
    }
  }

  /**
   * [ownerId] agrees to the price their helper asks for, or does not and keeps the old one. [price]
   * is the one they were shown: nobody agrees to a figure they have not seen.
   */
  suspend fun answerProposal(taskId: Int, ownerId: String, price: Int, accept: Boolean): Boolean =
    database.withTransaction {
      val task = taskDao.findById(taskId)
      if (task == null || !task.isOwnedBy(ownerId) || task.proposedPrice != price) {
        false
      } else {
        taskDao.updateTask(task.copy(agreedPrice = if (accept) price else task.agreedPrice, proposedPrice = null))
        true
      }
    }

  /** What [helperId] says they were paid, one entry a job. */
  fun earningsOf(helperId: String): Flow<List<EarningEntity>> = earningDao.observeFor(helperId)

  /**
   * [helperId] was paid the agreed price for a job they finished. A new price nobody has answered goes
   * with it: the money has changed hands.
   */
  suspend fun markPaid(taskId: Int, helperId: String): Boolean =
    database.withTransaction {
      val task = taskDao.findById(taskId)
      val price = task?.agreedPrice
      if (task == null || price == null || task.acceptedByHelperId != helperId || task.status != TaskStatus.COMPLETED) {
        false
      } else {
        earningDao.insert(EarningEntity(taskId, helperId, price))
        if (task.proposedPrice != null) taskDao.updateTask(task.copy(proposedPrice = null))
        true
      }
    }

  /** Takes [markPaid] back, for a tap by mistake. */
  suspend fun undoPaid(taskId: Int, helperId: String) = earningDao.delete(taskId, helperId)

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
      taskDao.updateTask(
        changed.copy(
          status = TaskStatus.SUBMITTED,
          acceptedByHelperId = null,
          // Agreed with that helper; the next one names their own.
          agreedPrice = null,
          proposedPrice = null,
        )
      )
      database.chatDao().deleteMessagesForTask(taskId)
    }
  }

  /** Writes [task] as given — for changes beyond the status, such as who took it. */
  suspend fun updateTask(task: TaskEntity) {
    taskDao.updateTask(task)
  }

  /**
   * Moves [task] on to [newStatus], unless it has moved already. The row is read again, so that a
   * price agreed since [task] was read is not written over.
   */
  suspend fun updateTaskStatus(task: TaskEntity, newStatus: TaskStatus) {
    database.withTransaction {
      val current = taskDao.findById(task.id) ?: return@withTransaction
      if (current.status == task.status) taskDao.updateTask(current.copy(status = newStatus))
    }
  }
}
