package com.example.ui.format

import com.example.data.room.TaskEntity
import com.example.data.room.TaskStatus

/**
 * What a task's fields *mean*, without deciding what they say.
 *
 * Every function here returns a decision — "this is four hours old", "no budget was given" — and
 * the UI turns that into words. That split exists for two reasons:
 *
 * 1. **Plurals.** "1 min ago" and "5 mins ago" differ in English, and differ again in Hindi. Only
 *    `pluralStringResource` gets that right, and it needs the number, not a finished sentence.
 * 2. **Testability.** This file has no Android imports, so its tests run on a plain JVM in
 *    milliseconds. Returning `R.string` ids or resolved strings would have dragged the resource
 *    system in here for nothing.
 *
 * The tests that used to assert English wording now assert the decision, which is the part that
 * ever had bugs: a clock-skew case reading "in -3 minutes", a card claiming "10 mins ago" whatever
 * the age, "2.5 km away" for a distance nobody tracked.
 */

/** Owner id used by the debug seeder; see `DemoDataSeeder`. */
private const val DEMO_OWNER_ID = "demo"

private const val GUEST_OWNER_ID = "guest"

private const val MINUTE = 60_000L
private const val HOUR = 60 * MINUTE
private const val DAY = 24 * HOUR

/** How old a task is, in the coarsest unit that still says something useful. */
sealed interface RelativeTime {
  data object JustNow : RelativeTime

  data class Minutes(val value: Int) : RelativeTime

  data class Hours(val value: Int) : RelativeTime

  data object Yesterday : RelativeTime

  data class Days(val value: Int) : RelativeTime

  data object OverAMonth : RelativeTime
}

/**
 * Age of a task, from its `createdAt`.
 *
 * A future timestamp reads as [RelativeTime.JustNow] rather than a negative duration: clock skew
 * between writing a row and reading it back should not produce "in -3 minutes".
 */
fun relativeTime(createdAt: Long, now: Long): RelativeTime {
  val elapsed = now - createdAt
  return when {
    elapsed < MINUTE -> RelativeTime.JustNow
    elapsed < HOUR -> RelativeTime.Minutes((elapsed / MINUTE).toInt())
    elapsed < DAY -> RelativeTime.Hours((elapsed / HOUR).toInt())
    elapsed < 2 * DAY -> RelativeTime.Yesterday
    elapsed < 30 * DAY -> RelativeTime.Days((elapsed / DAY).toInt())
    else -> RelativeTime.OverAMonth
  }
}

/**
 * Who posted a task.
 *
 * Every card used to read "Customer Name" with a verified tick and a 4.8 rating, none of which came
 * from anywhere. There is no verification and no rating system, so this reports only what is
 * actually known.
 */
sealed interface Poster {
  data class Named(val name: String) : Poster

  data object DemoRequest : Poster

  data object GuestRequest : Poster

  /** A real account whose name is not loaded, or an id nothing matches. */
  data object UnknownCustomer : Poster
}

fun poster(ownerId: String, ownerNames: Map<String, String>): Poster {
  val name = ownerNames[ownerId]
  return when {
    !name.isNullOrBlank() -> Poster.Named(name)
    ownerId == DEMO_OWNER_ID -> Poster.DemoRequest
    ownerId == GUEST_OWNER_ID -> Poster.GuestRequest
    else -> Poster.UnknownCustomer
  }
}

/** What the customer said they would pay, or an honest note that they said nothing. */
sealed interface Budget {
  data class Range(val min: String, val max: String) : Budget

  data class From(val min: String) : Budget

  data class UpTo(val max: String) : Budget

  data object NotSet : Budget
}

fun budget(minBudget: String, maxBudget: String): Budget {
  val min = minBudget.trim()
  val max = maxBudget.trim()
  return when {
    min.isNotEmpty() && max.isNotEmpty() -> Budget.Range(min, max)
    min.isNotEmpty() -> Budget.From(min)
    max.isNotEmpty() -> Budget.UpTo(max)
    else -> Budget.NotSet
  }
}

/**
 * Where the job is.
 *
 * The feed used to print "2.5 km away" for anything posted with the location switch on. Distance
 * needs the helper's own position, which the app does not track, so this reports the address the
 * customer actually gave.
 */
