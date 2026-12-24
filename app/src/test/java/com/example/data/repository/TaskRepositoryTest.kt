package com.example.data.repository

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.room.AppDatabase
import com.example.data.room.ChatMessageEntity
import com.example.data.room.JobOfferEntity
import com.example.data.room.TaskEntity
import com.example.data.room.TaskStatus
import com.example.data.room.declinedHelperIds
import com.example.data.room.helperLeft
import com.example.data.room.wasReplaced
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The draft transactions, which were written for a real bug and never tested.
 *
 * Batch 1 wrapped `saveDraft` and `submitTask` in `withTransaction` because the autosave is
 * debounced and fires repeatedly: a read-then-write without a transaction lets two saves both miss
 * the existing draft and insert, leaving the customer with two half-written tasks. Batch 3 fixed a
 * related bug where a late autosave recreated a draft *after* submit. None of it had coverage.
 */
@RunWith(RobolectricTestRunner::class)
// A plain Application, not FixhoraApplication: the composition root opens the production database
// and seeds demo data in onCreate, which has no business running inside a database test.
@Config(sdk = [34], application = Application::class)
class TaskRepositoryTest {

  private lateinit var database: AppDatabase
  private lateinit var repository: TaskRepository

  private val owner = "anita"

  @Before
  fun setUp() {
    val context: Context = ApplicationProvider.getApplicationContext()
    database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
    repository = TaskRepository(database)
  }

  @After
  fun tearDown() {
    database.close()
  }

  private fun draft(title: String, ownerId: String = owner) =
    TaskEntity(
      status = TaskStatus.DRAFT,
      ownerId = ownerId,
      categoryId = "repairs",
      locationQuery = "Noida",
      useCurrentLocation = false,
      selectedDistance = 5,
      descriptionTitle = title,
      descriptionDetails = "",
      minBudget = "",
      maxBudget = "",
      photoUris = "",
    )

  private suspend fun allRows() = database.taskDao().getAllPostedTasks().first()

  /**
   * Every row, drafts included.
   *
   * Counted with a raw query rather than by adding a DAO method: production code should not grow a
   * function that exists only so a test can look at it.
   */
  private fun countAllRows(): Int =
    database.openHelper.readableDatabase.query("SELECT COUNT(*) FROM tasks").use { cursor ->
      cursor.moveToFirst()
      cursor.getInt(0)
    }

  @Test
  fun `repeated saves keep exactly one draft and the latest content`() = runBlocking {
    repository.saveDraft(draft("Leak"))
    repository.saveDraft(draft("Leaking"))
    repository.saveDraft(draft("Leaking kitchen sink"))

    val stored = repository.getDraftTask(owner)

    assertNotNull(stored)
    assertEquals("Leaking kitchen sink", stored!!.descriptionTitle)
    // One draft row, not three.
    assertEquals(0, allRows().size)
    assertEquals(1, countAllRows())
  }

  /**
   * Overlapping autosaves must not both decide there is no draft yet.
   *
   * Honest about what this proves: `runBlocking` gives one thread, so this exercises interleaving
   * at suspension points rather than true parallelism. It is a regression guard on the
   * read-then-write shape, not a proof of thread safety — a real race needs a device.
   */
  @Test
  fun `concurrent saves still leave one draft`() = runBlocking {
    coroutineScope {
        listOf(
            async { repository.saveDraft(draft("A")) },
            async { repository.saveDraft(draft("B")) },
            async { repository.saveDraft(draft("C")) },
          )
          .awaitAll()
      }

    assertEquals(1, countAllRows())
  }

  @Test
  fun `submitting promotes the draft in place rather than adding a row`() = runBlocking {
    repository.saveDraft(draft("Leaking kitchen sink"))
    val draftId = repository.getDraftTask(owner)!!.id

    repository.submitTask(draft("Leaking kitchen sink"))

    val posted = allRows()
    assertEquals(1, posted.size)
    assertEquals("the draft was copied instead of promoted", draftId, posted.first().id)
    assertEquals(TaskStatus.SUBMITTED, posted.first().status)
    // Nothing left behind for the wizard to pick up next time.
    assertNull(repository.getDraftTask(owner))
  }

  @Test
  fun `submitting without a draft still posts the task`() = runBlocking {
    repository.submitTask(draft("Paint one wall"))

    val posted = allRows()
    assertEquals(1, posted.size)
    assertEquals("Paint one wall", posted.first().descriptionTitle)
  }

