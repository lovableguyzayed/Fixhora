package com.example.ui.screens.helper

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import com.example.R
import com.example.data.room.TaskEntity
import com.example.ui.components.AppDialog
import com.example.ui.format.MAX_PRICE_DIGITS
import com.example.ui.format.parsePrice
import com.example.ui.format.priceText
import com.example.ui.screens.taskflow.StepTextField
import com.example.ui.theme.FixTheme
import com.example.ui.theme.Spacing

/**
 * Asks a helper what they want for [task]: with their offer, or, once the job is theirs ([taken]), as
 * a new price for the customer to agree to.
 */
@Composable
fun PriceDialog(
  task: TaskEntity,
  taken: Boolean,
  /** What they asked for before, so that changing it does not start from nothing. */
  current: Int?,
  onDismiss: () -> Unit,
  onSend: (Int) -> Unit,
) {
  val colors = FixTheme.colors
  var typed by rememberSaveable(task.id) { mutableStateOf(current?.toString().orEmpty()) }
  val price = parsePrice(typed)
  // Sending the same figure again would change nothing.
  val canSend = price != null && price != current
  AppDialog(
    onDismissRequest = onDismiss,
    title = {
      Text(
        stringResource(if (taken) R.string.price_change_title else R.string.price_offer_title),
        fontWeight = FontWeight.SemiBold,
      )
    },
    text = {
      Column {
        Text(stringResource(if (taken) R.string.price_change_body else R.string.price_offer_body))
        Spacer(Modifier.height(Spacing.md))
        Text(
          stringResource(if (task.agreedPrice != null) R.string.price_now else R.string.price_budget, priceText(task)),
          fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(Spacing.md))
        StepTextField(
          value = typed,
          onValueChange = { typed = it.filter(Char::isDigit).take(MAX_PRICE_DIGITS) },
          modifier = Modifier.fillMaxWidth(),
          label = stringResource(R.string.price_field),
          placeholder = stringResource(R.string.price_hint),
          prefix = "₹",
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
        )
      }
    },
    confirmButton = {
      TextButton(onClick = { price?.let(onSend) }, enabled = canSend) {
        Text(
          stringResource(if (taken) R.string.price_change_send else R.string.price_offer_send),
          color = if (canSend) colors.primary else colors.textSecondary,
          fontWeight = FontWeight.SemiBold,
        )
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text(stringResource(R.string.update_action_not_now), color = colors.textSecondary)
      }
    },
  )
}
