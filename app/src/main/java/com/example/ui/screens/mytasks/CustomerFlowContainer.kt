package com.example.ui.screens.mytasks

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Assignment
import androidx.compose.material.icons.filled.PostAdd
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.annotation.StringRes
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import com.example.R
import com.example.ui.components.FloatingNavBar
import com.example.ui.components.FloatingNavItem
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.screens.TaskFlowContainer
import com.example.ui.screens.safety.ReportAndBlockDialogs
import com.example.ui.screens.safety.SafetyTarget
import com.example.ui.screens.taskflow.TaskFormPurpose
import com.example.ui.theme.FixTheme

/** The two things a customer does: ask for something, and keep track of what they asked for. */
private enum class CustomerTab(@StringRes val labelRes: Int, val icon: ImageVector) {
  POST(R.string.customer_tab_post, Icons.Default.PostAdd),
  MY_TASKS(R.string.customer_tab_my_tasks, Icons.AutoMirrored.Filled.Assignment),
}

/**
 * The customer's home.
 *
 * Until now "I need help" dropped straight into the four-step post wizard and there was nowhere
 * else to go: once a task was posted it was invisible to the person who posted it. The wizard is
 * unchanged and still the first tab; the second is everything they have asked for.
 */
@Composable
fun CustomerFlowContainer(
  viewModel: MyTasksViewModel,
  onBackToRoles: () -> Unit,
  onOpenSettings: () -> Unit = {},
) {
  var tab by remember { mutableStateOf(CustomerTab.POST) }
  val tasks by viewModel.tasks.collectAsStateWithLifecycle()
  val openTask by viewModel.openTask.collectAsStateWithLifecycle()
  val messages by viewModel.messages.collectAsStateWithLifecycle()
  val helper by viewModel.assignedHelper.collectAsStateWithLifecycle()
  val offers by viewModel.offers.collectAsStateWithLifecycle()
  val offerCounts by viewModel.offerCounts.collectAsStateWithLifecycle()

  var reporting by rememberSaveable { mutableStateOf<SafetyTarget?>(null) }
  ReportAndBlockDialogs(target = reporting, onDismiss = { reporting = null }, onSubmit = viewModel::reportAndBlock)

  /** The form for a task already posted, while it is open. */
  var form by rememberSaveable { mutableStateOf<TaskFormPurpose?>(null) }
  val purpose = form
  if (purpose != null) {
    // The tab is not kept through a rotation, so it is set again here.
    fun closeForm() {
      form = null
      tab = CustomerTab.MY_TASKS
    }
    fun showList() {
      closeForm()
      viewModel.closeTask()
    }
    // For the success screen, which does not handle back itself; the steps do.
    BackHandler { showList() }
    TaskFlowContainer(
      purpose = purpose,
      // Back to the task the form was opened from.
      onBackToRoles = { closeForm() },
      onChanged = { closeForm() },
      onTaskPosted = { showList() },
      onPostedHome = {
        showList()
        onBackToRoles()
      },
    )
    return
  }

  // Whose reviews are open, over the task they offered to do. Gone with the offer.
  var reviewsOf by remember { mutableStateOf<String?>(null) }
  val reviewed = offers.firstOrNull { it.helperId == reviewsOf }?.profile
  LaunchedEffect(reviewed == null) { if (reviewed == null) reviewsOf = null }
  // Keeps a half-written message while the reviews are read.
  val taskScreens = rememberSaveableStateHolder()

  val task = openTask
  if (tab == CustomerTab.MY_TASKS && task != null && reviewed != null) {
    BackHandler { reviewsOf = null }
    HelperReviewsScreen(helper = reviewed, onBack = { reviewsOf = null })
    return
  }
  if (tab == CustomerTab.MY_TASKS && task != null) {
    // Without this, system back skips the open task and leaves the customer flow entirely, losing
    // the conversation they were reading.
    BackHandler(onBack = viewModel::closeTask)

    // Full screen, no bottom bar: the conversation needs the height, and the tab strip would
    // compete with the input row for the bottom of the screen.
    taskScreens.SaveableStateProvider(task.id) {
      MyTaskDetailScreen(
        task = task,
        messages = messages,
        onBack = viewModel::closeTask,
        onSend = viewModel::sendMessage,
        onCancelTask = viewModel::cancelOpenTask,
        onDeleteTask = viewModel::deleteOpenTask,
        helper = helper,
        onConfirmCompletion = viewModel::confirmCompletion,
        onReopenTask = viewModel::reopenTask,
        onFindAnotherHelper = viewModel::findAnotherHelper,
        offers = offers,
        onChooseHelper = viewModel::chooseHelper,
        onAnswerPrice = viewModel::answerPrice,
        onSeeReviews = { reviewsOf = it },
        onReportHelper = { helperId -> reporting = viewModel.safetyTarget(helperId) },
        onEditTask = { form = TaskFormPurpose.Edit(task.id) },
        onPostAgain = { form = TaskFormPurpose.Again(task.id) },
      )
    }
    return
  }

  Scaffold(
    containerColor = FixTheme.colors.background,
    bottomBar = {
      FloatingNavBar(
        items = CustomerTab.entries.map { FloatingNavItem(it.labelRes, it.icon) },
        selectedIndex = tab.ordinal,
        onSelect = { tab = CustomerTab.entries[it] },
      )
    },
  ) { padding ->
    // consumeWindowInsets: the screens inside draw their own top app bars, which would otherwise add
    // the status bar a second time on top of this Scaffold's padding.
    Column(modifier = Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
      when (tab) {
        CustomerTab.POST ->
          TaskFlowContainer(
            onBackToRoles = onBackToRoles,
            // Posting used to dead-end on "Return to Home". Landing on the list instead shows the
            // customer the thing they just created, which is the whole point of this batch.
            onTaskPosted = { tab = CustomerTab.MY_TASKS },
          )
        CustomerTab.MY_TASKS ->
          MyTasksScreen(
            tasks = tasks,
            offerCounts = offerCounts,
            onOpenTask = viewModel::openTask,
            onPostTask = { tab = CustomerTab.POST },
            onBack = onBackToRoles,
            onOpenSettings = onOpenSettings,
          )
      }
    }
  }
}
