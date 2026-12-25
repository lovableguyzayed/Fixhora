package com.example.ui.screens.taskflow

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.location.AddressSuggestion
import com.example.data.location.LocationProvider
import com.example.data.media.TaskPhotoStore
import com.example.data.repository.TaskRepository
import com.example.data.room.AppDatabase
import com.example.data.room.TaskEntity
import com.example.data.room.TaskStatus
import com.example.data.room.joinPhotoUris
import com.example.data.session.SessionManager
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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

  // ---------------------------------------------------------------- a task already posted

  private val context: Context
    get() = ApplicationProvider.getApplicationContext()

  private fun photoFile(name: String): File =
    File(File(context.filesDir, "task_photos").apply { mkdirs() }, name).apply { writeText("photo") }

  private fun uriOf(file: File) = Uri.fromFile(file).toString()

  private suspend fun insert(status: TaskStatus, photos: List<File>, scheduledDate: Long? = null): Int =
    database
      .taskDao()
      .insertTask(
        TaskEntity(
          status = status,
          ownerId = TaskEntity.GUEST_OWNER_ID,
          categoryId = "repairs",
          locationQuery = "Noida",
          useCurrentLocation = false,
          selectedDistance = 5,
          descriptionTitle = "Tap is leaking",
          descriptionDetails = "",
          minBudget = "",
          maxBudget = "500",
          photoUris = photos.map(::uriOf).joinPhotoUris(),
          scheduledDate = scheduledDate,
          timeSlot = null,
        )
      )
      .toInt()

  private suspend fun formFor(purpose: TaskFormPurpose): TaskViewModel {
    val form =
      TaskViewModel(TaskRepository(database), SessionManager(context), TaskPhotoStore(context), LocationProvider(context), purpose)
    withTimeout(10_000) { form.formLoad.first { it == FormLoad.READY } }
    return form
  }

  /** Files are removed on another thread. */
  private suspend fun awaitGone(file: File) = withTimeout(10_000) { while (file.exists()) delay(20) }

  @Test
  fun `a change that is not saved leaves the task, its photo and the draft alone`() = runBlocking {
    val photo = photoFile("kept.jpg")
    val id = insert(TaskStatus.SUBMITTED, listOf(photo))
    val before = database.taskDao().findById(id)
    val form = formFor(TaskFormPurpose.Edit(id))
    assertFalse(form.hasUnsavedContent())

    form.updateBudget("", "900")
    form.removePhotoUri(uriOf(photo))
    assertTrue(form.hasUnsavedContent())
    // Longer than a new task waits before it saves its draft.
    delay(800)
    form.abandonChanges()
    delay(200)

    assertEquals(before, database.taskDao().findById(id))
    assertTrue(photo.exists())
    assertNull(database.taskDao().getDraftTask(TaskEntity.GUEST_OWNER_ID))
  }

  @Test
  fun `a photo taken off is deleted once the change is saved`() = runBlocking {
    val removed = photoFile("removed.jpg")
    val kept = photoFile("stays.jpg")
    val id = insert(TaskStatus.SUBMITTED, listOf(removed, kept))
    val form = formFor(TaskFormPurpose.Edit(id))

    form.removePhotoUri(uriOf(removed))
    assertTrue(removed.exists())
    form.submitTask()
    withTimeout(10_000) { form.submitState.first { it == SubmitState.SUCCESS } }

    awaitGone(removed)
    assertTrue(kept.exists())
    assertEquals(uriOf(kept), database.taskDao().findById(id)!!.photoUris)
  }

  @Test
  fun `a task somebody was chosen for meanwhile is not changed`() = runBlocking {
    val id = insert(TaskStatus.SUBMITTED, emptyList())
    val form = formFor(TaskFormPurpose.Edit(id))
    val taken = database.taskDao().findById(id)!!.copy(status = TaskStatus.ACCEPTED, acceptedByHelperId = "suresh")
    database.taskDao().updateTask(taken)

    form.updateBudget("", "900")
    form.submitTask()

    withTimeout(10_000) { form.submitState.first { it == SubmitState.NO_LONGER_OPEN } }
    assertEquals(taken, database.taskDao().findById(id))
  }

  @Test
  fun `posting again copies the photo and drops a day that has passed`() = runBlocking {
    val photo = photoFile("old.jpg")
    val id = insert(TaskStatus.CANCELLED, listOf(photo), scheduledDate = 10)
    val form = formFor(TaskFormPurpose.Again(id))
    assertNull(form.uiState.value.scheduledDate)
    val copy = File(Uri.parse(form.uiState.value.photoUris.single()).path!!)
    assertNotEquals(photo, copy)

    form.submitTask()
    withTimeout(10_000) { form.submitState.first { it == SubmitState.SUCCESS } }

    assertTrue(photo.exists())
    assertTrue(copy.exists())
    val tasks = database.taskDao().getAllPostedTasks().first()
    assertEquals(setOf(TaskStatus.CANCELLED, TaskStatus.SUBMITTED), tasks.map { it.status }.toSet())
    assertEquals(uriOf(copy), tasks.first { it.id != id }.photoUris)
  }

  @Test
  fun `leaving without posting again removes only the copied photo`() = runBlocking {
    val photo = photoFile("original.jpg")
    val form = formFor(TaskFormPurpose.Again(insert(TaskStatus.CANCELLED, listOf(photo))))
    val copy = File(Uri.parse(form.uiState.value.photoUris.single()).path!!)

    form.abandonChanges()

    awaitGone(copy)
    assertTrue(photo.exists())
  }
}
