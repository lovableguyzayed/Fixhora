package com.example

import com.example.ui.screens.taskflow.*
import java.util.Calendar
import org.junit.Assert.*
import org.junit.Test

class TaskTimeTest {
  private val now = Calendar.getInstance().apply { set(2026, Calendar.DECEMBER, 31, 23, 50) }.time

  @Test
  fun daysCrossTheYear() {
    assertEquals("2026-12-31", dayFromToday(0, now))
    assertEquals("2027-01-01", dayFromToday(1, now))
    assertTrue(isPastDay("2026-12-30", now))
    assertFalse(isPastDay("2026-12-31", now))
  }

  @Test
  fun whenTextReadsNaturally() {
    assertEquals("Today", whenText("2026-12-31", "any", now))
    assertEquals("Tomorrow, Morning", whenText("2027-01-01", "morning", now))
    assertEquals("15 Jan, Evening", whenText("2027-01-15", "evening", now))
    assertEquals("Time not set", whenText("", "morning", now))
  }

  @Test
  fun pickerDayDoesNotShift() = assertEquals("2027-01-15", dayFromPicker(1799971200000L))

  @Test
  fun mobileNumbers() {
    assertEquals("9876543210", cleanMobile("+91 98765 43210"))
    assertEquals("9876543210", cleanMobile("09876543210"))
    assertEquals("9198765432", cleanMobile("9198765432"))
    assertTrue(isValidMobile("9876543210"))
    assertFalse(isValidMobile("1234567890"))
    assertFalse(isValidMobile("98765"))
  }

  @Test
  fun emptyTaskCannotBePosted() {
    val full = TaskDraftState(
      categoryId = "repairs", locationQuery = "Aliganj", descriptionTitle = "Nal", neededOn = dayFromToday(1),
      customerName = "Asha", customerPhone = "9876543210"
    )
    assertEquals(6, TaskDraftState().missingFields().size)
    assertTrue(full.missingFields().isEmpty())
    assertEquals(listOf("day"), full.copy(neededOn = "2020-01-01").missingFields())
  }
}
