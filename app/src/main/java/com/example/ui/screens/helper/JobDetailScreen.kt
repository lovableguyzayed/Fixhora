package com.example.ui.screens.helper

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.example.R
import com.example.data.room.TaskEntity
import com.example.ui.components.EmptyState
import com.example.ui.components.FixTopBar
import com.example.ui.format.posterText
import com.example.ui.screens.safety.ReportAction
import com.example.ui.theme.FixTheme
import com.example.ui.theme.Spacing
import com.example.util.dialMobile

/**
 * Everything the customer said about one job: the whole description and every photo.
 *
 * The cards in the lists cut the description at two lines and did not show photos at all, and there
 * was nowhere to see the rest, so a helper decided on a job without knowing what it was. What they
 * may see has not changed: the address and the number still wait until the customer chooses them.
 */
@Composable
fun JobDetailScreen(
  taskId: Int,
  viewModel: HelperViewModel,
  onOpenChat: (Int) -> Unit,
  onOffer: (TaskEntity) -> Unit,
  onChangePrice: (TaskEntity) -> Unit,
  onReport: (TaskEntity) -> Unit,
  onBack: () -> Unit,
) {
  // Null until the database has answered, which is not the same as the job being gone.
  val job by remember(viewModel, taskId) { viewModel.observeJob(taskId) }.collectAsState(initial = null)
  val ownerNames by viewModel.ownerNames.collectAsState()
  val ownerMobiles by viewModel.ownerMobiles.collectAsState()
  val context = LocalContext.current
  var releasing by rememberSaveable { mutableStateOf(false) }

  Scaffold(
    topBar = {
      FixTopBar(
        title = stringResource(R.string.job_detail_title),
        onBack = onBack,
        actions = {
          job?.let { view ->
            val task = view.task
            if (task != null && view.standing != JobStanding.NONE && viewModel.canReport(task)) {
              ReportAction(name = ownerNames[task.ownerId], onClick = { onReport(task) })
            }
          }
        },
      )
    },
    containerColor = FixTheme.colors.background,
  ) { paddingValues ->
    val view = job ?: return@Scaffold
    val task = view.task
    if (task == null || view.standing == JobStanding.NONE) {
      Box(modifier = Modifier.fillMaxSize().padding(paddingValues), contentAlignment = Alignment.Center) {
        EmptyState(
          icon = Icons.Default.SearchOff,
          title = stringResource(R.string.job_gone_title),
          description = stringResource(R.string.job_gone_body),
          actionText = stringResource(R.string.job_gone_action),
          onAction = onBack,
        )
      }
      return@Scaffold
    }

    if (releasing) {
      ReleaseJobDialog(
        onDismiss = { releasing = false },
        onConfirm = {
          releasing = false
          viewModel.releaseTask(task)
          onBack()
        },
      )
    }

    Column(
      modifier =
        Modifier.fillMaxSize()
          .padding(paddingValues)
          .verticalScroll(rememberScrollState())
          .padding(Spacing.lg)
    ) {
      WorkerTaskCard(
        task = task,
        posterName = posterText(task.ownerId, ownerNames),
        standing = view.standing,
        onOffer = { onOffer(task) },
        onWithdraw = { viewModel.withdrawOffer(task) },
        // "Not for me" is the end of it, so it leads back to the jobs that might be.
        onDecline = {
          viewModel.rejectTask(task)
          onBack()
        },
        onStart = { viewModel.startTask(task) },
        onComplete = { viewModel.completeTask(task) },
        onChat = { onOpenChat(task.id) },
        onNavigate = { context.openDirectionsTo(task) },
        customerMobile = ownerMobiles[task.ownerId],
        onCall = { mobile -> context.dialMobile(mobile) },
        onRelease = { releasing = true },
        expanded = true,
        offerPrice = view.offerPrice,
        paid = view.paid,
        onChangePrice = { onChangePrice(task) },
        onWithdrawPrice = { viewModel.withdrawProposal(task) },
        onPaidChange = { viewModel.setPaid(task, it) },
      )
    }
  }
}
