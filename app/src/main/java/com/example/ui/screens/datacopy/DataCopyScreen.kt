package com.example.ui.screens.datacopy

import android.content.ActivityNotFoundException
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.backup.CopyContents
import com.example.ui.components.AppDialog
import com.example.ui.components.FixButton
import com.example.ui.components.FixButtonStyle
import com.example.ui.components.FixTopBar
import com.example.ui.screens.auth.AuthTextField
import com.example.ui.screens.auth.message
import com.example.ui.theme.FixTheme
import com.example.ui.theme.Radius
import com.example.ui.theme.Spacing
import com.example.util.Validators
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** The type of a file no other app claims to understand. */
private const val COPY_MIME_TYPE = "application/octet-stream"

/** Offered as the file's name. In digits that sort, so the newest copy is the last in the folder. */
private fun copyFileName(): String = "FixoraX-${SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())}.fixorax"

/**
 * Saving everything in the app to a file, and bringing it back.
 *
 * [onBroughtBack] runs once the user has read that the data in the app has changed: every screen
 * opened before that shows people and tasks that may no longer be there.
 */
@Composable
fun DataCopyScreen(viewModel: DataCopyViewModel, onBack: () -> Unit, onBroughtBack: (signedIn: Boolean) -> Unit) {
  val state by viewModel.state.collectAsStateWithLifecycle()
  var puttingBack by rememberSaveable { mutableStateOf(false) }

  val saver =
    rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(COPY_MIME_TYPE), viewModel::saveTo)
  // Any type: file apps disagree about what a name they do not know is.
  val chooser = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument(), viewModel::choose)

  fun orSayNoFileApp(launch: () -> Unit) {
    try {
      launch()
    } catch (e: ActivityNotFoundException) {
      viewModel.onNoFileApp()
    }
  }

  LaunchedEffect(state.askWhere) {
    if (state.askWhere) {
      viewModel.onAskedWhere()
      orSayNoFileApp { saver.launch(copyFileName()) }
    }
  }

  // Leaving would stop the work halfway. It is over in seconds.
  BackHandler(enabled = state.isBusy) {}

  Column(modifier = Modifier.fillMaxSize().background(FixTheme.colors.background).systemBarsPadding().imePadding()) {
    FixTopBar(title = stringResource(R.string.data_title), onBack = { if (!state.isBusy) onBack() })
    Column(
      modifier =
        Modifier.fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = Spacing.xl, vertical = Spacing.sm)
    ) {
      // One password at a time: beside a chosen file, these fields look like the place for its own.
      if (!state.fileChosen) {
        SaveCard(state, viewModel)
        Spacer(Modifier.height(Spacing.lg))
      }
      BringBackCard(state, viewModel, onChoose = { orSayNoFileApp { chooser.launch(arrayOf("*/*")) } })
      state.replacedAt?.let { replacedAt ->
        Spacer(Modifier.height(Spacing.lg))
        DataCard(R.string.data_replaced_title, stringResource(R.string.data_replaced_body, dateText(replacedAt))) {
          FixButton(
            text = stringResource(R.string.data_replaced_action),
            onClick = { puttingBack = true },
            style = FixButtonStyle.SECONDARY,
            enabled = !state.isBusy,
            isLoading = state.work == DataCopyWork.PUTTING_BACK,
          )
        }
      }
      Spacer(Modifier.height(Spacing.xxl))
    }
  }

  if (puttingBack) {
    val colors = FixTheme.colors
    AppDialog(
      onDismissRequest = { puttingBack = false },
      title = { Text(stringResource(R.string.data_replaced_question), fontWeight = FontWeight.SemiBold) },
      text = { Text(stringResource(R.string.data_replaced_warning)) },
      confirmButton = {
        TextButton(
          onClick = {
            puttingBack = false
            viewModel.putReplacedBack()
          }
        ) {
          Text(stringResource(R.string.data_replaced_action), color = colors.primary, fontWeight = FontWeight.SemiBold)
        }
      },
      dismissButton = {
        TextButton(onClick = { puttingBack = false }) {
          Text(stringResource(R.string.update_action_cancel), color = colors.textSecondary)
        }
      },
    )
  }

  state.outcome?.let { outcome ->
    OutcomeDialog(outcome) {
      viewModel.dismissOutcome()
      when (outcome) {
        DataCopyOutcome.BROUGHT_BACK -> onBroughtBack(true)
        DataCopyOutcome.BROUGHT_BACK_SIGN_IN -> onBroughtBack(false)
        else -> Unit
      }
    }
  }
}

