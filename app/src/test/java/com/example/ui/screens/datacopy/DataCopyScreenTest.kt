package com.example.ui.screens.datacopy

import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.annotation.StringRes
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.core.app.ActivityOptionsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.FixhoraApplication
import com.example.R
import com.example.data.repository.AuthResult
import com.example.data.room.TaskEntity
import com.example.data.room.TaskStatus
import com.example.ui.theme.MyApplicationTheme
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Saving a copy, losing everything, and bringing it back, by pressing the buttons. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w400dp-h900dp-xhdpi")
class DataCopyScreenTest {

  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val app
    get() = compose.activity.applicationContext as FixhoraApplication

  private val broughtBack = mutableListOf<Boolean>()

  /** Stands in for the phone's file app: always picks this file, or is not there at all. */
  private var file: File? = null
  private val fileApp =
    object : ActivityResultRegistryOwner {
      override val activityResultRegistry =
        object : ActivityResultRegistry() {
          override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
            val chosen = file ?: throw ActivityNotFoundException()
            dispatchResult(requestCode, Uri.fromFile(chosen))
          }
        }
    }

  private fun text(@StringRes id: Int, vararg args: Any) = compose.activity.getString(id, *args)

  @Before
  @After
  fun signOut() {
    // The session outlives one test: its store is shared by the whole process.
    runBlocking { app.sessionManager.signOut() }
  }

  private fun show() {
    val viewModel = DataCopyViewModel(app.dataCopy, app.userRepository, app.sessionManager)
    compose.setContent {
      CompositionLocalProvider(LocalActivityResultRegistryOwner provides fileApp) {
        MyApplicationTheme { DataCopyScreen(viewModel, onBack = {}, onBroughtBack = { broughtBack += it }) }
      }
    }
  }

  private fun waitForText(value: String) =
    compose.waitUntil(30_000) { compose.onAllNodesWithText(value).fetchSemanticsNodes().isNotEmpty() }

  private fun press(@StringRes label: Int) {
    compose.onNode(hasText(text(label)) and hasClickAction()).performScrollTo().performClick()
    compose.waitForIdle()
  }

  /** The dialog's button, which has nothing to scroll in. */
  private fun ok() {
    compose.onNode(hasText(text(R.string.update_action_ok)) and hasClickAction()).performClick()
    compose.waitForIdle()
  }

  private fun field(index: Int) = compose.onAllNodes(hasSetTextAction())[index]

  private fun signUpAndPost(): String = runBlocking {
    val me = (app.userRepository.register("Anita Rao", "9876500001", null, "password123") as AuthResult.Success).user.id
    app.sessionManager.signIn(me)
    app.database
      .taskDao()
      .insertTask(
        TaskEntity(
          status = TaskStatus.SUBMITTED,
          ownerId = me,
          categoryId = "repairs",
          locationQuery = "Noida",
          useCurrentLocation = false,
          selectedDistance = 5,
          descriptionTitle = "Tap leaks",
          descriptionDetails = "",
          minBudget = "",
          maxBudget = "",
          photoUris = "",
        )
      )
    me
  }

  private fun save(password: String) {
    field(0).performScrollTo().performTextInput(password)
    field(1).performScrollTo().performTextInput(password)
    press(R.string.data_save_title)
  }

  @Test
  fun `a deleted account and its tasks come back from the file`() {
    file = File(app.cacheDir, "copy.fixorax")
    val me = signUpAndPost()
    show()
    save("chai1234")
    waitForText(text(R.string.data_saved))
    ok()

    runBlocking { app.accountRepository.deleteAccount(me) }
    assertNull(runBlocking { app.userRepository.findById(me) })

    press(R.string.data_choose)
    waitForText(text(R.string.data_open))
    field(0).performScrollTo().performTextInput("wrong1234")
    press(R.string.data_open)
    waitForText(text(R.string.data_cannot_open))
    field(0).performTextReplacement("chai1234")
    press(R.string.data_open)
    waitForText(text(R.string.data_bring_action))
    assertNull("nothing changes before it is confirmed", runBlocking { app.userRepository.findById(me) })

    press(R.string.data_bring_action)
    waitForText(text(R.string.data_back))
    assertEquals("Anita Rao", runBlocking { app.userRepository.findById(me) }?.fullName)
    assertEquals(listOf("Tap leaks"), runBlocking { app.database.taskDao().allTasksOwnedBy(me) }.map { it.descriptionTitle })
    ok()
    assertEquals(listOf(true), broughtBack)
  }

  @Test
  fun `somebody who is not in the file has to sign in again`() {
    file = File(app.cacheDir, "copy.fixorax")
    show()
    save("chai1234")
    waitForText(text(R.string.data_saved))
    ok()
    signUpAndPost()

    press(R.string.data_choose)
    waitForText(text(R.string.data_open))
    field(0).performScrollTo().performTextInput("chai1234")
    press(R.string.data_open)
    waitForText(text(R.string.data_bring_action))
    press(R.string.data_bring_action)
    waitForText(text(R.string.data_back_sign_in))
    assertNull(runBlocking { app.sessionManager.current() }.userId)
    ok()
    assertEquals(listOf(false), broughtBack)
  }

  @Test
  fun `a weak or mistyped password is caught, and a phone without a file app says so`() {
    show()
    save("chai")
    compose.onAllNodesWithText(text(R.string.error_password_too_short, 8)).assertCountEquals(1)

    field(0).performTextReplacement("chai1234")
    press(R.string.data_save_title)
    compose.onAllNodesWithText(text(R.string.error_password_mismatch)).assertCountEquals(1)

    field(1).performTextReplacement("chai1234")
    press(R.string.data_save_title)
    waitForText(text(R.string.data_no_file_app))
  }
}
