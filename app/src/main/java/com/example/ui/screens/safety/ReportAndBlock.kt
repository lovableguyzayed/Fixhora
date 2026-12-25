package com.example.ui.screens.safety

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.repository.SafetyRepository
import com.example.data.room.ReportReason
import com.example.ui.components.AppDialog
import com.example.ui.components.FixButton
import com.example.ui.components.FixButtonStyle
import com.example.ui.components.PillChip
import com.example.ui.theme.FixTheme
import com.example.ui.theme.MinTouchTarget
import com.example.ui.theme.Radius
import com.example.ui.theme.Spacing
import com.example.util.EMERGENCY_NUMBER
import com.example.util.FRAUD_HELPLINE_NUMBER
import com.example.util.dial
import java.io.Serializable

/** Who a report or a block is about, and the job it comes from. Serializable so it survives rotation. */
data class SafetyTarget(
  val userId: String,
  /** Null for somebody without an account, who has given no name. */
  val name: String?,
  val taskId: Int,
  /** Whether the two have a job going, which blocking would end. */
  val activeJob: Boolean = false,
  /** Whether the job is the reporter's own; otherwise they are its helper. */
  val fromCustomer: Boolean = false,
) : Serializable

/** What was just done, for the dialog that says so. */
private data class SafetyOutcome(val name: String?, val reason: ReportReason?, val blocked: Boolean) : Serializable

@Composable
fun ReportReason.label(): String =
  stringResource(
    when (this) {
      ReportReason.RUDE -> R.string.safety_reason_rude
      ReportReason.MONEY -> R.string.safety_reason_money
      ReportReason.FAKE -> R.string.safety_reason_fake
      ReportReason.UNSAFE -> R.string.safety_reason_unsafe
      ReportReason.OTHER -> R.string.safety_reason_other
    }
  )

/**
 * The way to report or block somebody, in the same place on every screen that is about one person:
 * the top bar, where it stays in reach however long the chat is.
 */
