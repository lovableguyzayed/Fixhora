package com.example.ui.screens

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.ui.theme.MyApplicationTheme
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** A signed-in user whose phone is slow to say so must not be told they are signed out. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class SplashRouteTest {

  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  @Test
  fun `the splash waits for the session however long it takes`() {
    val session = CompletableDeferred<String>()
    val opened = mutableListOf<String>()
    compose.mainClock.autoAdvance = false
    compose.setContent { MyApplicationTheme { SplashRoute(resolveStart = { session.await() }, onReady = { opened += it }) } }

    compose.mainClock.advanceTimeBy(10_000)
    assertEquals("it guessed before it knew", emptyList<String>(), opened)

    session.complete("role_selection")
    compose.mainClock.advanceTimeBy(1_000)
    compose.waitForIdle()
    assertEquals(listOf("role_selection"), opened)
  }

  @Test
  fun `a session that is ready at once still lets the splash finish, and opens once`() {
    val opened = mutableListOf<String>()
    compose.setContent { MyApplicationTheme { SplashRoute(resolveStart = { "welcome" }, onReady = { opened += it }) } }

    compose.mainClock.advanceTimeBy(10_000)
    compose.waitForIdle()

    assertEquals(listOf("welcome"), opened)
  }
}
