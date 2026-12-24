package com.example.ui.screens.legal

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.data.session.AppLanguage
import com.example.ui.i18n.LocalizedContent
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * The two pages the signup checkbox has always claimed to point at.
 *
 * `AuthViewModel.submitSignUp` sets `termsNotAccepted` and refuses to create an account until the
 * box is ticked, and the welcome screen states that continuing means agreeing to a Terms of Service
 * and a Privacy Policy. Neither document existed — not as a screen, not as a URL, not as a file in
 * the repository. These tests exist so that cannot silently become true again: a page that fails to
 * render, or a back button wired to nothing, is the same broken promise as having no page at all.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class LegalScreensTest {

  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  @Test
  fun `the privacy policy renders and its central promise is on the page`() {
    compose.setContent {
      LocalizedContent(AppLanguage.ENGLISH) { PrivacyPolicyScreen(onBack = {}) }
    }

    compose.onNodeWithText("Privacy Policy").assertIsDisplayed()
    compose
      .onNodeWithText("Short version: your information never leaves this phone.")
      .assertIsDisplayed()
  }

  @Test
  fun `the terms render and say plainly that nobody is dispatched`() {
    compose.setContent {
      LocalizedContent(AppLanguage.ENGLISH) { TermsOfServiceScreen(onBack = {}) }
    }

    compose.onNodeWithText("Terms of Service").assertIsDisplayed()
    compose.onNodeWithText("No real workers").performScrollTo().assertIsDisplayed()
  }

  /**
   * Both pages are reached by `navigate`, so the only way out is this button. A page the user
   * cannot leave is worse than no page: it strands them mid-signup.
   */
  @Test
  fun `the back button reports the press`() {
    var backPresses = 0
    compose.setContent {
      LocalizedContent(AppLanguage.ENGLISH) { PrivacyPolicyScreen(onBack = { backPresses++ }) }
    }

    compose.onNodeWithContentDescription("Go back").performClick()
    compose.waitForIdle()

    assertEquals(1, backPresses)
  }

  /** Hindi, because a policy nobody can read is not a policy. */
  @Test
  fun `the privacy policy renders in Hindi`() {
    compose.setContent { LocalizedContent(AppLanguage.HINDI) { PrivacyPolicyScreen(onBack = {}) } }

    compose.onNodeWithText("गोपनीयता नीति").assertIsDisplayed()
    compose.onNodeWithText("आपका पासवर्ड").performScrollTo().assertIsDisplayed()
  }
}