sealed interface TaskLocation {
  data class Address(val text: String) : TaskLocation

  data object PinnedOnMap : TaskLocation

  data object NotGiven : TaskLocation
}

fun taskLocation(locationQuery: String, hasCoordinates: Boolean): TaskLocation =
  when {
    locationQuery.isNotBlank() -> TaskLocation.Address(locationQuery)
    hasCoordinates -> TaskLocation.PinnedOnMap
    else -> TaskLocation.NotGiven
  }

/**
 * The part of an address anyone may see: the area, never the house.
 *
 * Every open job is shown to every helper, and "Use my current location" fills in the whole address
 * line — house number, street and all. Until someone takes the job, only the last parts of it are
 * shown: "H-No 42, Block B, Sector 62, Noida, Uttar Pradesh 201309, India" becomes "Sector 62,
 * Noida, Uttar Pradesh 201309". A part that still reads like a door number is dropped as well.
 *
 * An address typed as one unbroken line cannot be told apart, so it stays as it is; the location
 * step shows the customer exactly what this returns before they post.
 */
fun publicArea(address: String): String {
  val parts =
    address.split(',', '\n').map { it.trim() }.filter { it.isNotEmpty() && it.lowercase() !in COUNTRY_NAMES }
  if (parts.size <= 1) return parts.firstOrNull() ?: address.trim()
  var area = parts.takeLast(PUBLIC_ADDRESS_PARTS)
  while (area.size > 1 && DOOR_NUMBER.containsMatchIn(area.first())) area = area.drop(1)
  return area.joinToString(", ")
}

/**
 * Whether what [publicArea] leaves of [address] may still say which home it is.
 *
 * An address typed without commas cannot be cut down, and one with the door number in the middle is
 * cut in the wrong place. This only decides whether to warn the customer, never whether they may
 * post, so it can afford to be wrong now and then. A PIN code is not a door number.
 */
fun mayShowHome(address: String): Boolean =
  publicArea(address)
    .split(',')
    .map { it.replace(PIN_CODE, " ").trim() }
    .any { part ->
      val words = part.split(WHITESPACE).filter { it.isNotEmpty() }
      DOOR_NUMBER.containsMatchIn(part) || (words.size >= LONG_ADDRESS_WORDS && part.any(Char::isDigit))
    }

/** "Sector 62 Noida" is an area; from this many words on, a number in it is more likely a door's. */
private const val LONG_ADDRESS_WORDS = 5

private val PIN_CODE = Regex("""\b\d{6}\b""")

private val WHITESPACE = Regex("""\s+""")

/** Area, city, and state with PIN code. */
private const val PUBLIC_ADDRESS_PARTS = 3

private val COUNTRY_NAMES = setOf("india", "bharat", "भारत")

/**
 * The start of an address part that names one door: "42 MG Road", "B-204", "#12", "Flat 3", a map
 * plus code. "12th Main" and "Sector 62" are areas and do not match.
 */
private val DOOR_NUMBER =
  Regex(
    """^(#|\d+[A-Za-z]?([/-]\w+)*(?=[\s.]|$)|[A-Za-z]{1,2}\s?[-/]?\s?\d+(?=\W|$)|(h[\s.-]*no|house|flat|plot|shop|door|makan|मकान|फ्लैट|फ़्लैट|प्लॉट|दुकान)(?=[\s.:-]|$)|[23456789CFGHJMPQRVWX]{4,}\+\w+)""",
    RegexOption.IGNORE_CASE,
  )

/**
 * A coordinate rounded to about a kilometre, for showing where an open job roughly is. Rounded, not
 * moved at random: random points around a home average out to the home.
 */
fun approximateCoordinate(value: Double): Double = Math.round(value * 100) / 100.0

/**
 * Whether the customer can still call this task off.
 *
 * Any time before the work is marked done. It used to stop at "accepted", and the helper had no way
 * to give a job up either, so a helper who never came left the customer with a task they could not
 * cancel, delete or offer to anyone else. The helper now sees that it was cancelled, and why.
 */
fun isCancellableByCustomer(status: TaskStatus): Boolean =
  status == TaskStatus.SUBMITTED || status == TaskStatus.REJECTED || status.isActiveEngagement

