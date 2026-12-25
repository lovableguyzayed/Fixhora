package com.example.ui.screens

import com.example.data.session.Session
import com.example.data.session.UserRole
import org.junit.Assert.assertEquals
import org.junit.Test

/** Where the app opens, and what "back" leads to from there. */
class StartStackTest {

  private fun open(userId: String?, role: UserRole?, guestTasksWaiting: Boolean = false) =
    startStack(Session(userId = userId, activeRole = role), guestTasksWaiting)

  @Test
  fun `somebody new starts at the welcome screen`() {
    assertEquals(listOf("welcome"), open(userId = null, role = null))
  }

  @Test
  fun `a signed-in user goes straight to the role they used last`() {
    assertEquals(listOf("role_selection", "task_flow"), open("me", UserRole.CUSTOMER))
    assertEquals(listOf("role_selection", "helper_flow"), open("me", UserRole.HELPER))
  }

  @Test
  fun `without a role yet, a signed-in user is asked for it`() {
    assertEquals(listOf("role_selection"), open("me", role = null))
  }

  @Test
  fun `a guest does too, with signing in still offered further back`() {
    assertEquals(listOf("welcome", "role_selection", "helper_flow"), open(userId = null, role = UserRole.HELPER))
  }

  @Test
  fun `an open question about guest tasks comes first`() {
    assertEquals(listOf("role_selection"), open("me", UserRole.CUSTOMER, guestTasksWaiting = true))
    assertEquals(listOf("role_selection"), open("me", role = null, guestTasksWaiting = true))
  }
}
