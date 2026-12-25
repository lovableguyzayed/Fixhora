package com.example.ui.screens.taskflow

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** Parts of the day the customer can pick. The id is what is saved. */
val dayParts = listOf(
    "any" to "Any time",
    "morning" to "Morning",
    "afternoon" to "Afternoon",
    "evening" to "Evening"
)

private fun isoFormat() = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { isLenient = false }

/** The saved form ("2026-01-31") of the day that is [offset] days after [now]. */
fun dayFromToday(offset: Int, now: Date = Date()): String {
    val calendar = Calendar.getInstance()
    calendar.time = now
    calendar.add(Calendar.DAY_OF_YEAR, offset)
    return isoFormat().format(calendar.time)
}

/** The date picker works in UTC, so its value has to be read in UTC to stay on the same day. */
fun dayFromPicker(utcMillis: Long): String =
    isoFormat().apply { timeZone = TimeZone.getTimeZone("UTC") }.format(Date(utcMillis))

fun isPastDay(day: String, now: Date = Date()): Boolean = day < dayFromToday(0, now)

/** Text such as "Tomorrow, Morning" or "31 Jan". */
fun whenText(day: String, dayPart: String, now: Date = Date()): String {
    if (day.isBlank()) return "Time not set"
    val dayText = when (day) {
        dayFromToday(0, now) -> "Today"
        dayFromToday(1, now) -> "Tomorrow"
        else -> runCatching { SimpleDateFormat("d MMM", Locale.US).format(isoFormat().parse(day)!!) }.getOrDefault(day)
    }
    val part = dayParts.find { it.first == dayPart && it.first != "any" }?.second
    return if (part == null) dayText else "$dayText, $part"
}

/** Ten digits starting with 6-9, as Indian mobile numbers are. */
fun isValidMobile(phone: String): Boolean = Regex("[6-9][0-9]{9}").matches(phone)

/** Keeps the ten digits of a typed or pasted number, dropping spaces and a leading +91 or 0. */
fun cleanMobile(typed: String): String {
    val digits = typed.filter { it in '0'..'9' }
    return when {
        digits.length > 10 && digits.startsWith("91") -> digits.drop(2)
        digits.length > 10 && digits.startsWith("0") -> digits.drop(1)
        else -> digits
    }.take(10)
}