  @Test
  fun `a submitted task gets a real creation time`() = runBlocking {
    val before = System.currentTimeMillis()

    repository.submitTask(draft("Deep clean flat"))

    assertTrue(allRows().first().createdAt >= before)
  }

  @Test
  fun `discarding removes the draft and nothing else`() = runBlocking {
    repository.submitTask(draft("Already posted"))
    repository.saveDraft(draft("Still being written"))

    repository.discardDraft(owner)

    assertNull(repository.getDraftTask(owner))
    assertEquals(listOf("Already posted"), allRows().map { it.descriptionTitle })
  }

  /** One customer's autosave must never touch another customer's draft. */
  @Test
  fun `drafts are per owner`() = runBlocking {
    repository.saveDraft(draft("Anita's task", ownerId = "anita"))
    repository.saveDraft(draft("Bharat's task", ownerId = "bharat"))

    assertEquals("Anita's task", repository.getDraftTask("anita")?.descriptionTitle)
    assertEquals("Bharat's task", repository.getDraftTask("bharat")?.descriptionTitle)
    assertEquals(2, countAllRows())
  }

  @Test
  fun `discarding one owner's draft leaves another's alone`() = runBlocking {
    repository.saveDraft(draft("Anita's task", ownerId = "anita"))
    repository.saveDraft(draft("Bharat's task", ownerId = "bharat"))

    repository.discardDraft("anita")

    assertNull(repository.getDraftTask("anita"))
    assertNotNull(repository.getDraftTask("bharat"))
  }

  @Test
  fun `updating a status writes it and keeps the row`() = runBlocking {
    repository.submitTask(draft("Fix ceiling fan"))
    val task = allRows().first()

    repository.updateTaskStatus(task, TaskStatus.ACCEPTED)

    assertEquals(TaskStatus.ACCEPTED, database.taskDao().observeTask(task.id).first()?.status)
    assertEquals(1, countAllRows())
  }

  @Test
  fun `a customer only sees their own posted tasks`() = runBlocking {
    repository.submitTask(draft("Anita's task", ownerId = "anita"))
    repository.submitTask(draft("Bharat's task", ownerId = "bharat"))

    assertEquals(
      listOf("Anita's task"),
      repository.tasksForOwner("anita").first().map { it.descriptionTitle },
    )
  }

  // ---------------------------------------------------------------- leaving a job

  private suspend fun takenJob(status: TaskStatus = TaskStatus.ACCEPTED): Int {
    val id = database.taskDao().insertTask(draft("Leak").copy(status = status, acceptedByHelperId = "h1")).toInt()
    database.chatDao().insertMessage(ChatMessageEntity(taskId = id, senderId = "worker", text = "On my way"))
    return id
  }

  private suspend fun messages(id: Int) = database.chatDao().getMessagesForTask(id).first()

  @Test
  fun `a helper giving up a job opens it to others and the customer is told`() = runBlocking {
    val id = takenJob()

    repository.releaseByHelper(id, "h1")

    val task = database.taskDao().findById(id)!!
    assertEquals(TaskStatus.SUBMITTED, task.status)
    assertNull(task.acceptedByHelperId)
    assertTrue(task.helperLeft())
    assertTrue("h1" in task.declinedHelperIds())
    // The next helper must not read a conversation with somebody else.
    assertTrue(messages(id).isEmpty())
  }

  @Test
  fun `a helper cannot give up a job someone else holds`() = runBlocking {
    val id = takenJob()

    repository.releaseByHelper(id, "h2")

    val task = database.taskDao().findById(id)!!
    assertEquals(TaskStatus.ACCEPTED, task.status)
    assertEquals("h1", task.acceptedByHelperId)
    assertEquals(1, messages(id).size)
  }

  @Test
  fun `the customer can replace a helper who never came`() = runBlocking {
    val id = takenJob(TaskStatus.IN_PROGRESS)

    repository.replaceHelper(id)

    val task = database.taskDao().findById(id)!!
    assertEquals(TaskStatus.SUBMITTED, task.status)
    assertNull(task.acceptedByHelperId)
    assertTrue(task.wasReplaced("h1"))
    assertFalse("the helper did not leave, they were replaced", task.helperLeft())
  }

  @Test
  fun `a finished job is not reopened by a late tap`() = runBlocking {
    val id = takenJob(TaskStatus.COMPLETED)

    repository.replaceHelper(id)
    repository.releaseByHelper(id, "h1")

    assertEquals(TaskStatus.COMPLETED, database.taskDao().findById(id)!!.status)
    assertEquals(1, messages(id).size)
  }

  // ---------------------------------------------------------------- offers

