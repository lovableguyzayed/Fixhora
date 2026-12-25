package com.example.ui.screens.helper

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.FixhoraApplication
import com.example.R
import com.example.data.room.TaskEntity
import com.example.data.room.TaskStatus
import com.example.data.room.joinPhotoUris
import com.example.ui.theme.MyApplicationTheme
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A job's own page, reached the way a helper reaches it: by tapping its card. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w400dp-h900dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class JobDetailTest {

  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val app
    get() = compose.activity.applicationContext as FixhoraApplication

  private val longDetails =
    "The kitchen tap has been leaking for two weeks and the cupboard under it is wet. ".repeat(6).trim()

  private fun text(@StringRes id: Int, vararg args: Any) = compose.activity.getString(id, *args)

  @Before
  fun signOut() {
    // The session outlives one test: its store is shared by the whole process.
    runBlocking { app.sessionManager.signOut() }
  }

  /**
   * Called once the job is in the database. A list keeps its place when something is added above it,
   * so a job that arrived after the list was drawn would sit out of sight over the first card.
   */
  private fun show() {
    val helper = HelperViewModel(app.taskRepository, app.chatRepository, app.userRepository, app.sessionManager, app.safetyRepository)
    compose.setContent { MyApplicationTheme { HelperFlowContainer(onBackToRoles = {}, viewModel = helper) } }
  }

  private fun waitForText(value: String) =
    compose.waitUntil(15_000) { compose.onAllNodesWithText(value).fetchSemanticsNodes().isNotEmpty() }

  private fun photoFile(name: String): String {
    val file = File(app.filesDir, name)
    val bitmap = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
    file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    return Uri.fromFile(file).toString()
  }

  private fun seedJob(photos: List<String> = emptyList()): Int = runBlocking {
    app.database
      .taskDao()
      .insertTask(
        TaskEntity(
          status = TaskStatus.SUBMITTED,
          ownerId = "some-customer",
          categoryId = "repairs",
          locationQuery = "H-No 42, Block B, Kavi Nagar, Ghaziabad, Uttar Pradesh 201002, India",
          useCurrentLocation = true,
          latitude = 28.62711,
          longitude = 77.36512,
          selectedDistance = 5,
          descriptionTitle = "Fix the geyser",
          descriptionDetails = longDetails,
          minBudget = "",
          maxBudget = "500",
          photoUris = photos.joinPhotoUris(),
          addressLine = "Second floor",
          // First in the list, above the sample jobs.
          createdAt = System.currentTimeMillis() + 60_000,
        )
      )
      .toInt()
  }

  private fun openTasksTab() {
    compose.onAllNodesWithText(text(R.string.nav_tasks)).onLast().performClick()
    waitForText(text(R.string.worker_tasks_title))
  }

  private fun openJob() {
    show()
    openTasksTab()
    waitForText("Fix the geyser")
    tapCard()
  }

  private fun tapCard() {
    compose.onAllNodesWithText(text(R.string.job_see_details), useUnmergedTree = true).onFirst().performClick()
    waitForText(text(R.string.job_detail_title))
    compose.waitForIdle()
  }

  /** Cut-off text still carries every word for a screen reader, so only its layout gives it away. */
  private fun SemanticsNodeInteraction.isCutOff(): Boolean {
    val layouts = mutableListOf<TextLayoutResult>()
    fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts)
    return layouts.single().hasVisualOverflow
  }

  @Test
  fun `tapping a card shows the whole description and every photo, but not the address`() {
    seedJob(listOf(photoFile("one.png"), photoFile("two.png")))
    show()
    openTasksTab()
    waitForText("Fix the geyser")
    assertTrue(
      "the card in the list is a summary",
      compose.onNodeWithText(longDetails, useUnmergedTree = true).isCutOff(),
    )

    tapCard()

    assertFalse(compose.onNodeWithText(longDetails, useUnmergedTree = true).isCutOff())
    compose.onAllNodesWithContentDescription(text(R.string.cd_photo_n_of_m, 1, 2)).assertCountEquals(1)
    compose.onAllNodesWithContentDescription(text(R.string.cd_photo_n_of_m, 2, 2)).assertCountEquals(1)
    compose.onAllNodesWithText("H-No 42", substring = true).assertCountEquals(0)
    compose.onAllNodesWithText("Second floor", substring = true).assertCountEquals(0)
  }

  @Test
  fun `a photo whose file is gone says so`() {
    seedJob(listOf(Uri.fromFile(File(app.filesDir, "deleted.png")).toString()))
    openJob()
    waitForText(text(R.string.job_photo_missing))
  }

  @Test
  fun `tapping the tab from an open job leads back to its list`() {
    seedJob()
    openJob()

    openTasksTab()

    compose.waitUntil(15_000) {
      compose.onAllNodesWithText(text(R.string.job_detail_title)).fetchSemanticsNodes().isEmpty()
    }
  }

  @Test
  fun `a job the customer calls off while it is open says it is gone`() {
    val id = seedJob()
    openJob()

    runBlocking {
      val task = app.taskRepository.observeTask(id).first()!!
      app.taskRepository.updateTask(task.copy(status = TaskStatus.CANCELLED))
    }

    waitForText(text(R.string.job_gone_title))
    compose.onAllNodesWithText("Fix the geyser").assertCountEquals(0)
  }
}
