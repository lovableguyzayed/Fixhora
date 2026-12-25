package com.example.ui.screens.taskflow

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.location.AddressSuggestion
import com.example.data.location.LocationProvider
import com.example.data.media.TaskPhotoStore
import com.example.data.repository.TaskRepository
import com.example.data.room.AppDatabase
import com.example.data.room.TaskEntity
import com.example.data.room.TaskStatus
import com.example.data.session.SessionManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Posting more than one task without leaving the customer side.
 *
 * The wizard's view model had no test, and the second task a customer posted was never saved: the
 * review step saw the first task's success and showed "Task posted" straight away.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class TaskViewModelTest {

  private lateinit var database: AppDatabase
  private lateinit var viewModel: TaskViewModel

  @Before
  fun setUp() {
    // The view model works on the main dispatcher, which Robolectric keeps paused.
    Dispatchers.setMain(Dispatchers.Unconfined)
    val context: Context = ApplicationProvider.getApplicationContext()
    database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
    // The session outlives one test: its store is shared by the whole process.
    runBlocking { SessionManager(context).signOut() }
    viewModel =
      TaskViewModel(TaskRepository(database), SessionManager(context), TaskPhotoStore(context), LocationProvider(context))
  }

  @After
  fun tearDown() {
    Dispatchers.resetMain()
    database.close()
  }

  private suspend fun awaitSubmit(state: SubmitState) = withTimeout(10_000) { viewModel.submitState.first { it == state } }

  private suspend fun postedTitles() = database.taskDao().getAllPostedTasks().first().map { it.descriptionTitle }

  @Test
  fun `a second task is not mistaken for the first one's success`() = runBlocking {
    viewModel.updateCategory("repairs")
    viewModel.updateDescription("Tap is leaking", "")
    viewModel.submitTask()
    awaitSubmit(SubmitState.SUCCESS)
    // What the review step does on its way to the success screen.
    viewModel.onSubmitHandled()

    viewModel.updateCategory("cleaning")
    viewModel.updateDescription("Clean the kitchen", "")
    assertEquals("the review step would skip posting", SubmitState.IDLE, viewModel.submitState.value)

    viewModel.submitTask()
    awaitSubmit(SubmitState.SUCCESS)
    assertEquals(setOf("Tap is leaking", "Clean the kitchen"), postedTitles().toSet())
  }

  @Test
  fun `starting a new task clears a success nobody was there to see`() = runBlocking {
    viewModel.updateDescription("Tap is leaking", "")
    viewModel.submitTask()
    awaitSubmit(SubmitState.SUCCESS)

    viewModel.updateCategory("cleaning")

    assertEquals(SubmitState.IDLE, viewModel.submitState.value)
  }

  @Test
  fun `turning location off removes the position from the task`() {
    viewModel.selectSuggestion(AddressSuggestion("Sector 62, Noida", 28.62711, 77.36512))

    viewModel.stopUsingCurrentLocation()

    assertNull(viewModel.uiState.value.latitude)
    assertNull(viewModel.uiState.value.longitude)
    // They chose this text themselves; only what the phone filled in is taken back out.
    assertEquals("Sector 62, Noida", viewModel.uiState.value.locationQuery)
  }

  /** The distance choice is gone from the screens, but drafts written before that still hold one. */
  @Test
  fun `a draft from when a distance was asked for still opens and posts`() = runBlocking {
    val context: Context = ApplicationProvider.getApplicationContext()
    val repository = TaskRepository(database)
    repository.saveDraft(
      TaskEntity(
        status = TaskStatus.DRAFT,
        ownerId = TaskEntity.GUEST_OWNER_ID,
        categoryId = "repairs",
        locationQuery = "Noida",
        useCurrentLocation = false,
        selectedDistance = 25,
        descriptionTitle = "Old draft",
        descriptionDetails = "",
        minBudget = "",
        maxBudget = "",
        photoUris = "",
      )
    )
    val reopened =
      TaskViewModel(repository, SessionManager(context), TaskPhotoStore(context), LocationProvider(context))
    withTimeout(10_000) { reopened.uiState.first { it.descriptionTitle == "Old draft" } }

    reopened.submitTask()
    withTimeout(10_000) { reopened.submitState.first { it == SubmitState.SUCCESS } }

    val posted = database.taskDao().getAllPostedTasks().first().single()
    assertEquals("Old draft", posted.descriptionTitle)
    assertEquals(25, posted.selectedDistance)
  }
}
