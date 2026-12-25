package com.example.ui.screens.taskflow

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Address
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import kotlin.coroutines.resume

val locationPermissions = arrayOf(
    Manifest.permission.ACCESS_COARSE_LOCATION,
    Manifest.permission.ACCESS_FINE_LOCATION
)

sealed interface LocationResult {
    /** [area] is empty when the place was found but its name could not be looked up. */
    data class Found(val latitude: Double, val longitude: Double, val area: String) : LocationResult
    data object TurnedOff : LocationResult
    data object NotFound : LocationResult
}

fun hasLocationPermission(context: Context): Boolean = locationPermissions.any {
    ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
}

/** Finds where the phone is. Call only after [hasLocationPermission] is true. */
suspend fun findCurrentLocation(context: Context): LocationResult {
    val manager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    if (!LocationManagerCompat.isLocationEnabled(manager)) return LocationResult.TurnedOff

    // Network is quick and works indoors. GPS is the fallback for phones without it.
    val providers = listOf(LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER)
        .filter { it in manager.allProviders && manager.isProviderEnabled(it) }
    for (provider in providers) {
        val location = withTimeoutOrNull(15_000) { readLocation(context, manager, provider) } ?: continue
        val area = withTimeoutOrNull(8_000) { areaName(context, location) }.orEmpty()
        return LocationResult.Found(location.latitude, location.longitude, area)
    }
    return LocationResult.NotFound
}

@SuppressLint("MissingPermission")
private suspend fun readLocation(context: Context, manager: LocationManager, provider: String): Location? =
    suspendCancellableCoroutine { continuation ->
        val cancel = CancellationSignal()
        continuation.invokeOnCancellation { cancel.cancel() }
        try {
            LocationManagerCompat.getCurrentLocation(
                manager, provider, cancel, ContextCompat.getMainExecutor(context)
            ) { location: Location? -> if (continuation.isActive) continuation.resume(location) }
        } catch (e: SecurityException) {
            // With approximate permission only, older phones refuse GPS.
            if (continuation.isActive) continuation.resume(null)
        }
    }

private suspend fun areaName(context: Context, location: Location): String {
    if (!Geocoder.isPresent()) return ""
    val geocoder = Geocoder(context, Locale.getDefault())
    val address = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        suspendCancellableCoroutine<Address?> { continuation ->
            geocoder.getFromLocation(location.latitude, location.longitude, 1, object : Geocoder.GeocodeListener {
                override fun onGeocode(addresses: MutableList<Address>) {
                    if (continuation.isActive) continuation.resume(addresses.firstOrNull())
                }
                override fun onError(errorMessage: String?) {
                    if (continuation.isActive) continuation.resume(null)
                }
            })
        }
    } else {
        withContext(Dispatchers.IO) {
            @Suppress("DEPRECATION")
            runCatching { geocoder.getFromLocation(location.latitude, location.longitude, 1)?.firstOrNull() }.getOrNull()
        }
    } ?: return ""
    // Area and city only. The house number and street are left out on purpose.
    return listOfNotNull(address.subLocality, address.locality ?: address.subAdminArea).distinct().joinToString(", ")
}