@Composable
private fun SaveCard(state: DataCopyUiState, viewModel: DataCopyViewModel) {
  val context = LocalContext.current
  val focus = LocalFocusManager.current
  DataCard(R.string.data_save_title, stringResource(R.string.data_save_body)) {
    Text(
      stringResource(R.string.data_save_password),
      style = MaterialTheme.typography.bodyMedium,
      fontWeight = FontWeight.SemiBold,
      color = FixTheme.colors.textPrimary,
    )
    Spacer(Modifier.height(Spacing.md))
    PasswordField(
      value = state.password,
      onValueChange = viewModel::onPasswordChange,
      label = R.string.data_file_password,
      error = state.passwordError?.message(context, R.string.label_password),
      supportingText = stringResource(R.string.password_requirement, Validators.MIN_PASSWORD_LENGTH),
      imeAction = ImeAction.Next,
      onImeAction = { focus.moveFocus(FocusDirection.Down) },
      enabled = !state.isBusy,
    )
    Spacer(Modifier.height(Spacing.md))
    val save = {
      focus.clearFocus()
      viewModel.prepare()
    }
    PasswordField(
      value = state.confirmation,
      onValueChange = viewModel::onConfirmationChange,
      label = R.string.field_confirm_password,
      error = state.confirmationError?.message(context, R.string.label_confirmation),
      onImeAction = save,
      enabled = !state.isBusy,
    )
    Spacer(Modifier.height(Spacing.md))
    FixButton(
      text = stringResource(R.string.data_save_title),
      onClick = save,
      enabled = !state.isBusy,
      isLoading = state.work == DataCopyWork.SAVING,
    )
  }
}

@Composable
private fun BringBackCard(state: DataCopyUiState, viewModel: DataCopyViewModel, onChoose: () -> Unit) {
  val focus = LocalFocusManager.current
  val found = state.found
  val current = state.current
  val body =
    when {
      !state.fileChosen -> R.string.data_bring_body
      found == null -> R.string.data_bring_password
      else -> R.string.data_bring_compare
    }
  DataCard(R.string.data_bring_title, stringResource(body)) {
    when {
      !state.fileChosen ->
        FixButton(
          text = stringResource(R.string.data_choose),
          onClick = onChoose,
          style = FixButtonStyle.SECONDARY,
          enabled = !state.isBusy,
        )
      found == null || current == null -> {
        val unlock = {
          focus.clearFocus()
          viewModel.unlock()
        }
        PasswordField(
          value = state.filePassword,
          onValueChange = viewModel::onFilePasswordChange,
          label = R.string.data_file_password,
          error = if (state.cannotUnlock) stringResource(R.string.data_cannot_open) else null,
          onImeAction = unlock,
          enabled = !state.isBusy,
        )
        Spacer(Modifier.height(Spacing.md))
        FixButton(
          text = stringResource(R.string.data_open),
          onClick = unlock,
          enabled = state.filePassword.isNotEmpty() && !state.isBusy,
          isLoading = state.work == DataCopyWork.BRINGING_BACK,
        )
        CancelButton(enabled = !state.isBusy, onClick = viewModel::forgetFile)
      }
      else -> {
        ContentsLine(stringResource(R.string.data_found, dateText(found.createdAt)), found)
        Spacer(Modifier.height(Spacing.md))
        ContentsLine(stringResource(R.string.data_current), current)
        Spacer(Modifier.height(Spacing.md))
        Text(
          stringResource(R.string.data_bring_warning),
          style = MaterialTheme.typography.bodyMedium,
          color = FixTheme.colors.textPrimary,
        )
        Spacer(Modifier.height(Spacing.md))
        FixButton(
          text = stringResource(R.string.data_bring_action),
          onClick = viewModel::bringBack,
          enabled = !state.isBusy,
          isLoading = state.work == DataCopyWork.BRINGING_BACK,
        )
        CancelButton(enabled = !state.isBusy, onClick = viewModel::forgetFile)
      }
    }
  }
}

