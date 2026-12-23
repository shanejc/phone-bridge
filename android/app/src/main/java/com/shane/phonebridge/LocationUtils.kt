package com.shane.phonebridge

import android.content.Context
import android.location.Location
import android.location.LocationManager
import kotlinx.serialization.Serializable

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
    fun getLastLocation(context: Context): PhoneLocation? {
        return try {
            val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
            var bestLocation: Location? = null

            val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.FUSED_PROVIDER)
            for (provider in providers) {
                val location = lm.getLastKnownLocation(provider)
                if (location != null && (bestLocation == null || location.accuracy < bestLocation.accuracy)) {
                    bestLocation = location
                }
            }

            bestLocation?.let {
                PhoneLocation(
                    latitude = it.latitude,
                    longitude = it.longitude,
                    accuracy = if (it.hasAccuracy()) it.accuracy else null,
                    altitude = if (it.hasAltitude()) it.altitude else null,
                    speed = if (it.hasSpeed()) it.speed else null,
                    provider = it.provider,
                    timestamp = it.time
                )
            }
        } catch (_: Exception) {
            null
        }
    }
}
