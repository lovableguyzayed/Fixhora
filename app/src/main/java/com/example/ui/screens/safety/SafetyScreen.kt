package com.example.ui.screens.safety

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.repository.ChatRepository
import com.example.data.room.ReportReason
import com.example.data.room.TaskEntity
import com.example.data.room.reportedMessages
import com.example.ui.components.AppDialog
import com.example.ui.components.FixTopBar
import com.example.ui.components.InitialsAvatar
import com.example.ui.components.SectionHeader
import com.example.ui.format.relativeTimeText
import com.example.ui.theme.FixTheme
import com.example.ui.theme.MinTouchTarget
import com.example.ui.theme.Radius
import com.example.ui.theme.Spacing

/** Who to call, who is blocked, and what was reported. A block nobody can find again cannot be undone. */
@Composable
fun SafetyScreen(state: SafetyUiState, onBack: () -> Unit, onUnblock: (userId: String) -> Unit, onDeleteReport: (reportId: Int) -> Unit) {
  val colors = FixTheme.colors
  var unblocking by rememberSaveable { mutableStateOf<String?>(null) }
  var deleting by rememberSaveable { mutableStateOf<Int?>(null) }

  state.blocked.firstOrNull { it.userId == unblocking }?.let { person ->
    ConfirmDialog(
      title = stringResource(R.string.safety_unblock_title, person.displayName()),
      body = stringResource(R.string.safety_unblock_body),
      confirm = stringResource(R.string.safety_unblock),
      onDismiss = { unblocking = null },
      onConfirm = {
        unblocking = null
        onUnblock(person.userId)
      },
    )
  }
  state.reports.firstOrNull { it.report.id == deleting }?.let { item ->
    ConfirmDialog(
      title = stringResource(R.string.safety_delete_title),
      body = stringResource(R.string.safety_delete_body),
      confirm = stringResource(R.string.safety_delete_report),
      onDismiss = { deleting = null },
      onConfirm = {
        deleting = null
        onDeleteReport(item.report.id)
      },
    )
  }

  Column(modifier = Modifier.fillMaxSize().background(colors.background).systemBarsPadding()) {
    FixTopBar(title = stringResource(R.string.settings_safety), onBack = onBack)
    Column(
      modifier =
        Modifier.fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = Spacing.xl, vertical = Spacing.sm)
    ) {
      SafetyCard { HelplineButtons(fraud = true) }

      Section(stringResource(R.string.safety_blocked_heading))
      if (state.blocked.isEmpty()) {
        Text(
          stringResource(R.string.safety_blocked_empty),
          style = MaterialTheme.typography.bodyMedium,
          color = colors.textSecondary,
        )
      }
      state.blocked.forEach { person ->
        SafetyCard {
          Row(verticalAlignment = Alignment.CenterVertically) {
            InitialsAvatar(name = person.name, size = 44.dp)
            Spacer(Modifier.width(Spacing.md))
            Text(
              person.displayName(),
              style = MaterialTheme.typography.titleMedium,
              color = colors.textPrimary,
              modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { unblocking = person.userId }, modifier = Modifier.heightIn(min = MinTouchTarget)) {
              Text(stringResource(R.string.safety_unblock), color = colors.primary, fontWeight = FontWeight.SemiBold)
            }
          }
        }
      }

      Section(stringResource(R.string.safety_reports_heading))
      Text(
        stringResource(if (state.reports.isEmpty()) R.string.safety_reports_empty else R.string.safety_reports_note),
        style = MaterialTheme.typography.bodyMedium,
        color = colors.textSecondary,
      )
      state.reports.forEach { item -> ReportCard(item, onDelete = { deleting = item.report.id }) }
      Spacer(Modifier.height(Spacing.xxl))
    }
  }
}

@Composable
private fun SafetyPerson.displayName(): String =
  name
    ?: stringResource(
      if (userId == TaskEntity.GUEST_OWNER_ID) R.string.safety_guest_person else R.string.safety_deleted_person
    )

@Composable
private fun ReportCard(item: SafetyReport, onDelete: () -> Unit) {
  val colors = FixTheme.colors
  val report = item.report
  val messages = report.reportedMessages()
  var showChat by rememberSaveable(report.id) { mutableStateOf(false) }
  SafetyCard {
    Row(verticalAlignment = Alignment.CenterVertically) {
      Text(
        ReportReason.fromStorage(report.reason).label(),
        style = MaterialTheme.typography.titleMedium,
        color = colors.textPrimary,
        modifier = Modifier.weight(1f),
      )
      Spacer(Modifier.width(Spacing.sm))
      Text(relativeTimeText(report.createdAt), style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
    }
    Spacer(Modifier.height(Spacing.xs))
    Text(
      stringResource(R.string.safety_report_about, item.about.displayName()),
      style = MaterialTheme.typography.bodyMedium,
      color = colors.textPrimary,
    )
    if (report.taskTitle.isNotBlank()) {
      Text(
        stringResource(R.string.safety_report_job, report.taskTitle),
        style = MaterialTheme.typography.bodyMedium,
        color = colors.textSecondary,
      )
    }
    if (report.details.isNotBlank()) {
      Spacer(Modifier.height(Spacing.sm))
      Text(report.details, style = MaterialTheme.typography.bodyMedium, color = colors.textPrimary)
    }
    if (showChat) {
      Spacer(Modifier.height(Spacing.sm))
      messages.forEach { message ->
        val fromCustomer = message.senderId == ChatRepository.SENDER_CUSTOMER
        Text(
          stringResource(if (fromCustomer) R.string.safety_chat_customer else R.string.safety_chat_helper, message.text),
          style = MaterialTheme.typography.bodySmall,
          color = colors.textSecondary,
        )
      }
    }
    Row {
      if (messages.isNotEmpty()) {
        TextButton(onClick = { showChat = !showChat }, modifier = Modifier.heightIn(min = MinTouchTarget)) {
          Text(
            stringResource(if (showChat) R.string.safety_hide_chat else R.string.safety_show_chat),
            color = colors.primary,
          )
        }
      }
      TextButton(onClick = onDelete, modifier = Modifier.heightIn(min = MinTouchTarget)) {
        Text(stringResource(R.string.safety_delete_report), color = colors.danger)
      }
    }
  }
}

@Composable
private fun Section(title: String) {
  Spacer(Modifier.height(Spacing.xl))
  SectionHeader(title = title)
  Spacer(Modifier.height(Spacing.sm))
}

@Composable
private fun SafetyCard(content: @Composable ColumnScope.() -> Unit) {
  val colors = FixTheme.colors
  Surface(
    shape = RoundedCornerShape(Radius.lg),
    color = colors.surface,
    border = BorderStroke(1.dp, colors.border),
    modifier = Modifier.fillMaxWidth().padding(top = Spacing.sm),
  ) {
    Column(modifier = Modifier.padding(Spacing.lg), content = content)
  }
}

@Composable
private fun ConfirmDialog(title: String, body: String, confirm: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
  val colors = FixTheme.colors
  AppDialog(
    onDismissRequest = onDismiss,
    title = { Text(title, fontWeight = FontWeight.SemiBold) },
    text = { Text(body) },
    confirmButton = {
      TextButton(onClick = onConfirm) { Text(confirm, color = colors.danger, fontWeight = FontWeight.SemiBold) }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text(stringResource(R.string.update_action_cancel), color = colors.textSecondary)
      }
    },
  )
}
