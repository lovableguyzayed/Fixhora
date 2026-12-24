package com.example.ui.components

import androidx.compose.material3.AlertDialog
import androidx.compose.runtime.Composable
import com.example.ui.i18n.InAppLanguage
import com.example.ui.theme.FixTheme

/**
 * The app's dialog. Use it instead of Material's [AlertDialog].
 *
 * A dialog is drawn in a window of its own, and there Compose starts again from the phone's
 * language. With the app set to Hindi every dialog was in English, including the ones that ask
 * before deleting something. Each part is put back into the app's language here.
 */
@Composable
fun AppDialog(
  onDismissRequest: () -> Unit,
  confirmButton: @Composable () -> Unit,
  dismissButton: (@Composable () -> Unit)? = null,
  title: (@Composable () -> Unit)? = null,
  text: (@Composable () -> Unit)? = null,
) {
  val colors = FixTheme.colors
  AlertDialog(
    onDismissRequest = onDismissRequest,
    confirmButton = { InAppLanguage(confirmButton) },
    dismissButton = dismissButton?.let { { InAppLanguage(it) } },
    title = title?.let { { InAppLanguage(it) } },
    text = text?.let { { InAppLanguage(it) } },
    containerColor = colors.surface,
    titleContentColor = colors.textPrimary,
    textContentColor = colors.textSecondary,
  )
}
