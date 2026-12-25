package com.example.data

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class HistoryPoint(
    val lat: Double,
    val lng: Double,
    val accuracy: Double,
    val speed: Double,
    val timestampMillis: Long
)

data class HistoryVisit(
    val id: String,
    val stopNumber: Int,
    val dayOffset: Int,
    val dayKey: String,
    val dateLabel: String,
    val lat: Double,
    val lng: Double,
    val arrivalMillis: Long,
    val departureMillis: Long,
    val pointCount: Int,
    val placeName: String
) {
    val durationMillis: Long
        get() = (departureMillis - arrivalMillis).coerceAtLeast(0L)

    val durationText: String
        get() = HistoryDateUtils.formatDuration(durationMillis)

    val timeRangeText: String
        get() = HistoryDateUtils.formatTimeRange(arrivalMillis, departureMillis)

    val coordFallback: String
        get() = HistoryDateUtils.formatCoords(lat, lng)
}

object HistoryDateUtils {
    const val MAX_HISTORY_DAYS = 7 // 0 = Today .. 7 = 7 Days Ago

    fun dayStartMillis(dayOffset: Int, nowMillis: Long = System.currentTimeMillis()): Long {
        val cal = Calendar.getInstance()
        cal.timeInMillis = nowMillis
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        cal.add(Calendar.DAY_OF_YEAR, -dayOffset)
        return cal.timeInMillis
    }

    fun dayEndMillis(dayOffset: Int, nowMillis: Long = System.currentTimeMillis()): Long {
        return dayStartMillis(dayOffset, nowMillis) + 86_400_000L - 1L
    }

    fun oldestAllowedMillis(nowMillis: Long = System.currentTimeMillis()): Long {
        return dayStartMillis(MAX_HISTORY_DAYS, nowMillis)
    }

    fun dayKey(timestampMillis: Long): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        return fmt.format(Date(timestampMillis))
    }

    fun dayOffsetFor(timestampMillis: Long, nowMillis: Long = System.currentTimeMillis()): Int {
        val todayStart = dayStartMillis(0, nowMillis)
        val pointDayStart = dayStartMillis(0, timestampMillis)
        val diffDays = ((todayStart - pointDayStart) / 86_400_000L).toInt()
        return diffDays.coerceIn(0, MAX_HISTORY_DAYS)
    }

    fun shortDayChipLabel(dayOffset: Int): String = when (dayOffset) {
        0 -> "Today"
        1 -> "1 Day Ago"
        else -> "$dayOffset Days Ago"
    }

    fun fullDateLabel(dayOffset: Int, nowMillis: Long = System.currentTimeMillis()): String {
        val start = dayStartMillis(dayOffset, nowMillis)
        val fmt = SimpleDateFormat("MMM d, yyyy", Locale.US)
        return when (dayOffset) {
            0 -> "Today (${fmt.format(Date(start))})"
            1 -> "Yesterday (${fmt.format(Date(start))})"
            else -> fmt.format(Date(start))
        }
    }

    fun formatTime(millis: Long): String {
        val fmt = SimpleDateFormat("h:mm a", Locale.US)
        return fmt.format(Date(millis))
    }

    fun formatTimeRange(arrivalMillis: Long, departureMillis: Long): String {
        val a = formatTime(arrivalMillis)
        val d = formatTime(departureMillis)
        return if (a == d) a else "$a – $d"
    }

    fun formatDuration(durationMillis: Long): String {
        val totalMinutes = (durationMillis / 60_000L).coerceAtLeast(0L)
        val hours = totalMinutes / 60L
        val minutes = totalMinutes % 60L
        return when {
            hours > 0 && minutes > 0 -> "${hours}h ${minutes}m"
            hours > 0 -> "${hours}h"
            minutes > 0 -> "${minutes}m"
            else -> "< 1m"
        }
    }

    fun formatCoords(lat: Double, lng: Double): String {
        return String.format(Locale.US, "%.4f, %.4f", lat, lng)
    }
}

object VisitClusterer {
    private const val CLUSTER_RADIUS_METERS = 75.0

    /**
     * Clusters consecutive GPS points within ~75m into Stay/Visit stops with arrival,
     * departure, and dwell duration. Uses cached place names when available.
     */
    fun clusterDay(
        points: List<HistoryPoint>,
        dayOffset: Int,
        placeNameLookup: (Double, Double) -> String?,
        nowMillis: Long = System.currentTimeMillis()
    ): List<HistoryVisit> {
        if (points.isEmpty()) return emptyList()
        val sorted = points.sortedBy { it.timestampMillis }
        val clusters = mutableListOf<MutableList<HistoryPoint>>()

        for (pt in sorted) {
            val current = clusters.lastOrNull()
            if (current == null) {
                clusters.add(mutableListOf(pt))
            } else {
                val avgLat = current.map { it.lat }.average()
                val avgLng = current.map { it.lng }.average()
                val dist = DeviceCodeUtils.distanceMeters(avgLat, avgLng, pt.lat, pt.lng)
                if (dist <= CLUSTER_RADIUS_METERS) {
                    current.add(pt)
                } else {
                    clusters.add(mutableListOf(pt))
                }
            }
        }

        val dayKey = HistoryDateUtils.dayKey(HistoryDateUtils.dayStartMillis(dayOffset, nowMillis))
        val dateLabel = HistoryDateUtils.fullDateLabel(dayOffset, nowMillis)

        return clusters.mapIndexed { index, group ->
            val lat = group.map { it.lat }.average()
            val lng = group.map { it.lng }.average()
            val arrival = group.first().timestampMillis
            val departure = group.last().timestampMillis
            val cachedName = placeNameLookup(lat, lng)
            HistoryVisit(
                id = "${dayKey}_stop_${index + 1}_$arrival",
                stopNumber = index + 1,
                dayOffset = dayOffset,
                dayKey = dayKey,
                dateLabel = dateLabel,
                lat = lat,
                lng = lng,
                arrivalMillis = arrival,
                departureMillis = departure,
                pointCount = group.size,
                placeName = cachedName ?: HistoryDateUtils.formatCoords(lat, lng)
            )
        }
    }

    fun routeDistanceMeters(points: List<HistoryPoint>): Double {
        if (points.size < 2) return 0.0
        val sorted = points.sortedBy { it.timestampMillis }
        var total = 0.0
        for (i in 1 until sorted.size) {
            val prev = sorted[i - 1]
            val cur = sorted[i]
            val step = DeviceCodeUtils.distanceMeters(prev.lat, prev.lng, cur.lat, cur.lng)
            if (step >= 5.0) total += step
        }
        return total
    }
}
