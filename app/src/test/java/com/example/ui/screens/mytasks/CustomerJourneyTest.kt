package com.example.ui.screens.mytasks

import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.FixhoraApplication
import com.example.R
import com.example.data.repository.AuthResult
import com.example.data.room.TaskEntity
import com.example.data.room.TaskStatus
import com.example.ui.screens.helper.HelperFlowContainer
import com.example.ui.screens.helper.HelperViewModel
import com.example.ui.theme.MyApplicationTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The real screens, tapped through the way a customer and a helper use them.
 *
 * Every earlier test stopped at the view model or below, so nothing noticed that the second task a
 * customer posted showed "Task posted" without being posted, or that a job nobody came for could
 * not be cancelled.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w400dp-h900dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CustomerJourneyTest {

  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val app
    get() = compose.activity.applicationContext as FixhoraApplication

  private enum class Side {
    CUSTOMER,
    HELPER,
  }

  private var side by mutableStateOf(Side.CUSTOMER)

  private fun text(@StringRes id: Int, vararg args: Any) = compose.activity.getString(id, *args)

  @Before
  fun open() {
    // The session outlives one test: its store is shared by the whole process.
    runBlocking { app.sessionManager.signOut() }
    val customer = MyTasksViewModel(app.taskRepository, app.chatRepository, app.sessionManager, app.safetyRepository, app.taskPhotoStore, app.userRepository)
    val helper = HelperViewModel(app.taskRepository, app.chatRepository, app.userRepository, app.sessionManager, app.safetyRepository)
    compose.setContent {
      MyApplicationTheme {
        when (side) {
          Side.CUSTOMER -> CustomerFlowContainer(viewModel = customer, onBackToRoles = {})
          Side.HELPER -> HelperFlowContainer(onBackToRoles = {}, viewModel = helper)
        }
      }
    }
  }

  private fun waitForText(value: String) =
    compose.waitUntil(15_000) { compose.onAllNodesWithText(value).fetchSemanticsNodes().isNotEmpty() }

  private fun tap(value: String) {
    waitForText(value)
    compose.onAllNodesWithText(value).onLast().performClick()
    compose.waitForIdle()
  }

  private fun postTask(@StringRes category: Int, title: String) {
    tap(text(category))
    tap(text(R.string.action_continue))
    waitForText(text(R.string.loc_title))
    compose.onAllNodes(hasSetTextAction()).onFirst().performTextInput("Sector 62, Noida")
    tap(text(R.string.action_continue))
    waitForText(text(R.string.details_title))
    compose.onAllNodes(hasSetTextAction()).onFirst().performTextInput(title)
    tap(text(R.string.action_continue))
    // The bug: for a second task this step was never seen, only its success screen.
    tap(text(R.string.review_post_task))
    waitForText(text(R.string.success_title))
    // It used to say helpers can see it now; no other phone can.
    compose.onNodeWithText(text(R.string.success_body)).assertExists()
  }

  private fun posted() = runBlocking {
    app.taskRepository.tasksForOwner(TaskEntity.GUEST_OWNER_ID).first().map { it.descriptionTitle }
  }

  @Test
  fun `two tasks posted one after the other are both really posted`() {
    postTask(R.string.cat_repairs_title, "Kitchen tap leaks")
    tap(text(R.string.success_view_tasks))
    waitForText("Kitchen tap leaks")
    tap(text(R.string.mytasks_post_a_task))

    postTask(R.string.cat_cleaning_title, "Clean two rooms")
    tap(text(R.string.success_view_tasks))

    waitForText("Clean two rooms")
    compose.onNodeWithText("Kitchen tap leaks").assertIsDisplayed()
    assertEquals(setOf("Kitchen tap leaks", "Clean two rooms"), posted().toSet())
  }

  private fun seedJob(
    status: TaskStatus,
    helperId: String? = null,
    ownerId: String = TaskEntity.GUEST_OWNER_ID,
  ): Int = runBlocking {
    app.database
      .taskDao()
      .insertTask(
        TaskEntity(
          status = status,
          ownerId = ownerId,
          acceptedByHelperId = helperId,
          categoryId = "repairs",
          locationQuery = "H-No 42, Block B, Kavi Nagar, Ghaziabad, Uttar Pradesh 201002, India",
          useCurrentLocation = true,
          latitude = 28.62711,
          longitude = 77.36512,
          selectedDistance = 5,
          descriptionTitle = "Fix the geyser",
          descriptionDetails = "",
          minBudget = "",
          maxBudget = "500",
          photoUris = "",
          addressLine = "Second floor",
          createdAt = System.currentTimeMillis() + 60_000,
        )
      )
      .toInt()
  }

  private fun row(id: Int) = runBlocking { app.taskRepository.observeTask(id).first()!! }

  @Test
  fun `a customer whose helper never came can offer the job to others`() {
    val id = seedJob(TaskStatus.ACCEPTED, helperId = "h1")
    tap(text(R.string.customer_tab_my_tasks))
    tap("Fix the geyser")
    waitForText(text(R.string.mytasks_find_another))
    compose.onNodeWithText(text(R.string.mytasks_cancel_action)).assertExists()

    tap(text(R.string.mytasks_find_another))
    tap(text(R.string.mytasks_replace_confirm))

    compose.waitUntil(15_000) { row(id).status == TaskStatus.SUBMITTED }
    assertNull(row(id).acceptedByHelperId)

    // Neither back button used to leave this screen.
    compose.onNodeWithContentDescription(text(R.string.cd_back_to_my_tasks)).performClick()
    waitForText(text(R.string.mytasks_post_a_task))
    compose.onAllNodesWithText(text(R.string.mytasks_cancel_action)).assertCountEquals(0)
  }

  private fun signInAsHelper(): String = runBlocking {
    val result = app.userRepository.register("Suresh Kumar", "9876500000", null, "password123")
    val id = (result as AuthResult.Success).user.id
    app.sessionManager.signIn(id)
    id
  }

  @Test
  fun `a helper offers, the customer chooses, and only then is the address shown`() {
    val id = seedJob(TaskStatus.SUBMITTED)
    val helperId = signInAsHelper()
    side = Side.HELPER
    tap(text(R.string.nav_tasks))
    waitForText("Fix the geyser")
    compose.onNodeWithText("Kavi Nagar, Ghaziabad, Uttar Pradesh 201002").assertExists()

    compose.onAllNodesWithText(text(R.string.action_offer)).onFirst().performClick()
    // Nothing is sent without a price.
    waitForText(text(R.string.price_offer_title))
    compose.onNodeWithText(text(R.string.price_offer_send)).assertIsNotEnabled()
    compose.onAllNodes(hasSetTextAction()).onLast().performTextInput("600")
    tap(text(R.string.price_offer_send))
    waitForText(text(R.string.worker_offer_sent))
    assertEquals("an offer must not take the job", TaskStatus.SUBMITTED, row(id).status)
    compose.onAllNodesWithText("H-No 42", substring = true).assertCountEquals(0)
    compose.onAllNodesWithText("Second floor", substring = true).assertCountEquals(0)

    // The customer, who posted as a guest on this phone.
    runBlocking { app.sessionManager.signOut() }
    side = Side.CUSTOMER
    tap(text(R.string.customer_tab_my_tasks))
    waitForText(compose.activity.resources.getQuantityString(R.plurals.offers_ready, 1, 1))
    tap("Fix the geyser")
    waitForText("Suresh Kumar")
    waitForText("₹600")
    tap(text(R.string.action_choose_helper))
    waitForText(text(R.string.choose_price, "₹600"))
    tap(text(R.string.choose_confirm))
    compose.waitUntil(15_000) { row(id).status == TaskStatus.ACCEPTED }
    assertEquals(helperId, row(id).acceptedByHelperId)
    assertEquals(600, row(id).agreedPrice)

    runBlocking { app.sessionManager.signIn(helperId) }
    side = Side.HELPER
    tap(text(R.string.nav_tasks))
    waitForText(text(R.string.worker_release_action))
    compose.onAllNodesWithText("H-No 42", substring = true).assertCountEquals(1)

    compose.onNodeWithText(text(R.string.worker_release_action)).performScrollTo().performClick()
    tap(text(R.string.worker_release_confirm))
    compose.waitUntil(15_000) { row(id).status == TaskStatus.SUBMITTED }
    compose.waitUntil(15_000) {
      compose.onAllNodesWithText("H-No 42", substring = true).fetchSemanticsNodes().isEmpty()
    }
  }

  @Test
  fun `a guest is asked to sign in before offering`() {
    // Somebody else's: a guest is not shown what was posted as a guest on this phone.
    seedJob(TaskStatus.SUBMITTED, ownerId = "some-customer")
    side = Side.HELPER
    tap(text(R.string.nav_tasks))
    waitForText("Fix the geyser")

    compose.onAllNodesWithText(text(R.string.action_offer)).onFirst().performClick()

    waitForText(text(R.string.worker_signin_title))
    assertTrue(runBlocking { app.taskRepository.offerCounts.first() }.isEmpty())
  }

  private fun gone(value: String) =
    compose.waitUntil(15_000) { compose.onAllNodesWithText(value).fetchSemanticsNodes().isEmpty() }

  private fun tapReport(name: String) {
    val description = text(R.string.cd_safety_action, name)
    compose.waitUntil(15_000) { compose.onAllNodesWithContentDescription(description).fetchSemanticsNodes().isNotEmpty() }
    compose.onNodeWithContentDescription(description).performClick()
    compose.waitForIdle()
  }

  @Test
  fun `a customer reports and blocks a helper who offered`() {
    val id = seedJob(TaskStatus.SUBMITTED)
    val helperId = signInAsHelper()
    runBlocking {
      app.taskRepository.offerToHelp(id, helperId, 500)
      app.sessionManager.signOut()
    }
    tap(text(R.string.customer_tab_my_tasks))
    tap("Fix the geyser")
    waitForText("Suresh Kumar")

    tapReport("Suresh Kumar")
    // Nothing chosen, nothing to send.
    compose.onAllNodesWithText(text(R.string.safety_submit_report)).onLast().assertIsNotEnabled()
    tap(text(R.string.safety_reason_money))
    tap(text(R.string.safety_block_label, "Suresh Kumar"))
    tap(text(R.string.safety_submit_both))

    waitForText(text(R.string.safety_done_both, "Suresh Kumar"))
    compose.onNodeWithText(text(R.string.safety_done_report_body)).assertExists()
    // Dialled as they are: with +91 in front, neither reaches anybody.
    for ((label, number) in listOf(R.string.safety_call_emergency to "112", R.string.safety_call_fraud to "1930")) {
      compose.onNodeWithText(text(label, number)).performScrollTo().performClick()
      compose.waitForIdle()
      val started = shadowOf(app).nextStartedActivity
      assertEquals(Intent.ACTION_DIAL, started.action)
      assertEquals("tel:$number", started.dataString)
    }
    tap(text(R.string.update_action_ok))
    gone("Suresh Kumar")
    compose.waitUntil(15_000) {
      runBlocking { app.safetyRepository.reportsBy(TaskEntity.GUEST_OWNER_ID).first() }.size == 1
    }

    // And the helper no longer sees the job.
    runBlocking { app.sessionManager.signIn(helperId) }
    side = Side.HELPER
    tap(text(R.string.nav_tasks))
    gone("Fix the geyser")
  }

  @Test
  fun `a helper blocks a customer in the middle of a job and is off it`() {
    val helperId = signInAsHelper()
    val customerId = runBlocking {
      (app.userRepository.register("Anita Rao", "9876500001", null, "password123") as AuthResult.Success).user.id
    }
    val id = seedJob(TaskStatus.ACCEPTED, helperId = helperId, ownerId = customerId)
    side = Side.HELPER
    tap(text(R.string.nav_tasks))
    tap("Fix the geyser")
    waitForText(text(R.string.job_detail_title))

    tapReport("Anita Rao")
    tap(text(R.string.safety_block_label, "Anita Rao"))
    compose.onNodeWithText(text(R.string.safety_block_active_helper)).assertExists()
    tap(text(R.string.safety_submit_block))

    waitForText(text(R.string.safety_done_block, "Anita Rao"))
    tap(text(R.string.update_action_ok))
    compose.waitUntil(15_000) { row(id).status == TaskStatus.SUBMITTED }
    gone("Fix the geyser")
    gone(text(R.string.job_detail_title))
  }

  @Test
  fun `confirming without stars says what is missing, and then works`() {
    val id = seedJob(TaskStatus.COMPLETED, helperId = "h1")
    tap(text(R.string.customer_tab_my_tasks))
    tap("Fix the geyser")
    waitForText(text(R.string.confirm_title))

    compose.onNodeWithText(text(R.string.action_confirm_rate)).performScrollTo().performClick()
    waitForText(text(R.string.confirm_stars_first))
    assertNull(row(id).confirmedAt)

    compose.onNodeWithContentDescription(text(R.string.cd_rate_stars, 4)).performScrollTo().performClick()
    gone(text(R.string.confirm_stars_first))
    compose.onNodeWithText(text(R.string.action_confirm_rate)).performScrollTo().performClick()
    compose.waitUntil(15_000) { row(id).confirmedAt != null }
    assertEquals(4, row(id).rating)
  }

  private fun scrollAndTap(value: String) {
    waitForText(value)
    compose.onNodeWithText(value).performScrollTo().performClick()
    compose.waitForIdle()
  }

  @Test
  fun `a customer changes an open task, and is told that offers will go`() {
    val id = seedJob(TaskStatus.SUBMITTED)
    val helperId = signInAsHelper()
    runBlocking {
      app.sessionManager.signOut()
      app.taskRepository.offerToHelp(id, helperId, 500)
    }
    tap(text(R.string.customer_tab_my_tasks))
    tap("Fix the geyser")
    waitForText("Suresh Kumar")
    scrollAndTap(text(R.string.edit_task_action))
    waitForText(text(R.string.edit_review_title))

    // The second card holds the title.
    compose.onAllNodesWithText(text(R.string.action_edit))[1].performScrollTo().performClick()
    waitForText(text(R.string.details_title))
    compose.onAllNodes(hasSetTextAction()).onFirst().performTextReplacement("Fix the heater")
    tap(text(R.string.action_continue))
    waitForText(text(R.string.edit_review_title))
    assertEquals("nothing is written before saving", "Fix the geyser", row(id).descriptionTitle)

    tap(text(R.string.edit_save))
    waitForText(text(R.string.edit_offers_title))
    assertEquals("Fix the geyser", row(id).descriptionTitle)
    tap(text(R.string.edit_save))

    compose.waitUntil(15_000) { row(id).descriptionTitle == "Fix the heater" }
    // Back on the task, with nobody left to choose from.
    waitForText(text(R.string.mytasks_cancel_action))
    gone("Suresh Kumar")
    assertEquals(listOf("Fix the heater"), posted())
  }

  @Test
  fun `a cancelled task can be posted again`() {
    val id = seedJob(TaskStatus.CANCELLED)
    tap(text(R.string.customer_tab_my_tasks))
    tap("Fix the geyser")
    scrollAndTap(text(R.string.post_again_action))
    waitForText(text(R.string.review_title))
    tap(text(R.string.review_post_task))
    waitForText(text(R.string.success_title))
    tap(text(R.string.success_view_tasks))

    waitForText(text(R.string.mytasks_post_a_task))
    assertEquals(listOf("Fix the geyser", "Fix the geyser"), posted())
    assertEquals(TaskStatus.CANCELLED, row(id).status)
  }

  @Test
  fun `a task somebody is coming for cannot be changed`() {
    seedJob(TaskStatus.ACCEPTED, helperId = "h1")
    tap(text(R.string.customer_tab_my_tasks))
    tap("Fix the geyser")
    waitForText(text(R.string.mytasks_find_another))
    compose.onAllNodesWithText(text(R.string.edit_task_action)).assertCountEquals(0)
    compose.onAllNodesWithText(text(R.string.post_again_action)).assertCountEquals(0)
  }

  @Test
  fun `a new price waits for the customer, and the money counts once it is received`() {
    val id = seedJob(TaskStatus.SUBMITTED)
    val helperId = signInAsHelper()
    runBlocking {
      app.taskRepository.offerToHelp(id, helperId, 600)
      app.taskRepository.chooseHelper(id, helperId, 600)
    }
    side = Side.HELPER
    tap(text(R.string.nav_tasks))
    tap("Fix the geyser")
    waitForText(text(R.string.job_detail_title))
    scrollAndTap(text(R.string.price_change_action))
    waitForText(text(R.string.price_change_title))
    compose.onAllNodes(hasSetTextAction()).onLast().performTextReplacement("800")
    tap(text(R.string.price_change_send))
    waitForText(text(R.string.price_waiting, "₹800"))
    assertEquals(600, row(id).agreedPrice)

    runBlocking { app.sessionManager.signOut() }
    side = Side.CUSTOMER
    tap(text(R.string.customer_tab_my_tasks))
    waitForText(text(R.string.status_price_asked))
    tap("Fix the geyser")
    tap(text(R.string.price_asked_accept, "₹800"))
    compose.waitUntil(15_000) { row(id).agreedPrice == 800 }
    gone(text(R.string.price_asked_title, "₹800"))

    runBlocking {
      app.taskRepository.updateTaskStatus(row(id), TaskStatus.COMPLETED)
      app.sessionManager.signIn(helperId)
    }
    side = Side.HELPER
    tap(text(R.string.nav_tasks))
    tap("Fix the geyser")
    waitForText(text(R.string.job_detail_title))
    scrollAndTap(text(R.string.paid_action, "₹800"))
    waitForText(text(R.string.paid_note))
    assertEquals(listOf(800), runBlocking { app.taskRepository.earningsOf(helperId).first() }.map { it.amount })
  }

  @Test
  fun `what one customer writes about a helper is read by the next, and by the helper`() {
    val helperId = signInAsHelper()
    val customerId = runBlocking {
      val id = (app.userRepository.register("Anita Rao", "9876500001", null, "password123") as AuthResult.Success).user.id
      app.sessionManager.signIn(id)
      id
    }
    val done = seedJob(TaskStatus.COMPLETED, helperId = helperId, ownerId = customerId)
    tap(text(R.string.customer_tab_my_tasks))
    tap("Fix the geyser")
    // Said before anything is written.
    waitForText(text(R.string.confirm_body, "Suresh Kumar"))
    compose.onNodeWithContentDescription(text(R.string.cd_rate_stars, 4)).performScrollTo().performClick()
    compose.onNode(hasSetTextAction() and hasText(text(R.string.review_hint))).performScrollTo().performTextInput("Came on time")
    scrollAndTap(text(R.string.action_confirm_rate))
    compose.waitUntil(15_000) { row(done).confirmedAt != null }
    assertEquals(true, row(done).reviewShared)
    compose.onNodeWithContentDescription(text(R.string.cd_back_to_my_tasks)).performClick()

    // The next customer, a guest on this phone.
    val open = seedJob(TaskStatus.SUBMITTED)
    runBlocking {
      app.taskRepository.offerToHelp(open, helperId, 600)
      app.sessionManager.signOut()
    }
    waitForText(compose.activity.resources.getQuantityString(R.plurals.offers_ready, 1, 1))
    tap("Fix the geyser")
    waitForText("“Came on time”")
    scrollAndTap(text(R.string.reviews_see_all, 1))
    waitForText(text(R.string.reviews_title))
    compose.onNodeWithText("“Came on time”").assertIsDisplayed()
    compose.onNodeWithText("Anita", substring = true).assertExists()
    compose.onAllNodesWithText("Rao", substring = true).assertCountEquals(0)
    compose.onNodeWithContentDescription(text(R.string.cd_back)).performClick()
    waitForText(text(R.string.action_choose_helper))

    runBlocking {
      app.taskRepository.deleteTask(open)
      app.sessionManager.signIn(helperId)
    }
    side = Side.HELPER
    tap(text(R.string.nav_tasks))
    waitForText(text(R.string.worker_rated, 4))
    compose.onNodeWithText("“Came on time”").assertExists()
  }
}
