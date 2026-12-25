package com.example.ui.screens.helper

import com.example.data.room.EarningEntity
import com.example.data.room.TaskEntity
import com.example.data.room.TaskStatus
import com.example.data.room.declinedByHelper
import com.example.data.room.replacingHelper
import com.example.data.room.wasReplaced
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TaskFiltersTest {

  private fun task(
    id: Int,
    status: TaskStatus = TaskStatus.SUBMITTED,
    title: String = "",
    details: String = "",
    location: String = "",
    categoryId: String? = "repairs",
  ) =
    TaskEntity(
      id = id,
      status = status,
      ownerId = "demo",
      categoryId = categoryId,
      locationQuery = location,
      useCurrentLocation = false,
      selectedDistance = 5,
      descriptionTitle = title,
      descriptionDetails = details,
      minBudget = "",
      maxBudget = "",
      photoUris = "",
      createdAt = 0L,
    )

  private val tasks =
    listOf(
      task(1, TaskStatus.SUBMITTED, title = "Leaking kitchen sink", location = "Noida"),
      task(2, TaskStatus.ACCEPTED, title = "Deep clean flat", location = "Bengaluru", categoryId = "cleaning"),
      task(3, TaskStatus.IN_PROGRESS, title = "Paint one wall", location = "Kolkata", categoryId = "painting"),
      task(4, TaskStatus.COMPLETED, title = "Fix ceiling fan", location = "Lucknow"),
      task(5, TaskStatus.REJECTED, title = "Move furniture", location = "Mumbai", categoryId = "moving"),
    )

  /** The bug this replaces: "In Progress" and "Cancelled" fell through to `else -> false`. */
  @Test
  fun `every tab selects its own status`() {
    assertEquals(listOf(1), tasks.filterFor(TaskTab.NEW, "").map { it.id })
    assertEquals(listOf(2), tasks.filterFor(TaskTab.ACCEPTED, "").map { it.id })
    assertEquals(listOf(3), tasks.filterFor(TaskTab.IN_PROGRESS, "").map { it.id })
    assertEquals(listOf(4), tasks.filterFor(TaskTab.COMPLETED, "").map { it.id })
    assertEquals(listOf(5), tasks.filterFor(TaskTab.DECLINED, "").map { it.id })
  }

  @Test
  fun `the all tab keeps everything`() {
    assertEquals(tasks.map { it.id }, tasks.filterFor(TaskTab.ALL, "").map { it.id })
  }

  @Test
  fun `every tab is reachable, so none can be permanently empty`() {
    TaskTab.entries.forEach { tab ->
      assertTrue("${tab.name} matched nothing", tasks.filterFor(tab, "").isNotEmpty())
    }
  }

  /** Category titles come from the caller, in whatever language is on screen. */
  private val englishTitles =
    mapOf("repairs" to "Home Repairs", "cleaning" to "Cleaning", "painting" to "Painting",
          "moving" to "Moving Help")

  /** The search box previously accepted input and filtered nothing. */
  @Test
  fun `search matches title, details, location and category name`() {
    assertEquals(listOf(1), tasks.filterFor(TaskTab.ALL, "sink").map { it.id })
    assertEquals(listOf(2), tasks.filterFor(TaskTab.ALL, "bengaluru").map { it.id })
    assertEquals(listOf(3), tasks.filterFor(TaskTab.ALL, "Painting", englishTitles).map { it.id })
    assertTrue(tasks.filterFor(TaskTab.ALL, "definitely-not-there").isEmpty())
  }

  /**
   * The point of taking the titles as a parameter: a Hindi user types Hindi, and the search has to
   * match what is actually on their screen rather than the English the data happens to carry.
   */
  @Test
  fun `search matches the category name in whatever language was supplied`() {
    val hindiTitles = mapOf("painting" to "पेंटिंग")

    assertEquals(listOf(3), tasks.filterFor(TaskTab.ALL, "पेंटिंग", hindiTitles).map { it.id })
    // The English name is not on screen in that language, so it must not match.
    assertTrue(tasks.filterFor(TaskTab.ALL, "Painting", hindiTitles).isEmpty())
  }

  /** With no titles supplied, search still works on everything else the task carries. */
  @Test
  fun `search without category titles falls back to the task's own fields`() {
    assertEquals(listOf(1), tasks.filterFor(TaskTab.ALL, "sink").map { it.id })
    assertTrue(tasks.filterFor(TaskTab.ALL, "Painting").isEmpty())
  }

  @Test
  fun `search is case and whitespace insensitive`() {
    assertEquals(listOf(1), tasks.filterFor(TaskTab.ALL, "  LEAKING  ").map { it.id })
    assertEquals(tasks.size, tasks.filterFor(TaskTab.ALL, "   ").size)
  }

  @Test
  fun `tab and search apply together`() {
    assertEquals(listOf(1), tasks.filterFor(TaskTab.NEW, "sink").map { it.id })
    assertTrue(tasks.filterFor(TaskTab.COMPLETED, "sink").isEmpty())
  }

  @Test
  fun `a task with no details still matches on its other fields`() {
    val sparse = listOf(task(9, title = "", details = "", location = "Pune", categoryId = null))

    assertTrue(sparse.filterFor(TaskTab.ALL, "pune").isNotEmpty())
    assertFalse(sparse.first().matchesQuery("repairs"))
  }

  @Test
  fun `conversations cover live and finished engagements only`() {
    assertEquals(listOf(2, 3, 4), tasks.conversations().map { it.id })
  }

  @Test
  fun `stats count each status`() {
    val stats = tasks.toHelperStats()

    assertEquals(1, stats.availableNow)
    assertEquals(1, stats.accepted)
    assertEquals(1, stats.inProgress)
    assertEquals(1, stats.completed)
    assertEquals(1, stats.declined)
    assertEquals(2, stats.activeNow)
  }

  @Test
  fun `stats of an empty list are all zero`() {
    val stats = emptyList<TaskEntity>().toHelperStats()

    assertEquals(HelperStats(), stats)
    assertEquals(0, stats.activeNow)
  }

  // ------------------------------------------------------------------ one helper's view

  private val open = task(10, TaskStatus.SUBMITTED, title = "Fix tap")
  private val declinedByMe = task(11, TaskStatus.SUBMITTED, title = "Paint door").declinedByHelper("me")
  private val declinedByOther = task(12, TaskStatus.SUBMITTED, title = "Move sofa").declinedByHelper("other")
  private val mine = task(13, TaskStatus.ACCEPTED, title = "Clean flat").copy(acceptedByHelperId = "me")
  private val someoneElses = task(14, TaskStatus.IN_PROGRESS, title = "Wire lamp").copy(acceptedByHelperId = "other")
  private val legacyAccepted = task(15, TaskStatus.COMPLETED, title = "Old job")
  private val legacyRejected = task(16, TaskStatus.REJECTED, title = "Old decline")
  private val world = listOf(open, declinedByMe, declinedByOther, mine, someoneElses, legacyAccepted, legacyRejected)

  /** The bug: one helper's "Not for me" set the task to REJECTED and hid it from everyone. */
  @Test
  fun `declining hides a job from that helper only`() {
    assertFalse(declinedByMe.isOpenFor("me"))
    assertTrue(declinedByMe.isOpenFor("other"))
    assertTrue(declinedByOther.isOpenFor("me"))
    assertEquals(TaskStatus.SUBMITTED, declinedByMe.status)
  }

  @Test
  fun `the new tab shows only jobs open to this helper`() {
    assertEquals(listOf(10, 12), world.filterFor(TaskTab.NEW, "", helperId = "me").map { it.id })
  }

  @Test
  fun `a job someone else took is not on this helper's lists`() {
    val all = world.filterFor(TaskTab.ALL, "", helperId = "me").map { it.id }
    assertFalse(14 in all)
    assertTrue(13 in all)
  }

  /** Builds before v4 recorded no helper; on one phone such a job is the current helper's. */
  @Test
  fun `a job accepted before helpers were recorded counts as this helper's`() {
    assertTrue(legacyAccepted.isTakenBy("me"))
    assertEquals(listOf(15), world.filterFor(TaskTab.COMPLETED, "", helperId = "me").map { it.id })
  }

  @Test
  fun `the declined tab shows what this helper turned down`() {
    assertEquals(listOf(11, 16), world.filterFor(TaskTab.DECLINED, "", helperId = "me").map { it.id })
  }

  @Test
  fun `a helper's stats are their own`() {
    val stats = world.toHelperStats("me")

    assertEquals(2, stats.availableNow) // 10 and 12
    assertEquals(1, stats.accepted) // 13
    assertEquals(0, stats.inProgress) // 14 is someone else's
    assertEquals(1, stats.completed) // 15
    assertEquals(2, stats.declined) // 11 and 16
  }

  /** A question asked before accepting is a conversation, so it can be answered. */
  @Test
  fun `conversations include open jobs this helper has asked about`() {
    val ids = world.conversationsFor("me", withMessages = setOf(10, 14)).map { it.id }

    assertEquals(listOf(10, 13, 15), ids)
  }

  @Test
  fun `a helper's rating averages only the jobs they did`() {
    val world =
      listOf(
        task(30, TaskStatus.COMPLETED).copy(acceptedByHelperId = "me", rating = 5),
        task(31, TaskStatus.COMPLETED).copy(acceptedByHelperId = "me", rating = 4),
        task(32, TaskStatus.COMPLETED).copy(acceptedByHelperId = "me"),
        task(33, TaskStatus.COMPLETED).copy(acceptedByHelperId = "other", rating = 1),
      )

    val rating = world.toHelperStats("me").rating

    assertEquals(com.example.ui.format.RatingSummary(average = 4.5, count = 2), rating)
    assertEquals(null, listOf(task(34)).toHelperStats("me").rating)
  }

  /** The one who declined kept the card, full address and call button included. */
  @Test
  fun `a job I declined leaves my list once another helper takes it`() {
    val waiting = task(40).declinedByHelper("me")
    val taken = task(41, TaskStatus.ACCEPTED).declinedByHelper("me").copy(acceptedByHelperId = "other")

    assertEquals(listOf(40), listOf(waiting, taken).filterFor(TaskTab.DECLINED, "", helperId = "me").map { it.id })
    assertEquals(listOf(40), listOf(waiting, taken).filterFor(TaskTab.ALL, "", helperId = "me").map { it.id })
  }

  @Test
  fun `a helper sees a job the customer cancelled on them, and nobody else's`() {
    val mine = task(42, TaskStatus.CANCELLED).copy(acceptedByHelperId = "me")
    val others = task(43, TaskStatus.CANCELLED).copy(acceptedByHelperId = "other")
    val never = task(44, TaskStatus.CANCELLED)

    assertEquals(listOf(42), listOf(mine, others, never).filterFor(TaskTab.ALL, "", helperId = "me").map { it.id })
  }

  @Test
  fun `a replaced helper is not offered the job again, others are`() {
    val job = task(45).replacingHelper("me")

    assertTrue(job.wasReplaced("me"))
    assertFalse(job.isOpenFor("me"))
    assertFalse(job.wasReplaced("other"))
    assertTrue(job.isOpenFor("other"))
    assertFalse("an ordinary no is not a replacement", task(46).declinedByHelper("me").wasReplaced("me"))
  }

  @Test
  fun `search finds the area but cannot confirm a house number`() {
    val job = task(47, location = "H-No 42, Block B, Sector 62, Noida, Uttar Pradesh 201309, India")

    assertTrue(job.matchesQuery("sector 62"))
    assertFalse(job.matchesQuery("H-No 42"))
  }

  @Test
  fun `each standing is told apart, and only being chosen counts as having the job`() {
    val open = task(50)
    val mine = task(51, TaskStatus.ACCEPTED).copy(acceptedByHelperId = "me")
    val lost = task(52, TaskStatus.ACCEPTED).copy(acceptedByHelperId = "other")

    assertEquals(JobStanding.OPEN, open.standingFor("me", offered = false))
    assertEquals(JobStanding.OFFERED, open.standingFor("me", offered = true))
    assertEquals(JobStanding.TAKEN, mine.standingFor("me", offered = true))
    assertEquals(JobStanding.NOT_CHOSEN, lost.standingFor("me", offered = true))
    assertEquals(JobStanding.NONE, lost.standingFor("me", offered = false))
    assertEquals(JobStanding.NONE, lost.copy(status = TaskStatus.COMPLETED).standingFor("me", offered = true))
    assertEquals(JobStanding.DECLINED, open.declinedByHelper("me").standingFor("me", offered = false))
    assertEquals(JobStanding.REPLACED, open.replacingHelper("me").standingFor("me", offered = false))
  }

  @Test
  fun `a job I offered for moves from new to waiting`() {
    val world = listOf(task(60), task(61))

    fun ids(tab: TaskTab) = world.filterFor(tab, "", helperId = "me", offered = setOf(61)).map { it.id }

    assertEquals(listOf(60), ids(TaskTab.NEW))
    assertEquals(listOf(61), ids(TaskTab.OFFERED))
    assertEquals(listOf(60, 61), ids(TaskTab.ALL))
  }

  @Test
  fun `my own job is not offered to me, only to others`() {
    val own = task(70).copy(ownerId = "me")
    val world = listOf(own, task(71))

    assertFalse(own.isOpenFor("me"))
    assertTrue(own.isOpenFor("other"))
    assertEquals(JobStanding.NONE, own.standingFor("me", offered = true))
    TaskTab.entries.forEach { tab ->
      assertFalse(tab.name, 70 in world.filterFor(tab, "", helperId = "me", offered = setOf(70)).map { it.id })
    }
    assertEquals(1, world.toHelperStats("me").availableNow)
    assertEquals(0, listOf(own.declinedByHelper("me")).toHelperStats("me").declined)
    assertTrue(world.conversationsFor("me", withMessages = setOf(70)).isEmpty())
  }

  /** Older builds allowed it. Hidden, it could be neither finished nor given up. */
  @Test
  fun `my own job taken before this was stopped stays, but its stars do not count`() {
    val taken = task(72, TaskStatus.IN_PROGRESS).copy(ownerId = "me", acceptedByHelperId = "me")
    val rated = task(73, TaskStatus.COMPLETED).copy(ownerId = "me", acceptedByHelperId = "me", rating = 5)

    assertEquals(JobStanding.TAKEN, taken.standingFor("me", offered = false))
    assertEquals(null, listOf(taken, rated).toHelperStats("me").rating)
  }

  @Test
  fun `earnings are what was marked as paid, what is still due, and jobs without a price`() {
    fun done(id: Int, price: Int?, helper: String = "me", owner: String = "someone") =
      task(id, TaskStatus.COMPLETED).copy(ownerId = owner, acceptedByHelperId = helper, agreedPrice = price)
    val tasks =
      listOf(
        done(1, 500),
        done(2, 700),
        done(3, null),
        done(4, 900, helper = "other"),
        done(5, 900, owner = "me"),
        done(6, 900).copy(status = TaskStatus.IN_PROGRESS),
      )
    // Job 99 is gone: its customer deleted it.
    val paid = listOf(EarningEntity(1, "me", 500), EarningEntity(99, "me", 1_000))

    assertEquals(EarningsSummary(received = 1_500, due = 700, unpriced = 1), tasks.earningsSummary("me", paid))
  }
}
