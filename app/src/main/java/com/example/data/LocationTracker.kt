package com.example.data

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Looper
import androidx.core.content.ContextCompat
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

class LocationTracker(private val context: Context) {
    private val appContext = context.applicationContext
    private val locationManager: LocationManager? =
        appContext.getSystemService(Context.LOCATION_SERVICE) as? LocationManager

    fun hasLocationPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            appContext,
            android.Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            appContext,
            android.Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    @SuppressLint("MissingPermission")
    fun getLastKnownFix(): LocationFix? {
        if (!hasLocationPermission()) return null
        val lm = locationManager ?: return null
        val candidates = listOf(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            LocationManager.PASSIVE_PROVIDER
        ).mapNotNull { provider ->
            try {
                lm.getLastKnownLocation(provider)
            } catch (_: SecurityException) {
                null
            } catch (_: Exception) {
                null
            }
        }
        return candidates.maxByOrNull { it.time }?.toFilteredFix(previous = null)
    }

    @SuppressLint("MissingPermission")
    fun observeLocationUpdates(
        minTimeMs: Long = 2000L,
        minDistanceMeters: Float = 2f
    ): Flow<LocationFix> = callbackFlow {
        val lm = locationManager ?: run {
            close(IllegalStateException("Location service unavailable"))
            return@callbackFlow
        }
        if (!hasLocationPermission()) {
            close(SecurityException("Location permission not granted"))
            return@callbackFlow
        }

        var lastRawLocation: Location? = null
        getLastKnownFix()?.let { trySend(it) }

        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                val filtered = location.toFilteredFix(previous = lastRawLocation)
                lastRawLocation = location
                trySend(filtered)
            }

            @Deprecated("Deprecated in Java")
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
            override fun onProviderEnabled(provider: String) {}
            override fun onProviderDisabled(provider: String) {}
        }

        var registeredAny = false
        val providers = buildList {
            if (lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                add(LocationManager.GPS_PROVIDER)
            }
            if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                add(LocationManager.NETWORK_PROVIDER)
            }
        }

        for (provider in providers) {
            try {
                lm.requestLocationUpdates(
                    provider,
                    minTimeMs,
                    minDistanceMeters,
                    listener,
                    Looper.getMainLooper()
                )
                registeredAny = true
            } catch (_: SecurityException) {
            } catch (_: Exception) {
            }
        }

        if (!registeredAny) {
            try {
                lm.requestLocationUpdates(
                    LocationManager.PASSIVE_PROVIDER,
                    minTimeMs,
                    minDistanceMeters,
                    listener,
                    Looper.getMainLooper()
                )
            } catch (_: Exception) {
            }
        }

        awaitClose {
            try {
                lm.removeUpdates(listener)
            } catch (_: Exception) {
            }
        }
    }

    /**
     * Filters out stationary GPS speed noise so standing still accurately reports 0.0 km/h.
     */
    private fun Location.toFilteredFix(previous: Location?): LocationFix {
        val acc = if (hasAccuracy()) accuracy.toDouble().coerceAtLeast(1.0) else 25.0
        val rawSpeed = if (hasSpeed()) speed.toDouble().coerceAtLeast(0.0) else 0.0

        val isSpeedNoisy = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && hasSpeedAccuracy()) {
            speedAccuracyMetersPerSecond.toDouble() >= rawSpeed
        } else {
            false
        }

        val movedMeters = if (previous != null) {
            distanceTo(previous).toDouble()
        } else {
            Double.MAX_VALUE
        }
        val stationaryThreshold = (acc * 0.45).coerceAtLeast(4.5)

        val cleanSpeed = when {
            !hasSpeed() -> 0.0
            rawSpeed < MIN_MOVING_SPEED_MPS -> 0.0
            isSpeedNoisy -> 0.0
            previous != null && movedMeters < stationaryThreshold && rawSpeed < 1.2 -> 0.0
            else -> rawSpeed
        }

        val cleanHeading = if (hasBearing() && cleanSpeed >= MIN_MOVING_SPEED_MPS) {
            ((bearing.toDouble() % 360.0) + 360.0) % 360.0
        } else if (previous != null && previous.hasBearing()) {
            ((previous.bearing.toDouble() % 360.0) + 360.0) % 360.0
        } else {
            0.0
        }

        return LocationFix(
            lat = latitude.coerceIn(-90.0, 90.0),
            lng = longitude.coerceIn(-180.0, 180.0),
            accuracyMeters = acc,
            speedMetersPerSec = cleanSpeed,
            headingDegrees = cleanHeading,
            timestampMillis = if (time > 0L) time else System.currentTimeMillis()
        )
    }

    companion object {
        // Ignore GPS drift below 0.8 m/s (~2.9 km/h) so stationary speed reads 0.0 km/h
        const val MIN_MOVING_SPEED_MPS = 0.8
    }
}
