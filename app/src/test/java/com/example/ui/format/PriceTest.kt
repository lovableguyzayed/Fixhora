package com.example.ui.format

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PriceTest {

  @Test
  fun `amounts are grouped the Indian way`() {
    assertEquals("₹0", rupees(0))
    assertEquals("₹999", rupees(999))
    assertEquals("₹1,000", rupees(1_000))
    assertEquals("₹12,500", rupees(12_500))
    assertEquals("₹1,25,000", rupees(125_000))
    assertEquals("₹99,99,999", rupees(9_999_999))
    assertEquals("₹1,23,45,678", rupees(12_345_678L))
  }

  @Test
  fun `only a whole amount above zero is a price`() {
    assertEquals(600, parsePrice(" 600 "))
    assertNull(parsePrice(""))
    assertNull(parsePrice("0"))
    assertNull(parsePrice("6.5"))
    assertNull(parsePrice("99999999"))
  }
}
