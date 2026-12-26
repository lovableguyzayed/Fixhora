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
import com.example.data.room.UserEntity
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

    repository.offerToHelp(id, "h1", 500)
    repository.offerToHelp(id, "h1", 500)
    repository.offerToHelp(id, "h2", 500)

    assertEquals(setOf("h1", "h2"), offerIds(id).toSet())
    assertEquals(mapOf(id to 2), repository.offerCounts.first())
    assertEquals(TaskStatus.SUBMITTED, current(id).status)
    assertNull(current(id).acceptedByHelperId)
  }

  @Test
  fun `the job goes to the helper the customer chooses, once`() = runBlocking {
    val id = openJob()
    repository.offerToHelp(id, "h1", 500)
    repository.offerToHelp(id, "h2", 500)

    assertTrue(repository.chooseHelper(id, "h2", 500))
    assertFalse("it was already given away", repository.chooseHelper(id, "h1", 500))

    assertEquals(TaskStatus.ACCEPTED, current(id).status)
    assertEquals("h2", current(id).acceptedByHelperId)
  }

  @Test
  fun `a helper who did not offer, or took it back, cannot be given the job`() = runBlocking {
    val id = openJob()
    repository.offerToHelp(id, "h1", 500)
    repository.withdrawOffer(id, "h1")

    assertFalse(repository.chooseHelper(id, "h1", 500))
    assertFalse(repository.chooseHelper(id, "stranger", 500))
    assertEquals(TaskStatus.SUBMITTED, current(id).status)
  }

  @Test
  fun `when the chosen helper drops out the others are still there to choose`() = runBlocking {
    val id = openJob()
    repository.offerToHelp(id, "h1", 500)
    repository.offerToHelp(id, "h2", 500)
    repository.chooseHelper(id, "h1", 500)

    repository.replaceHelper(id)

    assertEquals(listOf("h2"), offerIds(id))
    repository.offerToHelp(id, "h1", 500)
    assertEquals("a replaced helper cannot ask again", listOf("h2"), offerIds(id))
    assertTrue(repository.chooseHelper(id, "h2", 500))
  }

  @Test
  fun `saying not for me takes an offer back, and offering takes a no back`() = runBlocking {
    val id = openJob()
    repository.offerToHelp(id, "h1", 500)

    repository.declineJob(id, "h1")
    assertTrue(offerIds(id).isEmpty())
    assertTrue("h1" in current(id).declinedHelperIds())

    repository.offerToHelp(id, "h1", 500)
    assertEquals(listOf("h1"), offerIds(id))
    assertFalse("h1" in current(id).declinedHelperIds())
  }

  @Test
  fun `deleting a task deletes its offers`() = runBlocking {
    val id = openJob()
    repository.offerToHelp(id, "h1", 500)

    repository.deleteTask(id)

    // Asked of the table itself: the count leaves out offers whose task is gone.
    assertNull(database.jobOfferDao().find(id, "h1"))
  }

  @Test
  fun `nobody can offer to do their own job`() = runBlocking {
    val id = openJob()

    repository.offerToHelp(id, owner, 500)

    assertNull(database.jobOfferDao().find(id, owner))
  }

  /** 1.0.55 let it be made, so such a row can be on a phone already. */
  @Test
  fun `an offer already made on one's own job is neither shown nor accepted`() = runBlocking {
    val id = openJob()
    database.jobOfferDao().insert(JobOfferEntity(id, owner))

    assertTrue(offerIds(id).isEmpty())
    assertTrue(repository.offerCounts.first().isEmpty())
    assertFalse(repository.chooseHelper(id, owner, null))
    assertEquals(TaskStatus.SUBMITTED, current(id).status)

    repository.offerToHelp(id, "h1", 500)
    assertEquals(listOf("h1"), offerIds(id))
    assertEquals(mapOf(id to 1), repository.offerCounts.first())
    assertTrue(repository.chooseHelper(id, "h1", 500))
  }

  @Test
  fun `stars given to oneself do not count`() = runBlocking {
    val done = draft("Leak").copy(status = TaskStatus.COMPLETED, confirmedAt = 1L)
    database.taskDao().insertTask(done.copy(acceptedByHelperId = owner, rating = 5))
    database.taskDao().insertTask(done.copy(ownerId = "bharat", acceptedByHelperId = owner, rating = 3))

    assertEquals(listOf(3), repository.ratingsFor(owner).first())
  }

  // ---------------------------------------------------------------- tasks posted as a guest

  private suspend fun insertGuestTask(title: String, status: TaskStatus = TaskStatus.SUBMITTED, helperId: String? = null): Int =
    database
      .taskDao()
      .insertTask(draft(title, TaskEntity.GUEST_OWNER_ID).copy(status = status, acceptedByHelperId = helperId))
      .toInt()

  @Test
  fun `a guest task moves into the account with its thread and offers, and back again`() = runBlocking {
    val id = insertGuestTask("Leak", TaskStatus.ACCEPTED, helperId = "h1")
    val before = current(id)
    database.jobOfferDao().insert(JobOfferEntity(id, "h2"))
    database.chatDao().insertMessage(ChatMessageEntity(taskId = id, senderId = "worker", text = "On my way"))

    repository.claimGuestTasks(listOf(id), owner)

    assertEquals("only the owner may change", before.copy(ownerId = owner), current(id))
    assertEquals(1, messages(id).size)
    assertEquals(listOf("h2"), offerIds(id))

    repository.returnToGuest(listOf(id), owner)
    assertEquals(before, current(id))
  }

  /** Builds before offers let a guest take jobs, so "guest" can be on both sides of one row. */
  @Test
  fun `a task a guest helper took can be put back too`() = runBlocking {
    val id = insertGuestTask("Leak", TaskStatus.COMPLETED, helperId = TaskEntity.GUEST_OWNER_ID)

    repository.claimGuestTasks(listOf(id), owner)
    assertEquals(owner, current(id).ownerId)

    repository.returnToGuest(listOf(id), owner)
    assertEquals(TaskEntity.GUEST_OWNER_ID, current(id).ownerId)
  }

  @Test
  fun `moving guest tasks never touches anybody else's`() = runBlocking {
    val guest = insertGuestTask("Leak")
    val bharats = database.taskDao().insertTask(draft("Paint", "bharat").copy(status = TaskStatus.SUBMITTED)).toInt()

    repository.claimGuestTasks(listOf(guest, bharats), owner)
    assertEquals("bharat", current(bharats).ownerId)

    repository.returnToGuest(listOf(guest, bharats), owner)
    assertEquals("bharat", current(bharats).ownerId)
  }

  @Test
  fun `a guest job this account took as a helper is not theirs to claim`() = runBlocking {
    val taken = insertGuestTask("Leak", TaskStatus.ACCEPTED, helperId = owner)
    val free = insertGuestTask("Paint")

    assertEquals(listOf(free), repository.guestTasksFor(owner).first().map { it.id })

    repository.claimGuestTasks(listOf(taken), owner)
    assertEquals(TaskEntity.GUEST_OWNER_ID, current(taken).ownerId)
  }

  @Test
  fun `an unfinished guest form comes along only if there is none to hide`() = runBlocking {
    val guestDraft = insertGuestTask("Guest form", TaskStatus.DRAFT)
    assertEquals(guestDraft, repository.guestDraftFor(owner))

    repository.saveDraft(draft("My own form"))
    assertNull(repository.guestDraftFor(owner))
    repository.claimGuestTasks(listOf(guestDraft), owner)

    assertEquals("My own form", repository.getDraftTask(owner)?.descriptionTitle)
    assertEquals("Guest form", repository.getDraftTask(TaskEntity.GUEST_OWNER_ID)?.descriptionTitle)
  }

  // ---------------------------------------------------------------- changing and posting again

  private suspend fun posted(task: TaskEntity): TaskEntity {
    val id = database.taskDao().insertTask(task).toInt()
    return database.taskDao().findById(id)!!
  }

  private fun open(title: String) = draft(title).copy(status = TaskStatus.SUBMITTED, createdAt = 1_000)

  @Test
  fun `changing the money takes back the offers and keeps the rest of the task`() = runBlocking {
    val task = posted(open("Leak").copy(maxBudget = "500", declinedBy = "ravi"))
    repository.offerToHelp(task.id, "suresh", 500)

    assertTrue(repository.editTask(task.id, owner, open("Leak").copy(maxBudget = "800", createdAt = 9_000)))

    val changed = database.taskDao().findById(task.id)!!
    assertEquals(task.copy(maxBudget = "800"), changed)
    assertTrue(repository.offersFor(task.id).first().isEmpty())
  }

  @Test
  fun `adding a landmark or a photo keeps the offers`() = runBlocking {
    val task = posted(open("Leak"))
    repository.offerToHelp(task.id, "suresh", 500)

    assertTrue(repository.editTask(task.id, owner, open("Leak").copy(landmark = "Near the temple", photoUris = "file:///a.jpg")))

    assertEquals("Near the temple", database.taskDao().findById(task.id)!!.landmark)
    assertEquals(listOf("suresh"), repository.offersFor(task.id).first().map { it.helperId })
  }

  @Test
  fun `a task somebody is coming for, or somebody else's, is not changed`() = runBlocking {
    val taken = posted(open("Leak").copy(status = TaskStatus.ACCEPTED, acceptedByHelperId = "suresh"))
    val foreign = posted(open("Fan").copy(ownerId = "meena"))
    repository.offerToHelp(foreign.id, "suresh", 500)

    assertFalse(repository.editTask(taken.id, owner, open("Changed")))
    assertFalse(repository.editTask(foreign.id, owner, open("Changed")))
    assertFalse(repository.editTask(9_999, owner, open("Changed")))

    assertEquals(taken, database.taskDao().findById(taken.id))
    assertEquals(foreign, database.taskDao().findById(foreign.id))
    assertEquals(1, repository.offersFor(foreign.id).first().size)
  }

  @Test
  fun `posting again leaves the old task and the unfinished form alone`() = runBlocking {
    val old = posted(open("Leak").copy(status = TaskStatus.CANCELLED))
    repository.saveDraft(draft("Half written"))

    repository.postAgain(open("Leak"))

    assertEquals(old, database.taskDao().findById(old.id))
    assertEquals("Half written", repository.getDraftTask(owner)!!.descriptionTitle)
    assertEquals(listOf(TaskStatus.SUBMITTED, TaskStatus.CANCELLED), allRows().map { it.status })
  }

  // ---------------------------------------------------------------- price and earnings

  /** A job [helperId] was chosen for at 500. */
  private suspend fun agreedJob(helperId: String = "h1"): Int {
    val id = openJob()
    repository.offerToHelp(id, helperId, 500)
    assertTrue(repository.chooseHelper(id, helperId, 500))
    return id
  }

  private suspend fun finish(id: Int) {
    repository.updateTaskStatus(current(id), TaskStatus.IN_PROGRESS)
    repository.updateTaskStatus(current(id), TaskStatus.COMPLETED)
  }

  private suspend fun paidTo(helperId: String) = repository.earningsOf(helperId).first().map { it.taskId to it.amount }

  @Test
  fun `the price of the chosen helper is the agreed one`() = runBlocking {
    val id = openJob()
    repository.offerToHelp(id, "h1", 500)
    repository.offerToHelp(id, "h2", 700)

    assertTrue(repository.chooseHelper(id, "h2", 700))

    assertEquals(700, current(id).agreedPrice)
  }

  @Test
  fun `a price changed after the customer saw it is not agreed to`() = runBlocking {
    val id = openJob()
    repository.offerToHelp(id, "h1", 500)
    repository.offerToHelp(id, "h1", 900)

    assertEquals(listOf(900), repository.offersFor(id).first().map { it.price })
    assertFalse(repository.chooseHelper(id, "h1", 500))
    assertEquals(TaskStatus.SUBMITTED, current(id).status)
    assertTrue(repository.chooseHelper(id, "h1", 900))
  }

  @Test
  fun `an offer needs a price that makes sense`() = runBlocking {
    val id = openJob()

    repository.offerToHelp(id, "h1", 0)
    repository.offerToHelp(id, "h1", 10_000_000)

    assertTrue(offerIds(id).isEmpty())
  }

  @Test
  fun `an offer from before prices can be chosen, and its price agreed later`() = runBlocking {
    val id = openJob()
    database.jobOfferDao().insert(JobOfferEntity(id, "h1"))

    assertTrue(repository.chooseHelper(id, "h1", null))
    assertNull(current(id).agreedPrice)

    assertTrue(repository.proposePrice(id, "h1", 600))
    assertTrue(repository.answerProposal(id, owner, 600, accept = true))
    assertEquals(600, current(id).agreedPrice)
  }

  @Test
  fun `a new price counts only once the customer agrees to it`() = runBlocking {
    val id = agreedJob()

    assertFalse("not their job", repository.proposePrice(id, "h2", 800))
    assertTrue(repository.proposePrice(id, "h1", 800))
    assertEquals(500, current(id).agreedPrice)

    assertFalse("not the customer", repository.answerProposal(id, "h1", 800, accept = true))
    assertFalse("not what they were shown", repository.answerProposal(id, owner, 700, accept = true))
    assertTrue(repository.answerProposal(id, owner, 800, accept = false))
    assertEquals(500 to null, current(id).let { it.agreedPrice to it.proposedPrice })

    repository.proposePrice(id, "h1", 800)
    assertTrue(repository.answerProposal(id, owner, 800, accept = true))
    assertEquals(800 to null, current(id).let { it.agreedPrice to it.proposedPrice })
  }

  @Test
  fun `a helper can take back a new price`() = runBlocking {
    val id = agreedJob()
    repository.proposePrice(id, "h1", 800)

    repository.withdrawProposal(id, "h1")

    assertFalse(repository.answerProposal(id, owner, 800, accept = true))
    assertEquals(500, current(id).agreedPrice)
  }

  @Test
  fun `moving a job on does not undo a price agreed a moment before`() = runBlocking {
    val id = agreedJob()
    val seenByHelper = current(id)
    repository.proposePrice(id, "h1", 800)
    repository.answerProposal(id, owner, 800, accept = true)

    repository.updateTaskStatus(seenByHelper, TaskStatus.IN_PROGRESS)

    assertEquals(TaskStatus.IN_PROGRESS, current(id).status)
    assertEquals(800, current(id).agreedPrice)
  }

  @Test
  fun `the next helper does not inherit the price`() = runBlocking {
    val id = agreedJob()
    repository.proposePrice(id, "h1", 800)

    repository.replaceHelper(id)

    assertNull(current(id).agreedPrice)
    assertNull(current(id).proposedPrice)
  }

  @Test
  fun `only a finished job can be marked as paid, once, and it can be taken back`() = runBlocking {
    val id = agreedJob()
    assertFalse(repository.markPaid(id, "h1"))
    finish(id)
    assertFalse("somebody else's job", repository.markPaid(id, "h2"))

    assertTrue(repository.markPaid(id, "h1"))
    repository.markPaid(id, "h1")
    assertEquals(listOf(id to 500), paidTo("h1"))

    repository.undoPaid(id, "h1")
    assertTrue(paidTo("h1").isEmpty())
  }

  @Test
  fun `deleting a finished task leaves what the helper was paid`() = runBlocking {
    val id = agreedJob()
    finish(id)
    repository.markPaid(id, "h1")

    repository.deleteTask(id)

    assertEquals(listOf(id to 500), paidTo("h1"))
  }

  // ---------------------------------------------------------------- reviews

  @Test
  fun `others read the reviews written for them, latest first, under a first name`() = runBlocking {
    database
      .userDao()
      .insert(
        UserEntity(
          id = owner,
          fullName = " Anita  Rao",
          mobile = "9876500001",
          email = null,
          passwordHash = "hash",
          passwordSalt = "salt",
          preferredLanguage = "en",
          createdAt = 1L,
        )
      )
    val done =
      draft("Leak").copy(status = TaskStatus.COMPLETED, acceptedByHelperId = "h1", rating = 4, reviewShared = true)
    suspend fun add(task: TaskEntity) = database.taskDao().insertTask(task)
    add(done.copy(review = "On time", confirmedAt = 10))
    add(done.copy(ownerId = TaskEntity.GUEST_OWNER_ID, review = "Neat work", rating = 5, confirmedAt = 20))
    add(done.copy(review = "From before", reviewShared = null, confirmedAt = 30))
    add(done.copy(review = null, confirmedAt = 40))
    add(done.copy(ownerId = "h1", review = "I am great", confirmedAt = 50))
    add(done.copy(acceptedByHelperId = "h2", review = "Another helper", confirmedAt = 60))

    val reviews = repository.reviewsFor("h1").first()

    assertEquals(listOf("Neat work" to null, "On time" to "Anita"), reviews.map { it.text to it.firstName })
    assertEquals(listOf(5, 4), reviews.map { it.rating })
    assertEquals("the stars of all but their own count", 4, repository.ratingsFor("h1").first().size)
  }
}
