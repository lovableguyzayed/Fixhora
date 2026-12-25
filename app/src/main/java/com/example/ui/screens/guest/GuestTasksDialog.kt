package com.example.ui.screens.guest

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.ui.components.AppDialog
import com.example.ui.theme.FixTheme
import com.example.ui.theme.Spacing

/** Enough to recognise them by, without the dialog becoming a list. */
private const val TITLES_SHOWN = 3

/** Asks a signed-in user whether the tasks posted here as a guest are theirs, then offers a way back. */
@Composable
fun GuestTasksDialog(viewModel: GuestTasksViewModel) {
  val prompt by viewModel.prompt.collectAsStateWithLifecycle()
  when (val current = prompt) {
    null -> Unit
    is GuestTasksPrompt.Ask ->
      AskDialog(
        ask = current,
        onYes = { viewModel.claim(current) },
        onNo = { viewModel.decline(current) },
        onLater = viewModel::putOff,
      )
    is GuestTasksPrompt.Moved ->
      MovedDialog(moved = current, onKeep = { viewModel.keep(current) }, onUndo = { viewModel.undo(current) })
  }
}

@Composable
private fun AskDialog(ask: GuestTasksPrompt.Ask, onYes: () -> Unit, onNo: () -> Unit, onLater: () -> Unit) {
  val colors = FixTheme.colors
  val count = ask.tasks.size
  AppDialog(
    onDismissRequest = onLater,
    title = {
      Text(
        pluralStringResource(R.plurals.guest_tasks_title, count, count),
        color = colors.textPrimary,
        fontWeight = FontWeight.Bold,
      )
    },
    text = {
      Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
      ) {
        Text(stringResource(R.string.guest_tasks_question), color = colors.textSecondary)
        ask.tasks.take(TITLES_SHOWN).forEach { task ->
          Text(
            task.descriptionTitle.ifBlank { stringResource(R.string.task_untitled) },
            color = colors.textPrimary,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        val more = count - TITLES_SHOWN
        if (more > 0) {
          Text(pluralStringResource(R.plurals.guest_tasks_more, more, more), color = colors.textSecondary)
        }
        Text(stringResource(R.string.guest_tasks_effect), color = colors.textSecondary)
      }
    },
    confirmButton = {
      TextButton(onClick = onYes) { Text(stringResource(R.string.guest_tasks_yes), color = colors.primary) }
    },
    dismissButton = {
      TextButton(onClick = onNo) { Text(stringResource(R.string.guest_tasks_no), color = colors.textSecondary) }
    },
  )
}

@Composable
private fun MovedDialog(moved: GuestTasksPrompt.Moved, onKeep: () -> Unit, onUndo: () -> Unit) {
  val colors = FixTheme.colors
  AppDialog(
    onDismissRequest = onKeep,
    title = {
      Text(
        pluralStringResource(R.plurals.guest_tasks_moved, moved.count, moved.count),
        color = colors.textPrimary,
        fontWeight = FontWeight.Bold,
      )
    },
    text = { Text(stringResource(R.string.guest_tasks_moved_body), color = colors.textSecondary) },
    confirmButton = {
      TextButton(onClick = onKeep) { Text(stringResource(R.string.update_action_ok), color = colors.primary) }
    },
    dismissButton = {
      TextButton(onClick = onUndo) { Text(stringResource(R.string.guest_tasks_undo), color = colors.textSecondary) }
    },
  )
}
