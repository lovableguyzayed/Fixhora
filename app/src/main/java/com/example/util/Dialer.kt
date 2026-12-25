package com.example.util

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri

/**
 * Opens the phone's dialler with an Indian mobile number filled in. ACTION_DIAL rather than
 * ACTION_CALL: the user still presses call themselves, and the app needs no phone permission.
 * A phone with no dialler (some tablets) makes this a no-op rather than a crash.
 */
fun Context.dialMobile(normalizedMobile: String) = dial("+91$normalizedMobile")

/** India's single emergency number, and the national helpline for online fraud. */
const val EMERGENCY_NUMBER = "112"
const val FRAUD_HELPLINE_NUMBER = "1930"

/** [dialMobile] for a number that is dialled exactly as it is, such as [EMERGENCY_NUMBER]. */
fun Context.dial(number: String) {
  val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$number")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
  try {
    startActivity(intent)
  } catch (e: ActivityNotFoundException) {
    // Nothing to hand the number to.
  }
}
