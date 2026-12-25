package com.example.ui.screens.helper

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import com.example.R
import com.example.data.room.TaskEntity
import com.example.ui.components.FixButton
import com.example.ui.components.FixTopBar
import com.example.ui.format.MAX_PRICE_DIGITS
import com.example.ui.format.parsePrice
import com.example.ui.format.priceText
import com.example.ui.screens.taskflow.StepTextField
import com.example.ui.theme.FixTheme
import com.example.ui.theme.Spacing

/**
 * Asks a helper what they want for a job: with their offer or, once the job is theirs, as a new price
 * for the customer to agree to. Closes by itself when there is nothing left to name a price for,
 * such as when somebody else was chosen in the meantime.
 */
@Composable
fun PriceScreen(taskId: Int, viewModel: HelperViewModel, onDone: () -> Unit) {
  // Null until the database has answered, which is not the same as the job being gone.
  val job by remember(viewModel, taskId) { viewModel.observeJob(taskId) }.collectAsState(initial = null)
  val view = job
  val task = view?.task
  val taken = view?.standing == JobStanding.TAKEN
  val open =
    when (view?.standing) {
      JobStanding.OPEN, JobStanding.OFFERED, JobStanding.DECLINED -> true
      JobStanding.TAKEN -> task?.status?.isActiveEngagement == true && !view.paid
      else -> false
    }
  LaunchedEffect(view != null, open) { if (view != null && !open) onDone() }

  Scaffold(
    topBar = {
      FixTopBar(
        title = stringResource(if (taken) R.string.price_change_title else R.string.price_offer_title),
        onBack = onDone,
      )
    },
    containerColor = FixTheme.colors.background,
  ) { padding ->
    if (view != null && task != null && open) {
      PriceForm(
        task = task,
        taken = taken,
        current = if (taken) task.agreedPrice else view.offerPrice,
        onSend = { price ->
          if (taken) viewModel.proposePrice(task, price) else viewModel.offerToHelp(task, price)
          onDone()
        },
        modifier = Modifier.padding(padding).consumeWindowInsets(padding),
      )
    }
  }
}

@Composable
private fun PriceForm(
  task: TaskEntity,
  taken: Boolean,
  /** What they asked for before, so that changing it does not start from nothing. */
  current: Int?,
  onSend: (Int) -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = FixTheme.colors
  var typed by rememberSaveable { mutableStateOf(current?.toString().orEmpty()) }
  val price = parsePrice(typed)
  Column(modifier = modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(Spacing.lg)) {
    Text(
      stringResource(if (taken) R.string.price_change_body else R.string.price_offer_body),
      style = MaterialTheme.typography.bodyLarge,
      color = colors.textSecondary,
    )
    Spacer(Modifier.height(Spacing.md))
    Text(
      stringResource(if (taken && task.agreedPrice != null) R.string.price_now else R.string.price_budget, priceText(task, showAgreed = taken)),
      style = MaterialTheme.typography.titleMedium,
      fontWeight = FontWeight.SemiBold,
      color = colors.textPrimary,
    )
    Spacer(Modifier.height(Spacing.lg))
    StepTextField(
      value = typed,
      onValueChange = { typed = it.filter(Char::isDigit).take(MAX_PRICE_DIGITS) },
      modifier = Modifier.fillMaxWidth(),
      label = stringResource(R.string.price_field),
      placeholder = stringResource(R.string.price_hint),
      prefix = "₹",
      keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
    )
    Spacer(Modifier.height(Spacing.lg))
    FixButton(
      text = stringResource(if (taken) R.string.price_change_send else R.string.price_offer_send),
      onClick = { price?.let(onSend) },
      // Sending the same figure again would change nothing.
      enabled = price != null && price != current,
      modifier = Modifier.fillMaxWidth(),
    )
  }
}