/**
 * Whether the customer may remove the task from the app altogether.
 *
 * Not while a helper holds it: deleting an accepted or in-progress task would pull it out from
 * under someone who is on their way to do it. Cancelled and completed tasks are history the
 * customer may want gone; an open one can be deleted outright instead of cancelled first.
 */
fun isDeletableByCustomer(status: TaskStatus): Boolean =
  status == TaskStatus.SUBMITTED ||
    status == TaskStatus.REJECTED ||
    status == TaskStatus.CANCELLED ||
    status == TaskStatus.COMPLETED

/** Whether the task is over, so that the customer may want the same thing done again. */
fun canBePostedAgain(task: TaskEntity): Boolean =
  task.status == TaskStatus.CANCELLED || (task.status == TaskStatus.COMPLETED && task.confirmedAt != null)

/** Whether a conversation with a helper exists yet. Nobody is assigned before ACCEPTED. */
fun hasAssignedHelper(status: TaskStatus): Boolean =
  status == TaskStatus.ACCEPTED ||
    status == TaskStatus.IN_PROGRESS ||
    status == TaskStatus.COMPLETED

// ------------------------------------------------------------------ when the work is wanted

/**
 * The day a task is wanted, relative to today. Days are counted as epoch days — whole days since
 * 1 January 1970 — because `java.time` is not available on the Android 7 devices this app still
 * supports, and a day count needs nothing else.
 */
sealed interface WantedDay {
  data object NotSet : WantedDay

  data object Today : WantedDay

  data object Tomorrow : WantedDay

  /** A specific day, which may already have passed if the task is old. */
  data class OnDay(val epochDay: Long, val isPast: Boolean) : WantedDay
}

fun wantedDay(scheduledDate: Long?, todayEpochDay: Long): WantedDay =
  when (scheduledDate) {
    null -> WantedDay.NotSet
    todayEpochDay -> WantedDay.Today
    todayEpochDay + 1 -> WantedDay.Tomorrow
    else -> WantedDay.OnDay(scheduledDate, isPast = scheduledDate < todayEpochDay)
  }

/** Today in the phone's own time zone, as an epoch day. */
fun localTodayEpochDay(nowMillis: Long = System.currentTimeMillis(), zone: java.util.TimeZone = java.util.TimeZone.getDefault()): Long =
  (nowMillis + zone.getOffset(nowMillis)).floorDiv(DAY)

/** Midnight UTC of an epoch day, which is what a date picker hands back and what a formatter set to UTC reads. */
fun epochDayToUtcMillis(epochDay: Long): Long = epochDay * DAY

fun utcMillisToEpochDay(utcMillis: Long): Long = utcMillis.floorDiv(DAY)

// ------------------------------------------------------------------ ratings

/** What customers have said about a helper, in stars. */
data class RatingSummary(val average: Double, val count: Int)

/**
 * The average of [ratings], or null when there are none.
 *
 * Out-of-range values are ignored rather than trusted: a rating is always written as 1 to 5, and
 * one corrupt row must not drag a helper's average to zero.
 */
fun ratingSummaryOf(ratings: List<Int>): RatingSummary? {
  val valid = ratings.filter { it in 1..5 }
  if (valid.isEmpty()) return null
  return RatingSummary(average = valid.average(), count = valid.size)
}

/** "4.5": one decimal, which is all a five-star scale can honestly say. */
fun formatRatingAverage(average: Double): String {
  val tenths = Math.round(average * 10)
  return "${tenths / 10}.${tenths % 10}"
}

/**
 * Whether the customer still has to confirm the work: the helper marked it done, and the customer
 * has neither confirmed nor rated it.
 */
fun awaitsCustomerConfirmation(task: TaskEntity): Boolean =
  task.status == TaskStatus.COMPLETED && task.confirmedAt == null

// ------------------------------------------------------------------ people

/** Up to two initials, from the first and last words of a name. */
fun initialsOf(name: String): String {
  val words = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
  val picked = if (words.size > 1) listOf(words.first(), words.last()) else words
  return picked.mapNotNull { it.firstOrNull()?.uppercaseChar() }.joinToString("")
}
