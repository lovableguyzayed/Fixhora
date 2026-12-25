package com.example.ui.screens.helper

import com.example.data.room.EarningEntity
import com.example.data.room.TaskEntity
import com.example.data.room.TaskStatus
import com.example.data.room.declinedHelperIds
import com.example.data.room.isOwnedBy
import com.example.data.room.isOpenToHelpers
import com.example.data.room.wasReplaced
import com.example.ui.format.RatingSummary
import com.example.ui.format.publicArea
import com.example.ui.format.ratingSummaryOf

/**
 * The tabs on the worker's task list, each backed by a real [TaskStatus].
 *
 * Previously the tabs were plain strings matched in a `when` that fell through to `else -> false`,
 * so "In Progress" and "Cancelled" could never show anything, and a "Pending" tab existed for a
 * status no task ever had.
 */
enum class TaskTab(val status: TaskStatus?) {
  ALL(null),
  NEW(TaskStatus.SUBMITTED),
  /** Jobs this helper has offered to do, waiting for the customer to choose. */
  OFFERED(TaskStatus.SUBMITTED),
  ACCEPTED(TaskStatus.ACCEPTED),
  IN_PROGRESS(TaskStatus.IN_PROGRESS),
  COMPLETED(TaskStatus.COMPLETED),
  DECLINED(TaskStatus.REJECTED),
}

/**
 * Whether a task matches a free-text search.
 *
 * Searches everything a helper would plausibly type: the title, the details, the address and the
 * category name. The search box used to accept input and filter nothing at all.
 *
 * [categoryTitles] maps a category id to its name **in the language currently on screen**, and is
 * supplied by the caller rather than looked up here. Reaching into `dummyCategories` for the title
 * would have meant matching English words while the user reads and types Hindi — and it would have
 * dragged Android resources into a file kept deliberately free of them so it can be unit-tested on
 * a plain JVM. This is the same shape `poster(ownerId, ownerNames)` already uses.
 */
fun TaskEntity.matchesQuery(query: String, categoryTitles: Map<String, String> = emptyMap()): Boolean {
  val trimmed = query.trim()
  if (trimmed.isEmpty()) return true
  val categoryTitle = categoryTitles[categoryId].orEmpty()
  // Only the area is searchable: matching the full address would let a search confirm a house
  // number the card deliberately hides.
  return listOf(descriptionTitle, descriptionDetails, publicArea(locationQuery), categoryTitle).any {
    it.contains(trimmed, ignoreCase = true)
  }
}

/**
 * Still open, posted by somebody else, and not turned down by this helper.
 *
 * `REJECTED` counts as open: builds before v4 marked a task `REJECTED` when one helper declined,
 * which hid it from everybody. Declining is now recorded per helper in `declinedBy` instead.
 */
fun TaskEntity.isOpenFor(helperId: String): Boolean =
  (status == TaskStatus.SUBMITTED || status == TaskStatus.REJECTED) && !isOwnedBy(helperId) && !isDeclinedBy(helperId)

/**
 * Taken by this helper. Builds before v4 never recorded who accepted a task, and on the one phone
 * the app runs on such a task can only have been taken by whoever is using it now.
 */
fun TaskEntity.isTakenBy(helperId: String): Boolean =
  (status.isActiveEngagement || status == TaskStatus.COMPLETED) &&
    (acceptedByHelperId == null || acceptedByHelperId == helperId)

/** Turned down by this helper — or, for a pre-v4 `REJECTED` row that recorded nobody, by whoever declined it on this phone. */
fun TaskEntity.isDeclinedBy(helperId: String): Boolean =
  helperId in declinedHelperIds() || (status == TaskStatus.REJECTED && declinedBy == null)

/**
 * Turned down by this helper and still waiting for someone.
 *
 * Once another helper takes the job it is theirs. It used to stay in the list of the one who
 * declined, now "Accepted", with the customer's full address and a call button.
 */
fun TaskEntity.isDeclinedAndOpen(helperId: String): Boolean =
  !isOwnedBy(helperId) && isDeclinedBy(helperId) && (status == TaskStatus.SUBMITTED || status == TaskStatus.REJECTED)

/** Taken by this helper and then called off by the customer, so the helper finds out. */
fun TaskEntity.wasCancelledOn(helperId: String): Boolean =
  status == TaskStatus.CANCELLED && acceptedByHelperId == helperId

/** Where one helper stands on one job. Decides what their card says and what it may show. */
enum class JobStanding {
  /** Nobody has it, and this helper has not said anything yet. */
  OPEN,
  /** This helper said they can do it; the customer has not chosen. */
  OFFERED,
  /** The customer chose this helper. The only standing that opens the address, chat and number. */
  TAKEN,
  /** This helper offered and the customer chose somebody else. */
  NOT_CHOSEN,
  /** This helper said "not for me". */
  DECLINED,
  /** The customer took this helper off the job to find another. */
  REPLACED,
  /** The customer called it off after choosing this helper. */
  CANCELLED,
  /** Nothing to do with this helper. */
  NONE,
}

