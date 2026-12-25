package com.example.ui.format

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What a stranger may read about where a customer lives. Every open job is shown to every helper,
 * so whatever [publicArea] returns is public.
 */
class AddressPrivacyTest {

  @Test
  fun `an address filled in from the phone is cut down to its area`() {
    assertEquals(
      "Sector 62, Noida, Uttar Pradesh 201309",
      publicArea("H-No 42, Block B, Sector 62, Noida, Uttar Pradesh 201309, India"),
    )
    assertEquals(
      "HSR Layout, Bengaluru, Karnataka 560102",
      publicArea("17, 12th Main Road, HSR Layout, Bengaluru, Karnataka 560102, India"),
    )
  }

  @Test
  fun `a short address does not let the door number through`() {
    assertEquals("Indore, Madhya Pradesh 452001", publicArea("42 MG Road, Indore, Madhya Pradesh 452001, India"))
    assertEquals("Noida, Uttar Pradesh", publicArea("B-204, Noida, Uttar Pradesh"))
    assertEquals("Aundh, Pune", publicArea("Flat 3, Aundh, Pune"))
    assertEquals("Noida", publicArea("H-No 42, Noida"))
    assertEquals("Noida", publicArea("H.No. 42, Noida"))
    assertEquals("Jaipur, Rajasthan", publicArea("मकान 12, Jaipur, Rajasthan"))
    assertEquals("Lucknow, Uttar Pradesh 226010", publicArea("VX2M+4Q, Lucknow, Uttar Pradesh 226010, India"))
  }

  @Test
  fun `area names that contain numbers are kept`() {
    assertEquals("Sector 18, Noida", publicArea("Sector 18, Noida"))
    assertEquals("12th Main, Bengaluru", publicArea("12th Main, Bengaluru"))
    assertEquals("Salt Lake, Kolkata, West Bengal 700091", publicArea("Salt Lake, Kolkata, West Bengal 700091"))
  }

  @Test
  fun `a single unbroken line is left alone, and nothing becomes nothing`() {
    assertEquals("Laxmi Nagar", publicArea("  Laxmi Nagar "))
    assertEquals("", publicArea(""))
    assertEquals("", publicArea("  "))
  }

  @Test
  fun `showing the area of an area changes nothing`() {
    val once = publicArea("H-No 42, Block B, Sector 62, Noida, Uttar Pradesh 201309, India")
    assertEquals(once, publicArea(once))
  }

  /** These cannot be cut down, so the customer is told before posting. */
  @Test
  fun `an address that may still show the home is noticed`() {
    listOf(
        "H-No 42 Kavi Nagar Ghaziabad",
        "42 MG Road",
        "मकान 12 जयपुर",
        "Kavi Nagar gali 5 near temple Ghaziabad",
        "Kavi Nagar, H-No 42, Ghaziabad",
      )
      .forEach { assertTrue(it, mayShowHome(it)) }
  }

  @Test
  fun `an area is not mistaken for a home`() {
    listOf(
        "",
        "Ghaziabad",
        "Sector 62 Noida",
        "Sector 62, Noida",
        "12th Main, Bengaluru",
        "Kavi Nagar Ghaziabad Uttar Pradesh 201002",
        "Noida, UP 201309",
        "H-No 42, Block B, Sector 62, Noida, Uttar Pradesh 201309, India",
      )
      .forEach { assertFalse(it, mayShowHome(it)) }
  }

  /** About a kilometre, and the same every time: random offsets would average out to the home. */
  @Test
  fun `a coordinate is rounded to the area`() {
    assertEquals(28.63, approximateCoordinate(28.62711), 0.0)
    assertEquals(77.37, approximateCoordinate(77.36512), 0.0)
    assertEquals(approximateCoordinate(28.62711), approximateCoordinate(28.6281), 0.0)
  }
}
