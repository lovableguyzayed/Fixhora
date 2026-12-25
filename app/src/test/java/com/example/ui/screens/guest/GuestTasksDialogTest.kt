package com.example.ui.screens.guest

import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.FixhoraApplication
import com.example.R
import com.example.data.repository.AuthResult
import com.example.data.room.TaskEntity
import com.example.data.room.TaskStatus
import com.example.ui.theme.MyApplicationTheme
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The question asked after signing in, on the real screens, database and stored answers. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w400dp-h900dp-xhdpi")
class GuestTasksDialogTest {

  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val app
    get() = compose.activity.applicationContext as FixhoraApplication

  private lateinit var viewModel: GuestTasksViewModel

  private fun text(@StringRes id: Int) = compose.activity.getString(id)

  private fun question(count: Int) = compose.activity.resources.getQuantityString(R.plurals.guest_tasks_title, count, count)

  private fun moved(count: Int) = compose.activity.resources.getQuantityString(R.plurals.guest_tasks_moved, count, count)

  @Before
  fun signOut() {
    // The session outlives one test: its store is shared by the whole process.
    runBlocking { app.sessionManager.signOut() }
    viewModel = newViewModel()
  }

  @After
  fun leaveSignedOut() {
    runBlocking { app.sessionManager.signOut() }
  }

  private fun newViewModel() = GuestTasksViewModel(app.taskRepository, app.sessionManager)

  private fun show() = compose.setContent { MyApplicationTheme { GuestTasksDialog(viewModel) } }

  private fun signIn(): String = runBlocking {
    val result = app.userRepository.register("Anita Rao", "9876500001", null, "password123")
    (result as AuthResult.Success).user.id.also { app.sessionManager.signIn(it) }
  }

  private fun postAsGuest(title: String): Int = runBlocking {
    app.database
      .taskDao()
      .insertTask(
        TaskEntity(
          status = TaskStatus.SUBMITTED,
          ownerId = TaskEntity.GUEST_OWNER_ID,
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
      )
      .toInt()
  }

  private fun titlesOf(ownerId: String) = runBlocking {
    app.taskRepository.tasksForOwner(ownerId).first().map { it.descriptionTitle }.toSet()
  }

  private fun waitForText(value: String) =
    compose.waitUntil(15_000) { compose.onAllNodesWithText(value).fetchSemanticsNodes().isNotEmpty() }

  private fun waitUntilGone(value: String) =
    compose.waitUntil(15_000) { compose.onAllNodesWithText(value).fetchSemanticsNodes().isEmpty() }

  /**
   * What is asked when the screen is opened afresh, as after a new sign-in, or null if nothing is.
   * The view model works on the main thread, which only moves when the test rule is told to let it:
   * without `waitForIdle` every answer would be "nothing".
   */
  private fun nextPrompt(): GuestTasksPrompt? {
    val fresh = newViewModel()
    val latest = AtomicReference<GuestTasksPrompt?>(null)
    val watching = CoroutineScope(Dispatchers.Default).launch { fresh.prompt.collect { latest.set(it) } }
    try {
      compose.waitUntil(3_000) {
        compose.waitForIdle()
        latest.get() != null
      }
    } catch (e: ComposeTimeoutException) {
      // Nothing to ask.
    } finally {
      watching.cancel()
    }
    return latest.get()
  }

  @Test
  fun `yes moves the tasks into the account, and putting them back undoes it`() {
    postAsGuest("Tap leaks")
    postAsGuest("Paint a wall")
    val me = signIn()
    show()
    waitForText(question(2))
    compose.onNodeWithText("Tap leaks").assertExists()

    compose.onNodeWithText(text(R.string.guest_tasks_yes)).performClick()
    waitForText(moved(2))
    assertEquals(setOf("Tap leaks", "Paint a wall"), titlesOf(me))

    compose.onNodeWithText(text(R.string.guest_tasks_undo)).performClick()
    waitUntilGone(moved(2))
    assertEquals(setOf("Tap leaks", "Paint a wall"), titlesOf(TaskEntity.GUEST_OWNER_ID))
    assertTrue(titlesOf(me).isEmpty())
  }

  @Test
  fun `the way back is still offered after the app is closed, until it is confirmed`() {
    postAsGuest("Tap leaks")
    signIn()
    show()
    waitForText(question(1))
    compose.onNodeWithText(text(R.string.guest_tasks_yes)).performClick()
    waitForText(moved(1))

    assertTrue(nextPrompt() is GuestTasksPrompt.Moved)

    compose.onNodeWithText(text(R.string.update_action_ok)).performClick()
    waitUntilGone(moved(1))
    assertNull(nextPrompt())
  }

  @Test
  fun `no is remembered, but a task posted later is asked about`() {
    postAsGuest("Tap leaks")
    signIn()
    show()
    waitForText(question(1))
    compose.onNodeWithText(text(R.string.guest_tasks_no)).performClick()
    waitUntilGone(question(1))

    assertNull(nextPrompt())
    assertEquals(setOf("Tap leaks"), titlesOf(TaskEntity.GUEST_OWNER_ID))

    postAsGuest("Paint a wall")
    assertEquals(listOf("Paint a wall"), (nextPrompt() as GuestTasksPrompt.Ask).tasks.map { it.descriptionTitle })
  }

  @Test
  fun `closing it without an answer changes nothing, and it is asked next time`() {
    postAsGuest("Tap leaks")
    signIn()
    show()
    waitForText(question(1))

    compose.runOnIdle { viewModel.putOff() }
    waitUntilGone(question(1))

    assertEquals(setOf("Tap leaks"), titlesOf(TaskEntity.GUEST_OWNER_ID))
    assertTrue(nextPrompt() is GuestTasksPrompt.Ask)
  }

  @Test
  fun `a guest is not asked`() {
    postAsGuest("Tap leaks")
    show()

    assertNull(nextPrompt())

    // The same task, once there is somebody to ask.
    signIn()
    assertTrue(nextPrompt() is GuestTasksPrompt.Ask)
  }
}
