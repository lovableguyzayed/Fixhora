package com.example.data.repository

import androidx.room.withTransaction
import com.example.data.room.AppDatabase
import com.example.data.room.BlockEntity
import com.example.data.room.ReportEntity
import com.example.data.room.ReportReason
import com.example.data.room.TaskEntity
import com.example.data.room.joinReportedMessages
import com.example.data.seed.DemoDataSeeder
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Reporting and blocking people. */
class SafetyRepository(private val database: AppDatabase, private val taskRepository: TaskRepository) {

  private val dao = database.safetyDao()

  /** The people [userId] has blocked, latest first. */
  fun blocksBy(userId: String): Flow<List<BlockEntity>> = dao.observeBlocksBy(userId)

  /** Everyone [userId] must not meet in the app: blocked by them, or having blocked them. */
  fun apartFrom(userId: String): Flow<Set<String>> = dao.observeApartFrom(userId).map { it.toSet() }

  fun reportsBy(userId: String): Flow<List<ReportEntity>> = dao.observeReportsBy(userId)

  /**
   * Saves [reporterId]'s report when there is a [reason], and blocks [reportedId] when asked to.
   *
   * The report is written first: blocking takes the job back from whoever holds it, and that empties
   * the conversation the report keeps a copy of.
   */
  suspend fun submit(
    reporterId: String,
    reportedId: String,
    taskId: Int,
    reason: ReportReason?,
    details: String,
    block: Boolean,
  ) {
    if (reporterId == reportedId) return
    database.withTransaction {
      if (reason != null) {
        val task = database.taskDao().findById(taskId)
        dao.insertReport(
          ReportEntity(
            reporterId = reporterId,
            reportedId = reportedId,
            taskTitle = task?.descriptionTitle.orEmpty(),
            reason = reason.storageValue,
            details = details.trim().take(MAX_DETAILS_LENGTH),
            chat = task?.let { conversationWith(it, reportedId) }.orEmpty(),
          )
        )
      }
      if (block && canBlock(reportedId)) block(reporterId, reportedId)
    }
  }

  /**
   * The thread, when [reportedId] is one of the two it belongs to. A helper who has only offered is
   * not: what is in it may be somebody else's question, and a report must not put it in their mouth.
   */
  private suspend fun conversationWith(task: TaskEntity, reportedId: String): String {
    if (task.ownerId != reportedId && task.acceptedByHelperId != reportedId) return ""
    return joinReportedMessages(database.chatDao().latestMessages(task.id, MAX_MESSAGES).asReversed())
  }

  /** Ends any job the two have going, the same way as when either of them leaves it. */
  private suspend fun block(blockerId: String, blockedId: String) {
    dao.insertBlock(BlockEntity(blockerId, blockedId))
    val taskDao = database.taskDao()
    taskDao
      .tasksAcceptedBy(blockedId)
      .filter { it.ownerId == blockerId && it.status.isActiveEngagement }
      .forEach { taskRepository.replaceHelper(it.id) }
    taskDao
      .tasksAcceptedBy(blockerId)
      .filter { it.ownerId == blockedId && it.status.isActiveEngagement }
      .forEach { taskRepository.releaseByHelper(it.id, blockerId) }
  }

  suspend fun unblock(blockerId: String, blockedId: String) = dao.deleteBlock(blockerId, blockedId)

  suspend fun deleteReport(id: Int, reporterId: String) = dao.deleteReport(id, reporterId)

  companion object {
    const val MAX_DETAILS_LENGTH = 500

    /** Enough to show what happened without letting one report grow without end. */
    const val MAX_MESSAGES = 50

    /** Guests all share one id, so blocking one would block every task posted without an account. */
    fun canBlock(userId: String): Boolean = userId != TaskEntity.GUEST_OWNER_ID && canReport(userId)

    /** Nobody is behind a sample job. */
    fun canReport(userId: String): Boolean = userId != DemoDataSeeder.DEMO_OWNER_ID
  }
}