@Composable
private fun CancelButton(enabled: Boolean, onClick: () -> Unit) {
  Spacer(Modifier.height(Spacing.sm))
  FixButton(
    text = stringResource(R.string.update_action_cancel),
    onClick = onClick,
    style = FixButtonStyle.SECONDARY,
    enabled = enabled,
  )
}

@Composable
private fun ContentsLine(label: String, contents: CopyContents) {
  Text(label, style = MaterialTheme.typography.bodySmall, color = FixTheme.colors.textSecondary)
  Text(
    pluralStringResource(R.plurals.data_tasks, contents.tasks, contents.tasks) +
      " · " +
      pluralStringResource(R.plurals.data_accounts, contents.accounts, contents.accounts),
    style = MaterialTheme.typography.titleMedium,
    color = FixTheme.colors.textPrimary,
  )
}

@Composable
private fun PasswordField(
  value: String,
  onValueChange: (String) -> Unit,
  @StringRes label: Int,
  error: String?,
  onImeAction: () -> Unit,
  enabled: Boolean,
  supportingText: String? = null,
  imeAction: ImeAction = ImeAction.Done,
) {
  var visible by rememberSaveable { mutableStateOf(false) }
  AuthTextField(
    value = value,
    onValueChange = onValueChange,
    label = stringResource(label),
    leadingIcon = Icons.Default.Lock,
    error = error,
    supportingText = supportingText,
    keyboardType = KeyboardType.Password,
    imeAction = imeAction,
    onImeAction = onImeAction,
    enabled = enabled,
    visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
    trailingIcon = {
      IconButton(onClick = { visible = !visible }) {
        Icon(
          if (visible) Icons.Outlined.Visibility else Icons.Outlined.VisibilityOff,
          contentDescription = stringResource(if (visible) R.string.cd_hide_password else R.string.cd_show_password),
        )
      }
    },
  )
}

@Composable
private fun DataCard(@StringRes title: Int, body: String, content: @Composable ColumnScope.() -> Unit) {
  val colors = FixTheme.colors
  Surface(
    shape = RoundedCornerShape(Radius.lg),
    color = colors.surface,
    border = BorderStroke(1.dp, colors.border),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(modifier = Modifier.padding(Spacing.lg)) {
      Text(
        stringResource(title),
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.SemiBold,
        color = colors.textPrimary,
      )
      Spacer(Modifier.height(Spacing.xs))
      Text(body, style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary)
      Spacer(Modifier.height(Spacing.lg))
      content()
    }
  }
}

@Composable
private fun OutcomeDialog(outcome: DataCopyOutcome, onDismiss: () -> Unit) {
  val (title, body) =
    when (outcome) {
      DataCopyOutcome.SAVED -> R.string.data_saved to R.string.data_saved_body
      DataCopyOutcome.NOT_SAVED -> R.string.data_not_saved to R.string.data_not_saved_body
      DataCopyOutcome.BROUGHT_BACK -> R.string.data_back to R.string.data_back_body
      DataCopyOutcome.BROUGHT_BACK_SIGN_IN -> R.string.data_back to R.string.data_back_sign_in
      DataCopyOutcome.NOT_BROUGHT_BACK -> R.string.data_not_back to R.string.data_not_back_body
      DataCopyOutcome.NOT_A_COPY -> R.string.data_not_a_copy to R.string.data_not_a_copy_body
      DataCopyOutcome.TOO_NEW -> R.string.data_too_new to R.string.data_too_new_body
      DataCopyOutcome.NO_FILE_APP -> R.string.data_no_file_app to R.string.data_no_file_app_body
    }
  AppDialog(
    onDismissRequest = onDismiss,
    title = { Text(stringResource(title), fontWeight = FontWeight.SemiBold) },
    text = { Text(stringResource(body)) },
    confirmButton = {
      TextButton(onClick = onDismiss) {
        Text(stringResource(R.string.update_action_ok), color = FixTheme.colors.primary, fontWeight = FontWeight.SemiBold)
      }
    },
  )
}

@Composable
private fun dateText(at: Long): String =
  DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, LocalConfiguration.current.locales[0]).format(Date(at))
