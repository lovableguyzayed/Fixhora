package com.example.ui.screens.auth

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.components.FixCard
import com.example.ui.components.PillChip
import com.example.ui.screens.taskflow.StepTextField
import com.example.ui.screens.taskflow.dummyCategories
import com.example.ui.theme.*

@Composable
fun EditProfileScreen(viewModel: AuthViewModel, onSaved: () -> Unit, onBack: () -> Unit) {
  val state by viewModel.profile.collectAsState()
  // Localized by LocalizedContent, so validation messages honour the chosen language.
  val context = LocalContext.current
  val focusManager = LocalFocusManager.current

  LaunchedEffect(Unit) { viewModel.loadProfileFromSession() }

  LaunchedEffect(state.saved) {
    if (state.saved) onSaved()
  }

  AuthScreen(onBack = onBack) {
    AuthHeader(
      stringResource(R.string.settings_edit_profile),
      stringResource(R.string.profile_edit_subtitle),
      colors = Bento.Cream,
      icon = Icons.Default.Person,
    )
    Spacer(modifier = Modifier.height(Spacing.xxl))

    AuthTextField(
      value = state.fullName,
      onValueChange = { viewModel.onProfileFieldChange(fullName = it) },
      label = stringResource(R.string.field_full_name),
      leadingIcon = Icons.Default.Person,
      error = state.fullNameError?.message(context, R.string.label_full_name),
      keyboardType = KeyboardType.Text,
      imeAction = ImeAction.Done,
      onImeAction = { focusManager.clearFocus() },
      enabled = !state.isSubmitting,
    )
    Spacer(modifier = Modifier.height(Spacing.lg))

    // Not asked at sign-up, which stays short; a customer who never helps can ignore it.
    HelperDetails(
      skills = state.skills,
      about = state.about,
      enabled = !state.isSubmitting,
      onSkillsChange = { viewModel.onProfileFieldChange(skills = it) },
      onAboutChange = { viewModel.onProfileFieldChange(about = it) },
    )

    Spacer(modifier = Modifier.height(Spacing.xxl))
    SubmitButton(
      text = stringResource(R.string.action_save),
      isSubmitting = state.isSubmitting,
      onClick = { viewModel.submitProfile() },
    )
  }
}

/**
 * What a helper offers and a line about them, shown to a customer once they take the job. A
 * customer had no way to know who would turn up beyond a name.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HelperDetails(
  skills: Set<String>,
  about: String,
  enabled: Boolean,
  onSkillsChange: (Set<String>) -> Unit,
  onAboutChange: (String) -> Unit,
) {
  val colors = FixTheme.colors
  Text(stringResource(R.string.profile_skills_title), style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
  Spacer(modifier = Modifier.height(Spacing.xs))
  Text(stringResource(R.string.profile_skills_body), style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary)
  Spacer(modifier = Modifier.height(Spacing.md))
  FlowRow(
    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
    verticalArrangement = Arrangement.spacedBy(Spacing.sm),
  ) {
    dummyCategories.filter { it.id != "more" }.forEach { category ->
      val selected = category.id in skills
      PillChip(
        text = stringResource(category.titleRes),
        selected = selected,
        icon = if (selected) Icons.Default.Check else null,
        onClick = { if (enabled) onSkillsChange(if (selected) skills - category.id else skills + category.id) },
      )
    }
  }
  Spacer(modifier = Modifier.height(Spacing.lg))
  StepTextField(
    value = about,
    onValueChange = onAboutChange,
    label = stringResource(R.string.profile_about_label),
    placeholder = stringResource(R.string.profile_about_hint),
    singleLine = false,
    minLines = 2,
    maxLines = 4,
    supportingText = "${about.length} / ${AuthViewModel.MAX_ABOUT_LENGTH}",
    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
  )
}

/**
 * Asks for the permissions the app genuinely uses, through the real system dialogs.
 *
 * This screen used to describe permissions and then request nothing at all, so stringResource(R.string.action_allow) and stringResource(R.string.action_skip)
 * did exactly the same thing and location never worked.
 */
