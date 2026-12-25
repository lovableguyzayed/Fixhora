package com.example.data.repository

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.room.AppDatabase
import com.example.data.room.ReportReason
import com.example.data.room.ReportedMessage
import com.example.data.room.TaskEntity
import com.example.data.room.TaskStatus
import com.example.data.room.helperLeft
import com.example.data.room.reportedMessages
import com.example.data.room.wasReplaced
import com.example.data.seed.DemoDataSeeder
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A block has to hold everywhere, and undoing it has to bring back what it hid. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class SafetyRepositoryTest {

  private lateinit var database: AppDatabase
  private lateinit var tasks: TaskRepository
  private lateinit var chat: ChatRepository
  private lateinit var safety: SafetyRepository

  @Before
  fun setUp() {
    val context: Context = ApplicationProvider.getApplicationContext()
    database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
    tasks = TaskRepository(database)
    chat = ChatRepository(database.chatDao())
    safety = SafetyRepository(database, tasks)
  }

  @After
  fun tearDown() {
    database.close()
  }

  private suspend fun job(
    owner: String = CUSTOMER,
    status: TaskStatus = TaskStatus.SUBMITTED,
    helper: String? = null,
  ): Int =
    database
      .taskDao()
      .insertTask(
        TaskEntity(
          status = status,
          ownerId = owner,
          acceptedByHelperId = helper,
          categoryId = "repairs",
          locationQuery = "Noida",
          useCurrentLocation = false,
          selectedDistance = 5,
          descriptionTitle = "Fix the tap",
          descriptionDetails = "",
          minBudget = "",
          maxBudget = "",
          photoUris = "",
        )
      )
      .toInt()

  private suspend fun row(id: Int) = database.taskDao().findById(id)!!

  private suspend fun offers(id: Int) = tasks.offersFor(id).first().map { it.helperId }

  private suspend fun block(by: String, whom: String, taskId: Int = 0) =
    safety.submit(by, whom, taskId, reason = null, details = "", block = true)

  @Test
  fun `a blocked helper's offers disappear, and come back when they are unblocked`() = runBlocking {
    val id = job()
    tasks.offerToHelp(id, HELPER, 500)
    tasks.offerToHelp(id, "other", 500)

    block(CUSTOMER, HELPER, id)
    assertEquals(listOf("other"), offers(id))
    assertEquals(mapOf(id to 1), tasks.offerCounts.first())
    assertFalse("a stale screen must not be able to choose them", tasks.chooseHelper(id, HELPER, 500))

    safety.unblock(CUSTOMER, HELPER)
    assertEquals(setOf(HELPER, "other"), offers(id).toSet())
    assertTrue(tasks.chooseHelper(id, HELPER, 500))
  }

  @Test
  fun `it holds both ways, whoever made it`() = runBlocking {
    val id = job()
    block(HELPER, CUSTOMER, id)

    tasks.offerToHelp(id, HELPER, 500)

    assertTrue(offers(id).isEmpty())
    assertEquals(setOf(CUSTOMER), safety.apartFrom(HELPER).first())
    assertEquals(setOf(HELPER), safety.apartFrom(CUSTOMER).first())
    // Only the one who made it can see and undo it.
    assertTrue(safety.blocksBy(CUSTOMER).first().isEmpty())
    safety.unblock(CUSTOMER, HELPER)
    assertEquals(setOf(CUSTOMER), safety.apartFrom(HELPER).first())
  }

  @Test
  fun `blocking the helper who has the job takes them off it, and nobody else`() = runBlocking {
    val going = job(status = TaskStatus.ACCEPTED, helper = HELPER)
    val done = job(status = TaskStatus.COMPLETED, helper = HELPER)
    val withOther = job(status = TaskStatus.IN_PROGRESS, helper = "other")
    val forOther = job(owner = "someone", status = TaskStatus.ACCEPTED, helper = HELPER)

    block(CUSTOMER, HELPER, going)

    assertEquals(TaskStatus.SUBMITTED, row(going).status)
    assertNull(row(going).acceptedByHelperId)
    assertTrue(row(going).wasReplaced(HELPER))
    assertEquals(TaskStatus.COMPLETED, row(done).status)
    assertEquals("other", row(withOther).acceptedByHelperId)
    assertEquals(HELPER, row(forOther).acceptedByHelperId)
  }

  @Test
  fun `a helper who blocks their customer gives the job up, and the customer is told`() = runBlocking {
    val id = job(status = TaskStatus.IN_PROGRESS, helper = HELPER)

    block(HELPER, CUSTOMER, id)

    assertEquals(TaskStatus.SUBMITTED, row(id).status)
    assertTrue(row(id).helperLeft())
  }

  @Test
  fun `a report keeps the conversation that blocking removes`() = runBlocking {
    val id = job(status = TaskStatus.ACCEPTED, helper = HELPER)
    chat.sendMessage(id, ChatRepository.SENDER_CUSTOMER, "When will you come?")
    chat.sendMessage(id, ChatRepository.SENDER_WORKER, "Send 500 first\nor I will not")

    safety.submit(CUSTOMER, HELPER, id, ReportReason.MONEY, "  He wanted money first  ", block = true)

    assertTrue("the next helper must not read it", chat.getMessagesForTask(id).first().isEmpty())
    val report = safety.reportsBy(CUSTOMER).first().single()
    assertEquals(HELPER, report.reportedId)
    assertEquals("Fix the tap", report.taskTitle)
    assertEquals(ReportReason.MONEY, ReportReason.fromStorage(report.reason))
    assertEquals("He wanted money first", report.details)
    assertEquals(
      listOf(
        ReportedMessage(ChatRepository.SENDER_CUSTOMER, "When will you come?"),
        ReportedMessage(ChatRepository.SENDER_WORKER, "Send 500 first or I will not"),
      ),
      report.reportedMessages(),
    )
  }

  @Test
  fun `a report on a helper who only offered does not blame them for the thread`() = runBlocking {
    val id = job()
    tasks.offerToHelp(id, HELPER, 500)
    chat.sendMessage(id, ChatRepository.SENDER_WORKER, "Asked by some other helper")

    safety.submit(CUSTOMER, HELPER, id, ReportReason.FAKE, "", block = false)

    assertTrue(safety.reportsBy(CUSTOMER).first().single().reportedMessages().isEmpty())
    assertEquals("a report alone blocks nobody", listOf(HELPER), offers(id))
  }

  @Test
  fun `a report is seen and deleted only by the one who made it`() = runBlocking {
    val id = job()
    safety.submit(CUSTOMER, HELPER, id, ReportReason.RUDE, "", block = false)
    val report = safety.reportsBy(CUSTOMER).first().single()

    assertTrue(safety.reportsBy(HELPER).first().isEmpty())
    safety.deleteReport(report.id, HELPER)
    assertEquals(1, safety.reportsBy(CUSTOMER).first().size)
    safety.deleteReport(report.id, CUSTOMER)
    assertTrue(safety.reportsBy(CUSTOMER).first().isEmpty())
  }

  @Test
  fun `guests, sample jobs and oneself cannot be blocked`() = runBlocking {
    block(HELPER, TaskEntity.GUEST_OWNER_ID)
    block(HELPER, DemoDataSeeder.DEMO_OWNER_ID)
    block(HELPER, HELPER)

    assertTrue(safety.apartFrom(HELPER).first().isEmpty())
  }

  @Test
  fun `whom a guest blocked stays blocked when their tasks move to an account`() = runBlocking {
    val guest = TaskEntity.GUEST_OWNER_ID
    val id = job(owner = guest)
    tasks.offerToHelp(id, HELPER, 500)
    tasks.offerToHelp(id, "other", 500)
    block(guest, HELPER, id)
    block(CUSTOMER, "own block")

    tasks.claimGuestTasks(listOf(id), CUSTOMER)
    assertEquals(listOf("other"), offers(id))
    assertEquals(setOf(HELPER, "own block"), safety.blocksBy(CUSTOMER).first().map { it.blockedId }.toSet())

    tasks.returnToGuest(listOf(id), CUSTOMER)
    assertEquals(listOf("own block"), safety.blocksBy(CUSTOMER).first().map { it.blockedId })
    assertEquals(listOf(HELPER), safety.blocksBy(guest).first().map { it.blockedId })
    assertEquals(listOf("other"), offers(id))
  }

  @Test
  fun `a helper the guest blocked or replaced cannot get the address by calling the task theirs`() = runBlocking {
    val guest = TaskEntity.GUEST_OWNER_ID
    val replacedOn = job(owner = guest, status = TaskStatus.ACCEPTED, helper = HELPER)
    val untouched = job(owner = guest)
    tasks.replaceHelper(replacedOn)

    assertEquals(listOf(untouched), tasks.guestTasksFor(HELPER).first().map { it.id })
    tasks.claimGuestTasks(listOf(replacedOn), HELPER)
    assertEquals(guest, row(replacedOn).ownerId)

    block(guest, HELPER, untouched)
    assertTrue(tasks.guestTasksFor(HELPER).first().isEmpty())
    tasks.claimGuestTasks(listOf(untouched), HELPER)
    assertEquals(guest, row(untouched).ownerId)
  }

  private companion object {
    const val CUSTOMER = "anita"
    const val HELPER = "ramesh"
  }
}
