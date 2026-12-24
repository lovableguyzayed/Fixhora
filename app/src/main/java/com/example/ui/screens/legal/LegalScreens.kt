package com.example.ui.screens.legal

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.FixTheme
import com.example.ui.theme.Radius
import com.example.ui.theme.Spacing

/**
 * One heading and one paragraph of a legal page.
 *
 * Held as resource ids rather than strings so the list can be a top-level `val`: the text is
 * resolved inside the composable, which is what lets the page follow the chosen language.
 */
private class LegalSection(@StringRes val titleRes: Int, @StringRes val bodyRes: Int)

/**
 * The privacy policy, and why it exists at all.
 *
 * `AuthViewModel.submitSignUp` refuses to create an account until the terms checkbox is ticked,
 * and the welcome screen states that continuing means agreeing to a policy — while no policy
 * existed anywhere in the app or the repository. That made the one thing the app asked every user
 * to accept the one thing it could not show them.
 *
 * Every claim on this page is a claim about the code, and each one is true of it: `UpdateRepository`
 * is the only class in the app that opens a connection, `PasswordHasher` stores a salted PBKDF2
 * hash, and `data_extraction_rules.xml` refuses both cloud backup and device transfer.
 */
@Composable
fun PrivacyPolicyScreen(onBack: () -> Unit) {
  LegalPage(
    titleRes = R.string.legal_privacy_title,
    summaryRes = R.string.legal_privacy_summary,
    sections = PRIVACY_SECTIONS,
    onBack = onBack,
  )
}

/**
 * The terms of service, which mostly consist of saying what this app is not.
 *
 * There is no backend, so nobody receives a posted task and nobody is dispatched. Saying that
 * plainly here costs nothing and is the only honest version.
 */
@Composable
fun TermsOfServiceScreen(onBack: () -> Unit) {
  LegalPage(
    titleRes = R.string.legal_terms_title,
    summaryRes = R.string.legal_terms_summary,
    sections = TERMS_SECTIONS,
    onBack = onBack,
  )
}

private val PRIVACY_SECTIONS =
  listOf(
    LegalSection(R.string.legal_privacy_s1_title, R.string.legal_privacy_s1_body),
    LegalSection(R.string.legal_privacy_s2_title, R.string.legal_privacy_s2_body),
    LegalSection(R.string.legal_privacy_s3_title, R.string.legal_privacy_s3_body),
    LegalSection(R.string.legal_privacy_s4_title, R.string.legal_privacy_s4_body),
    LegalSection(R.string.legal_privacy_s5_title, R.string.legal_privacy_s5_body),
    LegalSection(R.string.legal_privacy_s6_title, R.string.legal_privacy_s6_body),
    LegalSection(R.string.legal_privacy_s7_title, R.string.legal_privacy_s7_body),
  )

private val TERMS_SECTIONS =
  listOf(
    LegalSection(R.string.legal_terms_s1_title, R.string.legal_terms_s1_body),
    LegalSection(R.string.legal_terms_s2_title, R.string.legal_terms_s2_body),
    LegalSection(R.string.legal_terms_s3_title, R.string.legal_terms_s3_body),
    LegalSection(R.string.legal_terms_s4_title, R.string.legal_terms_s4_body),
    LegalSection(R.string.legal_terms_s5_title, R.string.legal_terms_s5_body),
  )

/**
 * The shared shape of both pages.
 *
 * Scrollable because the text is long on a small screen, and the one thing worse than a policy
 * nobody reads is a policy nobody can reach the end of.
 */
@Composable
private fun LegalPage(
  @StringRes titleRes: Int,
  @StringRes summaryRes: Int,
  sections: List<LegalSection>,
  onBack: () -> Unit,
) {
  Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
    IconButton(onClick = onBack, modifier = Modifier.padding(start = Spacing.sm, top = Spacing.sm)) {
      Icon(
        Icons.AutoMirrored.Filled.ArrowBack,
        contentDescription = stringResource(R.string.cd_go_back),
        tint = FixTheme.colors.textPrimary,
      )
    }

    Column(modifier = Modifier.padding(horizontal = Spacing.xl, vertical = Spacing.lg)) {
      Text(
        stringResource(titleRes),
        fontSize = 28.sp,
        fontWeight = FontWeight.Bold,
        color = FixTheme.colors.textPrimary,
      )

      Spacer(modifier = Modifier.height(Spacing.lg))

      Surface(
        color = FixTheme.colors.primary.copy(alpha = 0.08f),
        shape = RoundedCornerShape(Radius.md),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Text(
          stringResource(summaryRes),
          fontSize = 15.sp,
          fontWeight = FontWeight.Medium,
          color = FixTheme.colors.textPrimary,
          modifier = Modifier.padding(Spacing.md),
        )
      }

      sections.forEach { section ->
        Spacer(modifier = Modifier.height(Spacing.xl))
        Text(
          stringResource(section.titleRes),
          fontSize = 17.sp,
          fontWeight = FontWeight.SemiBold,
          color = FixTheme.colors.textPrimary,
        )
        Spacer(modifier = Modifier.height(Spacing.sm))
        Text(
          stringResource(section.bodyRes),
          fontSize = 15.sp,
          lineHeight = 23.sp,
          color = FixTheme.colors.textSecondary,
        )
      }

      Spacer(modifier = Modifier.height(Spacing.xxl))
    }
  }
}
