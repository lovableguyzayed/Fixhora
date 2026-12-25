package com.example.data.room

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/**
 * [blockerId] wants nothing more to do with [blockedId].
 *
 * One row, but it holds both ways: neither sees the other's jobs or offers. Only the one who made it
 * can undo it, and nothing is deleted because of it, so undoing it brings everything back.
 */
@Entity(tableName = "blocks", primaryKeys = ["blockerId", "blockedId"], indices = [Index(value = ["blockedId"])])
data class BlockEntity(
  val blockerId: String,
  val blockedId: String,
  val createdAt: Long = System.currentTimeMillis(),
)

/** What a report is about. Stored by [storageValue], so it means the same in either language. */
enum class ReportReason(val storageValue: String) {
  RUDE("rude"),
  MONEY("money"),
  FAKE("fake"),
  UNSAFE("unsafe"),
  OTHER("other");

  companion object {
    private val BY_STORAGE_VALUE = entries.associateBy { it.storageValue }

    fun fromStorage(value: String?): ReportReason = BY_STORAGE_VALUE[value] ?: OTHER
  }
}

/**
 * One person's complaint about another. There is no server, so it is a record on this phone and not
 * something anybody at FixoraX reads; the screens say so.
 */
@Entity(tableName = "reports", indices = [Index(value = ["reporterId"])])
data class ReportEntity(
  @PrimaryKey(autoGenerate = true) val id: Int = 0,
  val reporterId: String,
  val reportedId: String,
  /** What the job was called. Copied, because the job itself may be deleted later. */
  val taskTitle: String,
  /** One of the [ReportReason] storage values. */
  val reason: String,
  val details: String,
  /**
   * The conversation as it stood, one message a line; see [reportedMessages]. Blocking the person
   * who holds the job empties its thread, and with it what the report is about.
   */
  val chat: String,
  val createdAt: Long = System.currentTimeMillis(),
)

/** One line of [ReportEntity.chat]. [senderId] is as in [ChatMessageEntity.senderId]. */
data class ReportedMessage(val senderId: String, val text: String)

private const val MESSAGE_SEPARATOR = "\n"
private const val SENDER_SEPARATOR = "\t"

/** Joins [messages], oldest first, for storage in [ReportEntity.chat]. */
fun joinReportedMessages(messages: List<ChatMessageEntity>): String =
  messages.joinToString(MESSAGE_SEPARATOR) { message ->
    message.senderId + SENDER_SEPARATOR + message.text.replace(MESSAGE_SEPARATOR, " ").trim()
  }

fun ReportEntity.reportedMessages(): List<ReportedMessage> =
  chat.split(MESSAGE_SEPARATOR).filter { SENDER_SEPARATOR in it }.map { line ->
    ReportedMessage(line.substringBefore(SENDER_SEPARATOR), line.substringAfter(SENDER_SEPARATOR))
  }

@Dao
interface SafetyDao {

  @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertBlock(block: BlockEntity)

  @Query("DELETE FROM blocks WHERE blockerId = :blockerId AND blockedId = :blockedId")
  suspend fun deleteBlock(blockerId: String, blockedId: String)

  @Query("SELECT * FROM blocks WHERE blockerId = :blockerId ORDER BY createdAt DESC, blockedId")
  fun observeBlocksBy(blockerId: String): Flow<List<BlockEntity>>

  /** Everyone [userId] has blocked, and everyone who has blocked them. */
  @Query(
    "SELECT blockedId FROM blocks WHERE blockerId = :userId " +
      "UNION SELECT blockerId FROM blocks WHERE blockedId = :userId"
  )
  fun observeApartFrom(userId: String): Flow<List<String>>

  /** More than zero when either of the two has blocked the other. */
  @Query(
    "SELECT COUNT(*) FROM blocks WHERE (blockerId = :one AND blockedId = :other) " +
      "OR (blockerId = :other AND blockedId = :one)"
  )
  suspend fun countBlocksBetween(one: String, other: String): Int

  /** Gives [to] the blocks [from] made, except one on themselves. A copy keeps the original's time. */
  @Query(
    "INSERT OR IGNORE INTO blocks (blockerId, blockedId, createdAt) " +
      "SELECT :to, blockedId, createdAt FROM blocks WHERE blockerId = :from AND blockedId != :to"
  )
  suspend fun copyBlocks(from: String, to: String)

  /** Takes [copyBlocks] back. The time tells a copy from a block [to] made themselves. */
  @Query(
    "DELETE FROM blocks WHERE blockerId = :to AND EXISTS (SELECT 1 FROM blocks AS original " +
      "WHERE original.blockerId = :from AND original.blockedId = blocks.blockedId " +
      "AND original.createdAt = blocks.createdAt)"
  )
  suspend fun removeCopiedBlocks(from: String, to: String)

  @Query("DELETE FROM blocks WHERE blockerId = :userId OR blockedId = :userId")
  suspend fun deleteBlocksInvolving(userId: String)

  @Insert suspend fun insertReport(report: ReportEntity)

  @Query("SELECT * FROM reports WHERE reporterId = :reporterId ORDER BY createdAt DESC, id DESC")
  fun observeReportsBy(reporterId: String): Flow<List<ReportEntity>>

  @Query("DELETE FROM reports WHERE id = :id AND reporterId = :reporterId")
  suspend fun deleteReport(id: Int, reporterId: String)

  @Query("DELETE FROM reports WHERE reporterId = :reporterId") suspend fun deleteReportsBy(reporterId: String)
}