/** [offered] is whether [helperId] has an offer on this task. */
fun TaskEntity.standingFor(helperId: String, offered: Boolean): JobStanding =
  when {
    isTakenBy(helperId) -> JobStanding.TAKEN
    wasCancelledOn(helperId) -> JobStanding.CANCELLED
    // Their own job. After the two above, so one taken while that was possible can still be finished
    // or given up.
    isOwnedBy(helperId) -> JobStanding.NONE
    isOpenToHelpers() ->
      when {
        wasReplaced(helperId) -> JobStanding.REPLACED
        isDeclinedBy(helperId) -> JobStanding.DECLINED
        offered -> JobStanding.OFFERED
        else -> JobStanding.OPEN
      }
    // Said once, while the work is going on. After that it is somebody else's history.
    offered && status.isActiveEngagement -> JobStanding.NOT_CHOSEN
    else -> JobStanding.NONE
  }

/**
 * Applies the selected tab and the search box together.
 *
 * With a [helperId], each tab shows that helper's view, by [JobStanding]; [offered] is the ids of
 * the tasks they have offered to do. Without one it filters on status alone.
 */
fun List<TaskEntity>.filterFor(
  tab: TaskTab,
  query: String,
  categoryTitles: Map<String, String> = emptyMap(),
  helperId: String? = null,
  offered: Set<Int> = emptySet(),
): List<TaskEntity> =
  filter { task ->
    val inTab =
      if (helperId == null) {
        tab.status == null || task.status == tab.status
      } else {
        val standing = task.standingFor(helperId, task.id in offered)
        when (tab) {
          TaskTab.ALL -> standing != JobStanding.NONE
          TaskTab.NEW -> standing == JobStanding.OPEN
          TaskTab.OFFERED -> standing == JobStanding.OFFERED
          TaskTab.DECLINED -> standing == JobStanding.DECLINED || standing == JobStanding.REPLACED
          else -> standing == JobStanding.TAKEN && task.status == tab.status
        }
      }
    inTab && task.matchesQuery(query, categoryTitles)
  }

/** Tasks with a live engagement, which are the ones a helper can be in a conversation about. */
fun List<TaskEntity>.conversations(): List<TaskEntity> =
  filter { it.status.isActiveEngagement || it.status == TaskStatus.COMPLETED }

/**
 * This helper's conversations: jobs they took, and open jobs they have asked a question about —
 * [withMessages] being the ids of tasks that have any message at all.
 */
fun List<TaskEntity>.conversationsFor(helperId: String, withMessages: Set<Int>): List<TaskEntity> =
  filter { it.isTakenBy(helperId) || (it.isOpenFor(helperId) && it.id in withMessages) }

/**
 * What a helper's finished jobs came to, in whole rupees. [received] is what they marked as paid and
 * [due] what was agreed but not yet marked. [unpriced] jobs have no agreed price, so they are counted
 * and not guessed at from the budget.
 */
data class EarningsSummary(val received: Long = 0, val due: Long = 0, val unpriced: Int = 0)

fun List<TaskEntity>.earningsSummary(helperId: String, paid: List<EarningEntity>): EarningsSummary {
  val paidIds = paid.map { it.taskId }.toSet()
  val unpaid =
    filter {
      it.status == TaskStatus.COMPLETED && it.isTakenBy(helperId) && !it.isOwnedBy(helperId) && it.id !in paidIds
    }
  return EarningsSummary(
    received = paid.sumOf { it.amount.toLong() },
    due = unpaid.sumOf { (it.agreedPrice ?: 0).toLong() },
    unpriced = unpaid.count { it.agreedPrice == null },
  )
}

/** Counts per status, for the summary row. */
data class HelperStats(
  val availableNow: Int = 0,
  val accepted: Int = 0,
  val inProgress: Int = 0,
  val completed: Int = 0,
  val declined: Int = 0,
  /** What customers who confirmed this helper's work said, or null before anyone has. */
  val rating: RatingSummary? = null,
  val earnings: EarningsSummary = EarningsSummary(),
) {
  val activeNow: Int
    get() = accepted + inProgress
}

fun List<TaskEntity>.toHelperStats() =
  HelperStats(
    availableNow = count { it.status == TaskStatus.SUBMITTED },
    accepted = count { it.status == TaskStatus.ACCEPTED },
    inProgress = count { it.status == TaskStatus.IN_PROGRESS },
    completed = count { it.status == TaskStatus.COMPLETED },
    declined = count { it.status == TaskStatus.REJECTED },
  )

/** One helper's own numbers: what is open to them, and what they took or turned down. */
fun List<TaskEntity>.toHelperStats(helperId: String) =
  HelperStats(
    availableNow = count { it.isOpenFor(helperId) },
    accepted = count { it.isTakenBy(helperId) && it.status == TaskStatus.ACCEPTED },
    inProgress = count { it.isTakenBy(helperId) && it.status == TaskStatus.IN_PROGRESS },
    completed = count { it.isTakenBy(helperId) && it.status == TaskStatus.COMPLETED },
    declined = count { it.isDeclinedAndOpen(helperId) },
    rating = ratingSummaryOf(filter { it.acceptedByHelperId == helperId && !it.isOwnedBy(helperId) }.mapNotNull { it.rating }),
  )
