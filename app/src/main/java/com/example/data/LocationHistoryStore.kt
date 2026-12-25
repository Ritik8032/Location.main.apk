package com.example.data

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Persistent on-device 7-day GPS history store backed by atomic JSON file I/O.
 * Shared across StarlightLocationService (background) and StarlightViewModel (UI).
 */
class LocationHistoryStore private constructor(context: Context) {
    private val appContext = context.applicationContext
    private val historyFile = File(appContext.filesDir, FILE_NAME)
    private val mutex = Mutex()

    private val _points = MutableStateFlow<List<HistoryPoint>>(emptyList())
    val points: StateFlow<List<HistoryPoint>> = _points.asStateFlow()

    @Volatile
    private var loaded = false

    suspend fun ensureLoaded() {
        if (loaded) return
        mutex.withLock {
            if (loaded) return
            _points.value = readFromDiskAndPrune()
            loaded = true
        }
    }

    suspend fun recordPoint(fix: LocationFix) {
        if (fix.accuracyMeters > MAX_ACCEPTABLE_ACCURACY_METERS && _points.value.isNotEmpty()) {
            return
        }
        mutex.withLock {
            if (!loaded) {
                _points.value = readFromDiskAndPrune()
                loaded = true
            }
            val now = System.currentTimeMillis()
            val cutoff = HistoryDateUtils.oldestAllowedMillis(now)
            val current = _points.value.filter { it.timestampMillis >= cutoff }
            val last = current.lastOrNull()

            if (last != null) {
                val movedMeters = DeviceCodeUtils.distanceMeters(last.lat, last.lng, fix.lat, fix.lng)
                val elapsedMs = (fix.timestampMillis - last.timestampMillis).coerceAtLeast(0L)
                // Save if moved >= 20m OR stationary heartbeat >= 60s (for accurate dwell time)
                if (movedMeters < MIN_RECORD_DISTANCE_METERS && elapsedMs < STATIONARY_HEARTBEAT_MS) {
                    return
                }
            }

            val nextPoint = HistoryPoint(
                lat = fix.lat,
                lng = fix.lng,
                accuracy = fix.accuracyMeters,
                speed = fix.speedMetersPerSec,
                timestampMillis = fix.timestampMillis
            )
            val updated = (current + nextPoint).takeLast(MAX_STORED_POINTS)
            _points.value = updated
            writeToDisk(updated)
        }
    }

    suspend fun clearAll() {
        mutex.withLock {
            _points.value = emptyList()
            loaded = true
            withContext(Dispatchers.IO) {
                try {
                    if (historyFile.exists()) historyFile.delete()
                } catch (e: Exception) {
                    Log.w(TAG, "Failed clearing history file: ${e.message}")
                }
            }
        }
    }

    suspend fun clearDay(dayOffset: Int) {
        mutex.withLock {
            if (!loaded) {
                _points.value = readFromDiskAndPrune()
                loaded = true
            }
            val now = System.currentTimeMillis()
            val start = HistoryDateUtils.dayStartMillis(dayOffset, now)
            val end = HistoryDateUtils.dayEndMillis(dayOffset, now)
            val remaining = _points.value.filter { it.timestampMillis !in start..end }
            _points.value = remaining
            writeToDisk(remaining)
        }
    }

    private suspend fun readFromDiskAndPrune(): List<HistoryPoint> = withContext(Dispatchers.IO) {
        if (!historyFile.exists()) return@withContext emptyList()
        try {
            val raw = historyFile.readText()
            if (raw.isBlank()) return@withContext emptyList()
            val arr = JSONArray(raw)
            val cutoff = HistoryDateUtils.oldestAllowedMillis()
            val list = ArrayList<HistoryPoint>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val ts = obj.optLong("t", 0L)
                if (ts < cutoff) continue
                list.add(
                    HistoryPoint(
                        lat = obj.optDouble("lat", 0.0),
                        lng = obj.optDouble("lng", 0.0),
                        accuracy = obj.optDouble("acc", 0.0),
                        speed = obj.optDouble("spd", 0.0),
                        timestampMillis = ts
                    )
                )
            }
            val sorted = list.sortedBy { it.timestampMillis }.takeLast(MAX_STORED_POINTS)
            if (sorted.size < arr.length()) {
                writeToDiskLocked(sorted)
            }
            sorted
        } catch (e: Exception) {
            Log.w(TAG, "Unable to parse history file: ${e.message}")
            emptyList()
        }
    }

    private suspend fun writeToDisk(points: List<HistoryPoint>) = withContext(Dispatchers.IO) {
        writeToDiskLocked(points)
    }

    private fun writeToDiskLocked(points: List<HistoryPoint>) {
        try {
            val arr = JSONArray()
            for (pt in points) {
                arr.put(
                    JSONObject().apply {
                        put("lat", pt.lat)
                        put("lng", pt.lng)
                        put("acc", pt.accuracy)
                        put("spd", pt.speed)
                        put("t", pt.timestampMillis)
                    }
                )
            }
            val tmp = File(historyFile.parentFile, "$FILE_NAME.tmp")
            tmp.writeText(arr.toString())
            if (!tmp.renameTo(historyFile)) {
                historyFile.writeText(arr.toString())
                tmp.delete()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed writing history file: ${e.message}")
        }
    }

    companion object {
        private const val TAG = "HistoryStore"
        private const val FILE_NAME = "starlight_location_history.json"
        private const val MIN_RECORD_DISTANCE_METERS = 20.0
        private const val STATIONARY_HEARTBEAT_MS = 60_000L
        private const val MAX_ACCEPTABLE_ACCURACY_METERS = 150.0
        private const val MAX_STORED_POINTS = 12_000

        @Volatile
        private var instance: LocationHistoryStore? = null

        fun getInstance(context: Context): LocationHistoryStore {
            return instance ?: synchronized(this) {
                instance ?: LocationHistoryStore(context.applicationContext).also {
                    instance = it
                }
            }
        }
    }
}
