package com.example.ui.screens.auth

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.data.session.AppLanguage
import com.example.data.session.phoneLanguage
import com.example.ui.i18n.LocalizedContent
import com.example.ui.theme.MyApplicationTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Someone who reads only Hindi has to be able to say so before the first form. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class WelcomeLanguageTest {

  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  @Test
  fun `welcome changes language on the spot, and back`() {
    var language by mutableStateOf(AppLanguage.ENGLISH)
    compose.setContent {
      LocalizedContent(language) {
        MyApplicationTheme {
          WelcomeScreen(
            onSignInClick = {},
            onCreateAccountClick = {},
            onGuestClick = {},
            language = language,
            onLanguageChange = { language = it },
          )
        }
      }
    }
    compose.onNodeWithText("Get help. Give help.").assertExists()

    compose.onNodeWithText("हिंदी").performClick()

    compose.onNodeWithText("डेमो: सब कुछ इसी फ़ोन पर रहता है।").assertExists()
    compose.onNodeWithText("Get help. Give help.").assertDoesNotExist()
    compose.onNodeWithText("हिंदी").assertIsSelected()

    // Both names stay as they are, so a wrong tap can always be undone.
    compose.onNodeWithText("English").performClick()
    compose.onNodeWithText("Get help. Give help.").assertExists()
  }

  @Test
  @Config(qualifiers = "hi-rIN")
  fun `a phone set to Hindi is spoken to in Hindi`() {
    assertEquals(AppLanguage.HINDI, phoneLanguage())
  }
}