@Composable
fun ReportAction(name: String?, onClick: () -> Unit, modifier: Modifier = Modifier, tint: Color = FixTheme.colors.textSecondary) {
  val description = stringResource(R.string.cd_safety_action, name ?: stringResource(R.string.safety_this_person))
  TextButton(onClick = onClick, modifier = modifier.heightIn(min = MinTouchTarget).semantics { contentDescription = description }) {
    Icon(Icons.Outlined.Flag, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
    Spacer(Modifier.width(Spacing.xs))
    Text(
      stringResource(R.string.safety_action),
      style = MaterialTheme.typography.labelLarge,
      color = tint,
      modifier = Modifier.clearAndSetSemantics {},
    )
  }
}

/**
 * Asks what happened, then says what was done about it.
 *
 * Hosted by each side's container rather than by the screen the button is on: blocking somebody
 * closes that screen, and the answer has to outlive it.
 */
@Composable
fun ReportAndBlockDialogs(
  target: SafetyTarget?,
  onDismiss: () -> Unit,
  onSubmit: (target: SafetyTarget, reason: ReportReason?, details: String, block: Boolean) -> Unit,
) {
  var outcome by rememberSaveable { mutableStateOf<SafetyOutcome?>(null) }
  if (target != null) {
    ReportDialog(
      target = target,
      onDismiss = onDismiss,
      onSubmit = { reason, details, block ->
        outcome = SafetyOutcome(target.name, reason, block)
        onSubmit(target, reason, details, block)
        onDismiss()
      },
    )
  }
  outcome?.let { SafetyDoneDialog(it, onDismiss = { outcome = null }) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReportDialog(
  target: SafetyTarget,
  onDismiss: () -> Unit,
  onSubmit: (reason: ReportReason?, details: String, block: Boolean) -> Unit,
) {
  val colors = FixTheme.colors
  val canBlock = SafetyRepository.canBlock(target.userId)
  var reason by rememberSaveable { mutableStateOf<ReportReason?>(null) }
  var details by rememberSaveable { mutableStateOf("") }
  var addingDetails by rememberSaveable { mutableStateOf(false) }
  // Off until chosen: with a job under way it takes the job back, and that cannot be undone.
  var block by rememberSaveable { mutableStateOf(false) }

  AppDialog(
    onDismissRequest = onDismiss,
    title = {
      val name = target.name ?: stringResource(R.string.safety_this_person)
      Text(
        stringResource(if (canBlock) R.string.safety_title_block else R.string.safety_title_report, name),
        fontWeight = FontWeight.SemiBold,
      )
    },
    text = {
      Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
        Text(
          stringResource(R.string.safety_reason_label),
          style = MaterialTheme.typography.titleSmall,
          color = colors.textPrimary,
        )
        Spacer(Modifier.height(Spacing.sm))
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
          verticalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
          ReportReason.entries.forEach { option ->
            PillChip(
              text = option.label(),
              selected = reason == option,
              onClick = { reason = if (reason == option) null else option },
            )
          }
        }
        // Asked for, not shown: one tap says enough, and an empty box looks like something to fill in.
        if (reason != null && !addingDetails) {
          TextButton(onClick = { addingDetails = true }, modifier = Modifier.heightIn(min = MinTouchTarget)) {
            Text(stringResource(R.string.safety_details_add), color = colors.primary)
          }
        } else if (reason != null) {
          Spacer(Modifier.height(Spacing.md))
          OutlinedTextField(
            value = details,
            onValueChange = { details = it.take(SafetyRepository.MAX_DETAILS_LENGTH) },
            placeholder = { Text(stringResource(R.string.safety_details_hint)) },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(Radius.md),
            maxLines = 4,
          )
        }
        Spacer(Modifier.height(Spacing.md))
        if (canBlock) {
          BlockChoice(target = target, checked = block, onChange = { block = it })
        } else {
          Text(stringResource(R.string.safety_cannot_block), style = MaterialTheme.typography.bodySmall)
        }
      }
    },
    confirmButton = {
      val enabled = reason != null || block
      TextButton(onClick = { onSubmit(reason, details, block) }, enabled = enabled) {
        Text(
          stringResource(
            when {
              reason != null && block -> R.string.safety_submit_both
              block -> R.string.safety_submit_block
              else -> R.string.safety_submit_report
            }
          ),
          color = if (enabled) colors.danger else colors.textMuted,
          fontWeight = FontWeight.SemiBold,
        )
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text(stringResource(R.string.update_action_cancel), color = colors.textSecondary)
      }
    },
  )
}

@Composable
private fun BlockChoice(target: SafetyTarget, checked: Boolean, onChange: (Boolean) -> Unit) {
  val colors = FixTheme.colors
  Row(
    modifier =
      Modifier.fillMaxWidth()
        .clip(RoundedCornerShape(Radius.sm))
        .toggleable(value = checked, role = Role.Checkbox, onValueChange = onChange)
        .heightIn(min = MinTouchTarget),
    verticalAlignment = Alignment.Top,
  ) {
    Checkbox(
      checked = checked,
      onCheckedChange = null,
      colors = CheckboxDefaults.colors(checkedColor = colors.primary, uncheckedColor = colors.textSecondary),
    )
    Spacer(Modifier.width(Spacing.md))
    Column {
      Text(
        stringResource(R.string.safety_block_label, target.name ?: stringResource(R.string.safety_this_person)),
        style = MaterialTheme.typography.titleSmall,
        color = colors.textPrimary,
      )
      Text(stringResource(R.string.safety_block_body), style = MaterialTheme.typography.bodySmall)
      if (checked && target.activeJob) {
        Spacer(Modifier.height(Spacing.xs))
        Text(
          stringResource(
            if (target.fromCustomer) R.string.safety_block_active_customer else R.string.safety_block_active_helper
          ),
          style = MaterialTheme.typography.bodySmall,
          fontWeight = FontWeight.SemiBold,
          color = colors.textPrimary,
        )
      }
    }
  }
}

/** Says what was done and, just as plainly, what was not: nobody has been told, so who to call is here. */
@Composable
private fun SafetyDoneDialog(outcome: SafetyOutcome, onDismiss: () -> Unit) {
  val name = outcome.name ?: stringResource(R.string.safety_this_person)
  AppDialog(
    onDismissRequest = onDismiss,
    title = {
      Text(
        when {
          outcome.reason != null && outcome.blocked -> stringResource(R.string.safety_done_both, name)
          outcome.blocked -> stringResource(R.string.safety_done_block, name)
          else -> stringResource(R.string.safety_done_report)
        },
        fontWeight = FontWeight.SemiBold,
      )
    },
    text = {
      Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
        if (outcome.reason != null) {
          Text(stringResource(R.string.safety_done_report_body))
          Spacer(Modifier.height(Spacing.md))
        }
        if (outcome.blocked) {
          Text(stringResource(R.string.safety_done_block_body))
          Spacer(Modifier.height(Spacing.md))
        }
        HelplineButtons(fraud = outcome.reason == ReportReason.MONEY)
      }
    },
    confirmButton = {
      TextButton(onClick = onDismiss) {
        Text(stringResource(R.string.update_action_ok), color = FixTheme.colors.primary, fontWeight = FontWeight.SemiBold)
      }
    },
  )
}

/** The numbers that do reach somebody. They open the dialler; the person still presses call. */
@Composable
fun HelplineButtons(fraud: Boolean, modifier: Modifier = Modifier) {
  val context = LocalContext.current
  val colors = FixTheme.colors
  Column(modifier = modifier.fillMaxWidth()) {
    Text(stringResource(R.string.safety_danger), style = MaterialTheme.typography.bodyMedium, color = colors.textPrimary)
    Spacer(Modifier.height(Spacing.sm))
    HelplineButton(stringResource(R.string.safety_call_emergency, EMERGENCY_NUMBER)) { context.dial(EMERGENCY_NUMBER) }
    if (fraud) {
      Spacer(Modifier.height(Spacing.md))
      Text(stringResource(R.string.safety_fraud), style = MaterialTheme.typography.bodyMedium, color = colors.textPrimary)
      Spacer(Modifier.height(Spacing.sm))
      HelplineButton(stringResource(R.string.safety_call_fraud, FRAUD_HELPLINE_NUMBER)) {
        context.dial(FRAUD_HELPLINE_NUMBER)
      }
    }
  }
}

@Composable
private fun HelplineButton(text: String, onClick: () -> Unit) {
  FixButton(text = text, onClick = onClick, style = FixButtonStyle.SECONDARY)
}
