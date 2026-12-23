package com.shane.phonebridge

import android.content.Context
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.Serializable
import kotlin.coroutines.resume

@Serializable
data class PhoneLocation(
    val latitude: Double,
    val longitude: Double,
    val accuracy: Float? = null,
    val altitude: Double? = null,
    val speed: Float? = null,
    val provider: String? = null,
    val timestamp: Long
)

object LocationUtils {
    private const val CACHE_MAX_AGE_MS = 60_000L // 1 minute

    /**
     * Hybrid location: tries cached location first, then requests a fresh fix.
     */
    suspend fun getLocation(context: Context): PhoneLocation? {
        // Try cache first
        val cached = getLastKnownLocation(context)
        if (cached != null && (System.currentTimeMillis() - cached.timestamp) < CACHE_MAX_AGE_MS) {
            return cached
        }
        // Request fresh fix with 10s timeout
        return requestFreshLocation(context, timeoutMs = 10_000L)
    }

    private fun getLastKnownLocation(context: Context): PhoneLocation? {
        return try {
            val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
            var bestLocation: Location? = null
            val providers = listOf(
                LocationManager.GPS_PROVIDER,
                LocationManager.NETWORK_PROVIDER,
                LocationManager.FUSED_PROVIDER
            )
            for (provider in providers) {
                val location = lm.getLastKnownLocation(provider)
                if (location != null && (bestLocation == null || location.accuracy < bestLocation.accuracy)) {
                    bestLocation = location
                }
            }
            bestLocation?.toPhoneLocation()
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun requestFreshLocation(context: Context, timeoutMs: Long): PhoneLocation? {
        return try {
            withTimeout(timeoutMs) {
                suspendCancellableCoroutine { continuation ->
                    val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
                    val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
                        .filter { lm.isProviderEnabled(it) }

                    if (providers.isEmpty()) {
                        continuation.resume(null)
                        return@suspendCancellableCoroutine
                    }

                    var resumed = false

                    val listener = object : LocationListener {
                        override fun onLocationChanged(location: Location) {
                            lm.removeUpdates(this)
                            if (!resumed) {
                                resumed = true
                                continuation.resume(location.toPhoneLocation())
                            }
                        }
                        override fun onProviderEnabled(provider: String) {}
                        override fun onProviderDisabled(provider: String) {}
                    }

                    continuation.invokeOnCancellation {
                        lm.removeUpdates(listener)
                    }

                    try {
                        for (provider in providers) {
                            lm.requestLocationUpdates(provider, 0L, 0f, listener, Looper.getMainLooper())
                        }
                    } catch (_: Exception) {
                        if (!resumed) {
                            resumed = true
                            continuation.resume(null)
                        }
                    }
                }
            }
        } catch (_: TimeoutCancellationException) {
            null
        }
    }

    private fun Location.toPhoneLocation(): PhoneLocation {
        return PhoneLocation(
            latitude = latitude,
            longitude = longitude,
            accuracy = if (hasAccuracy()) accuracy else null,
            altitude = if (hasAltitude()) altitude else null,
            speed = if (hasSpeed()) speed else null,
            provider = provider,
            timestamp = time
        )
    }
}