@Composable
fun PermissionRequestScreen(onPermissionsHandled: () -> Unit) {
  val context = LocalContext.current
  var locationGranted by remember { mutableStateOf(context.hasLocationPermission()) }
  var deniedPermanently by remember { mutableStateOf(false) }

  val launcher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
      results ->
      locationGranted = context.hasLocationPermission()
      // Android reports an immediate denial without showing a dialog once the user has chosen
      // stringResource(R.string.action_dont_ask_again), which is the only case where Settings is the honest next step.
      deniedPermanently = results.isNotEmpty() && results.values.none { it } && !locationGranted
    }

  // Notifications are no longer asked for: the app sends none, and the old card promised to "tell
  // you when someone accepts your task". It comes back when there is a server to send them.
  val allHandled = locationGranted

  Column(
    modifier =
      Modifier.fillMaxSize()
        .background(FixTheme.colors.background)
        .systemBarsPadding()
        .verticalScroll(rememberScrollState())
        .padding(horizontal = Spacing.xl),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Spacer(modifier = Modifier.height(Spacing.xl))
    AuthHeader(
      stringResource(R.string.perm_title),
      stringResource(R.string.perm_subtitle),
      colors = Bento.Mint,
      icon = Icons.Default.Shield,
    )
    Spacer(modifier = Modifier.height(Spacing.xl))

    PermissionRow(
      icon = Icons.Default.LocationOn,
      iconTint = FixTheme.colors.primary,
      background = FixTheme.colors.primarySurface,
      title = stringResource(R.string.perm_location_title),
      description = stringResource(R.string.perm_location_body),
      granted = locationGranted,
    )

    if (deniedPermanently) {
      Spacer(modifier = Modifier.height(Spacing.lg))
      FormErrorBanner(stringResource(R.string.perm_denied_notice))
    }

    Spacer(modifier = Modifier.height(Spacing.xxl))

    if (allHandled) {
      SubmitButton(text = stringResource(R.string.action_continue), isSubmitting = false, onClick = onPermissionsHandled)
    } else if (deniedPermanently) {
      SubmitButton(
        text = stringResource(R.string.action_open_settings),
        isSubmitting = false,
        onClick = { context.openAppSettings() },
      )
    } else {
      SubmitButton(
        text = stringResource(R.string.action_allow_permissions),
        isSubmitting = false,
        onClick = { launcher.launch(requiredPermissions()) },
      )
    }

    Spacer(modifier = Modifier.height(Spacing.xs))
    TextButton(onClick = onPermissionsHandled, modifier = Modifier.heightIn(min = MinTouchTarget)) {
      Text(
        if (allHandled) stringResource(R.string.action_skip) else stringResource(R.string.action_continue_without),
        style = MaterialTheme.typography.labelLarge,
        color = FixTheme.colors.textSecondary,
      )
    }
    Spacer(modifier = Modifier.height(Spacing.sm))
    Text(
      stringResource(R.string.perm_change_later),
      style = MaterialTheme.typography.bodySmall,
      color = FixTheme.colors.textSecondary,
      textAlign = TextAlign.Center,
    )
    Spacer(modifier = Modifier.height(Spacing.xl))
  }
}

/** One permission as a card: what it is, why it is asked for, and whether it is already granted. */
@Composable
private fun PermissionRow(
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  iconTint: androidx.compose.ui.graphics.Color,
  background: androidx.compose.ui.graphics.Color,
  title: String,
  description: String,
  granted: Boolean,
) {
  FixCard {
    Row(modifier = Modifier.padding(Spacing.lg), verticalAlignment = Alignment.CenterVertically) {
      Box(
        modifier = Modifier.size(48.dp).clip(RoundedCornerShape(Radius.md)).background(background),
        contentAlignment = Alignment.Center,
      ) {
        Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(26.dp))
      }
      Spacer(modifier = Modifier.width(Spacing.lg))
      Column(modifier = Modifier.weight(1f)) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = FixTheme.colors.textPrimary)
        Spacer(modifier = Modifier.height(2.dp))
        Text(description, style = MaterialTheme.typography.bodySmall, color = FixTheme.colors.textSecondary)
      }
      if (granted) {
        Spacer(modifier = Modifier.width(Spacing.sm))
        Icon(
          Icons.Default.CheckCircle,
          contentDescription = stringResource(R.string.perm_granted),
          tint = FixTheme.colors.success,
          modifier = Modifier.size(22.dp),
        )
      }
    }
  }
}

private fun requiredPermissions(): Array<String> =
  arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION)

private fun Context.hasLocationPermission(): Boolean =
  checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) ||
    checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)

private fun checkSelfPermission(context: Context, permission: String): Boolean =
  context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

private fun Context.openAppSettings() {
  startActivity(
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
      .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
  )
}
