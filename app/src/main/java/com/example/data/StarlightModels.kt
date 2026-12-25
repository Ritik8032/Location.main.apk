package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

@Keep
@IgnoreExtraProperties
data class DeviceBeacon(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val code: String = "",
    val label: String = "My Device",
    val lat: Double = 0.0,
    val lng: Double = 0.0,
    val accuracy: Double = 0.0,
    val speed: Double = 0.0,
    val heading: Double = 0.0,
    val sharing: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class RecentCode(
    @DocumentId val id: String = "",
    val code: String = "",
    val label: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val lastTrackedAt: Timestamp? = null
)

data class LocationFix(
    val lat: Double,
    val lng: Double,
    val accuracyMeters: Double,
    val speedMetersPerSec: Double,
    val headingDegrees: Double,
    val timestampMillis: Long
)

data class TrailPoint(
    val lat: Double,
    val lng: Double
)

enum class MapLayer(val id: String, val displayName: String) {
    HYBRID("hybrid", "Hybrid"),
    DARK("dark", "Night"),
    STREET("street", "Street")
}

enum class AppTab {
    SHARE,
    TRACK,
    HISTORY
}

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

object DeviceCodeUtils {
    private const val CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    private val VALID_CODE_REGEX = Regex("^[A-Z0-9\\-]{4,12}$")

    fun generateCode(): String {
        val digits = buildString {
            repeat(4) {
                append(CODE_ALPHABET[Random.nextInt(CODE_ALPHABET.length)])
            }
        }
        return "ST-$digits"
    }

    fun normalizeCode(raw: String): String {
        return raw.trim()
            .uppercase()
            .replace(" ", "")
            .filter { it.isLetterOrDigit() || it == '-' }
            .take(12)
    }

    fun isValidCode(code: String): Boolean = VALID_CODE_REGEX.matches(code)

    fun distanceMeters(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
        val earthRadius = 6371000.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLng = Math.toRadians(lng2 - lng1)
        val a = sin(dLat / 2).pow(2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLng / 2).pow(2)
        val c = 2 * asin(sqrt(a.coerceIn(0.0, 1.0)))
        return earthRadius * c
    }

    fun formatDistance(meters: Double): String {
        return if (meters < 1000.0) {
            "${meters.toInt()} m"
        } else {
            String.format(java.util.Locale.US, "%.1f km", meters / 1000.0)
        }
    }

    fun formatSpeedKmh(metersPerSec: Double): String {
        val kmh = (metersPerSec * 3.6).coerceAtLeast(0.0)
        return String.format(java.util.Locale.US, "%.1f km/h", kmh)
    }

    fun formatAccuracy(meters: Double): String {
        return "±${meters.toInt().coerceAtLeast(1)} m"
    }

    fun formatRelativeAge(updatedMillis: Long?, nowMillis: Long): String {
        if (updatedMillis == null || updatedMillis <= 0L) return "Waiting"
        val sec = ((nowMillis - updatedMillis) / 1000L).coerceAtLeast(0L)
        return when {
            sec < 2 -> "Just now"
            sec < 60 -> "${sec}s ago"
            sec < 3600 -> "${sec / 60}m ago"
            else -> "${sec / 3600}h ago"
        }
    }
}