  private suspend fun openJob(): Int = database.taskDao().insertTask(draft("Leak").copy(status = TaskStatus.SUBMITTED)).toInt()

  private suspend fun offerIds(id: Int) = repository.offersFor(id).first().map { it.helperId }

  private suspend fun current(id: Int) = database.taskDao().findById(id)!!

  @Test
  fun `offering to help does not take the job`() = runBlocking {
    val id = openJob()

    repository.offerToHelp(id, "h1")
    repository.offerToHelp(id, "h1")
    repository.offerToHelp(id, "h2")

    assertEquals(setOf("h1", "h2"), offerIds(id).toSet())
    assertEquals(mapOf(id to 2), repository.offerCounts.first())
    assertEquals(TaskStatus.SUBMITTED, current(id).status)
    assertNull(current(id).acceptedByHelperId)
  }

  @Test
  fun `the job goes to the helper the customer chooses, once`() = runBlocking {
    val id = openJob()
    repository.offerToHelp(id, "h1")
    repository.offerToHelp(id, "h2")

    assertTrue(repository.chooseHelper(id, "h2"))
    assertFalse("it was already given away", repository.chooseHelper(id, "h1"))

    assertEquals(TaskStatus.ACCEPTED, current(id).status)
    assertEquals("h2", current(id).acceptedByHelperId)
  }

  @Test
  fun `a helper who did not offer, or took it back, cannot be given the job`() = runBlocking {
    val id = openJob()
    repository.offerToHelp(id, "h1")
    repository.withdrawOffer(id, "h1")

    assertFalse(repository.chooseHelper(id, "h1"))
    assertFalse(repository.chooseHelper(id, "stranger"))
    assertEquals(TaskStatus.SUBMITTED, current(id).status)
  }

  @Test
  fun `when the chosen helper drops out the others are still there to choose`() = runBlocking {
    val id = openJob()
    repository.offerToHelp(id, "h1")
    repository.offerToHelp(id, "h2")
    repository.chooseHelper(id, "h1")

    repository.replaceHelper(id)

    assertEquals(listOf("h2"), offerIds(id))
    repository.offerToHelp(id, "h1")
    assertEquals("a replaced helper cannot ask again", listOf("h2"), offerIds(id))
    assertTrue(repository.chooseHelper(id, "h2"))
  }

  @Test
  fun `saying not for me takes an offer back, and offering takes a no back`() = runBlocking {
    val id = openJob()
    repository.offerToHelp(id, "h1")

    repository.declineJob(id, "h1")
    assertTrue(offerIds(id).isEmpty())
    assertTrue("h1" in current(id).declinedHelperIds())

    repository.offerToHelp(id, "h1")
    assertEquals(listOf("h1"), offerIds(id))
    assertFalse("h1" in current(id).declinedHelperIds())
  }

  @Test
  fun `deleting a task deletes its offers`() = runBlocking {
    val id = openJob()
    repository.offerToHelp(id, "h1")

    repository.deleteTask(id)

    // Asked of the table itself: the count leaves out offers whose task is gone.
    assertNull(database.jobOfferDao().find(id, "h1"))
  }

  @Test
  fun `nobody can offer to do their own job`() = runBlocking {
    val id = openJob()

    repository.offerToHelp(id, owner)

    assertNull(database.jobOfferDao().find(id, owner))
  }

  /** 1.0.55 let it be made, so such a row can be on a phone already. */
  @Test
  fun `an offer already made on one's own job is neither shown nor accepted`() = runBlocking {
    val id = openJob()
    database.jobOfferDao().insert(JobOfferEntity(id, owner))

    assertTrue(offerIds(id).isEmpty())
    assertTrue(repository.offerCounts.first().isEmpty())
    assertFalse(repository.chooseHelper(id, owner))
    assertEquals(TaskStatus.SUBMITTED, current(id).status)

    repository.offerToHelp(id, "h1")
    assertEquals(listOf("h1"), offerIds(id))
    assertEquals(mapOf(id to 1), repository.offerCounts.first())
    assertTrue(repository.chooseHelper(id, "h1"))
  }

  @Test
  fun `stars given to oneself do not count`() = runBlocking {
    val done = draft("Leak").copy(status = TaskStatus.COMPLETED, confirmedAt = 1L)
    database.taskDao().insertTask(done.copy(acceptedByHelperId = owner, rating = 5))
    database.taskDao().insertTask(done.copy(ownerId = "bharat", acceptedByHelperId = owner, rating = 3))

    assertEquals(listOf(3), repository.ratingsFor(owner).first())
  }
}
