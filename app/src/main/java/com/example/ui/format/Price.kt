package com.example.ui.format

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.example.R
import com.example.data.room.PRICE_RANGE
import com.example.data.room.TaskEntity

/** Prices are whole rupees; seven digits is already ₹99,99,999, far past any household job. */
const val MAX_PRICE_DIGITS = 7

/** What was typed as a price, or null while it is not one. */
fun parsePrice(typed: String): Int? = typed.trim().toIntOrNull()?.takeIf { it in PRICE_RANGE }

/** An amount grouped the Indian way: "₹1,25,000". */
fun rupees(amount: Long): String {
  val digits = amount.toString()
  if (digits.length <= 3) return "₹$digits"
  val thousands = digits.dropLast(3).reversed().chunked(2).joinToString(",").reversed()
  return "₹$thousands,${digits.takeLast(3)}"
}

fun rupees(amount: Int): String = rupees(amount.toLong())

/**
 * The price agreed for [task] or, before there is one, the budget. [showAgreed] is for the two people
 * who agreed on it: to anybody else it is not theirs to know.
 */
@Composable
fun priceText(task: TaskEntity, showAgreed: Boolean = true): String {
  val agreed = task.agreedPrice?.takeIf { showAgreed }
  return if (agreed != null) stringResource(R.string.price_agreed, rupees(agreed)) else budgetText(task.minBudget, task.maxBudget)
}
