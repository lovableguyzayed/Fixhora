package com.example.ui.screens

import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.navigation.compose.rememberNavController
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.FixhoraApplication
import com.example.R
import com.example.data.repository.AuthResult
import com.example.data.room.TaskEntity
import com.example.data.room.TaskStatus
import com.example.data.session.UserRole
import com.example.ui.theme.MyApplicationTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Opening the app again, on the real screens, database and stored session. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w400dp-h900dp-xhdpi")
class LaunchTest {

  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val app
    get() = compose.activity.applicationContext as FixhoraApplication

  private fun text(@StringRes id: Int) = compose.activity.getString(id)

  @Before
  @After
  fun signOut() {
    // The session outlives one test: its store is shared by the whole process.
    runBlocking { app.sessionManager.signOut() }
  }

  private fun signIn() = runBlocking {
    val result = app.userRepository.register("Anita Rao", "9876500001", null, "password123")
    app.sessionManager.signIn((result as AuthResult.Success).user.id)
  }

  private fun lastUsedAs(role: UserRole) = runBlocking { app.sessionManager.setActiveRole(role) }

  private fun openApp() =
    compose.setContent {
      MyApplicationTheme { AppNavHost(rememberNavController(), app, rememberCoroutineScope(), onCheckForUpdates = {}) }
    }

  private fun waitForText(@StringRes id: Int) =
    compose.waitUntil(15_000) { compose.onAllNodesWithText(text(id)).fetchSemanticsNodes().isNotEmpty() }

  private fun pressBack() {
    compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
    compose.waitForIdle()
  }

  @Test
  fun `a helper opens on the jobs, and back leads to the role choice`() {
    signIn()
    lastUsedAs(UserRole.HELPER)
    openApp()

    waitForText(R.string.worker_home_title)
    pressBack()
    waitForText(R.string.role_remembered)
  }

  @Test
  fun `a guest opens where they were, and back still leads to signing in`() {
    lastUsedAs(UserRole.CUSTOMER)
    openApp()

    waitForText(R.string.customer_tab_my_tasks)
    pressBack()
    waitForText(R.string.role_remembered)
    pressBack()
    waitForText(R.string.welcome_demo_notice)
  }

  @Test
  fun `an unanswered question about guest tasks is not skipped`() {
    runBlocking {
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
            descriptionTitle = "Tap leaks",
            descriptionDetails = "",
            minBudget = "",
            maxBudget = "",
            photoUris = "",
          )
        )
    }
    signIn()
    lastUsedAs(UserRole.CUSTOMER)
    openApp()

    waitForText(R.string.guest_tasks_question)
    assertTrue(compose.onAllNodesWithText(text(R.string.customer_tab_my_tasks)).fetchSemanticsNodes().isEmpty())
  }

  @Test
  fun `a new account goes straight to the permissions, with no form behind them`() {
    openApp()
    waitForText(R.string.action_create_account)
    compose.onNodeWithText(text(R.string.action_create_account)).performClick()
    waitForText(R.string.signup_title)

    val fields = compose.onAllNodes(hasSetTextAction())
    listOf("Anita Rao", "9876500002", "", "password123", "password123").forEachIndexed { index, value ->
      if (value.isNotEmpty()) fields[index].performScrollTo().performTextInput(value)
    }
    compose.onNodeWithText(text(R.string.terms_agree)).performScrollTo().performClick()
    compose.onNodeWithText(text(R.string.action_create_account)).performScrollTo().performClick()

    waitForText(R.string.perm_title)
    assertNotNull(runBlocking { app.sessionManager.current().userId })
    assertTrue(compose.onAllNodesWithText(text(R.string.signup_title)).fetchSemanticsNodes().isEmpty())
    assertFalse("nothing is left to go back to", compose.activity.onBackPressedDispatcher.hasEnabledCallbacks())
  }
}
