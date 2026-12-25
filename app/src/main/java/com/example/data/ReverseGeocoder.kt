package com.example.data

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

/**
 * Free Nominatim / OpenStreetMap reverse geocoder with persistent disk cache
 * and respectful rate-limiting. Falls back gracefully to coordinates when offline.
 */
class ReverseGeocoder private constructor(context: Context) {
    private val cacheFile = File(context.applicationContext.filesDir, CACHE_FILE_NAME)
    private val mutex = Mutex()
    private val memoryCache = mutableMapOf<String, String>()
    private var loaded = false
    private var lastRequestAtMs = 0L

    private fun keyFor(lat: Double, lng: Double): String {
        // ~11m–30m rounded grid for strong cache hit rate on stay clusters
        return String.format(Locale.US, "%.4f,%.4f", lat, lng)
    }

    suspend fun ensureLoaded() {
        if (loaded) return
        mutex.withLock {
            if (loaded) return
            withContext(Dispatchers.IO) {
                try {
                    if (cacheFile.exists()) {
                        val obj = JSONObject(cacheFile.readText())
                        val keys = obj.keys()
                        while (keys.hasNext()) {
                            val k = keys.next()
                            val v = obj.optString(k, "")
                            if (v.isNotBlank()) memoryCache[k] = v
                        }
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Geocode cache load error: ${e.message}")
                }
            }
            loaded = true
        }
    }

    fun getCachedName(lat: Double, lng: Double): String? {
        return memoryCache[keyFor(lat, lng)]
    }

    suspend fun resolvePlaceName(lat: Double, lng: Double): String? {
        ensureLoaded()
        val key = keyFor(lat, lng)
        memoryCache[key]?.let { return it }

        return mutex.withLock {
            memoryCache[key]?.let { return@withLock it }

            val waitMs = (MIN_INTERVAL_MS - (System.currentTimeMillis() - lastRequestAtMs)).coerceAtLeast(0L)
            if (waitMs > 0L) {
                kotlinx.coroutines.delay(waitMs)
            }
            lastRequestAtMs = System.currentTimeMillis()

            val resolved = withContext(Dispatchers.IO) { fetchFromNominatim(lat, lng) }
            if (!resolved.isNullOrBlank()) {
                memoryCache[key] = resolved
                persistCacheLocked()
            }
            resolved
        }
    }

    private fun fetchFromNominatim(lat: Double, lng: Double): String? {
        var conn: HttpURLConnection? = null
        return try {
            val urlStr = String.format(
                Locale.US,
                "https://nominatim.openstreetmap.org/reverse?format=jsonv2&lat=%.5f&lon=%.5f&zoom=16&addressdetails=1",
                lat,
                lng
            )
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 5000
                readTimeout = 5000
                setRequestProperty("User-Agent", "StarlightLocationTracker/1.0 (Android)")
                setRequestProperty("Accept", "application/json")
            }
            if (conn.responseCode !in 200..299) return null
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val json = JSONObject(body)
            val name = json.optString("name", "").trim()
            val addr = json.optJSONObject("address")
            val area = listOfNotNull(
                addr?.optString("suburb")?.takeIf { it.isNotBlank() },
                addr?.optString("neighbourhood")?.takeIf { it.isNotBlank() },
                addr?.optString("road")?.takeIf { it.isNotBlank() },
                addr?.optString("village")?.takeIf { it.isNotBlank() },
                addr?.optString("town")?.takeIf { it.isNotBlank() },
                addr?.optString("city")?.takeIf { it.isNotBlank() },
                addr?.optString("county")?.takeIf { it.isNotBlank() }
            ).distinct().take(2)

            when {
                name.isNotBlank() && area.isNotEmpty() -> {
                    val suffix = area.firstOrNull { !it.equals(name, ignoreCase = true) }
                    if (suffix != null) "$name, $suffix" else name
                }
                area.isNotEmpty() -> area.joinToString(", ")
                name.isNotBlank() -> name
                else -> json.optString("display_name", "")
                    .split(",")
                    .take(2)
                    .joinToString(",")
                    .trim()
                    .takeIf { it.isNotBlank() }
            }
        } catch (e: Exception) {
            Log.d(TAG, "Nominatim lookup skipped: ${e.message}")
            null
        } finally {
            conn?.disconnect()
        }
    }

    private suspend fun persistCacheLocked() = withContext(Dispatchers.IO) {
        try {
            val obj = JSONObject()
            memoryCache.entries.toList().takeLast(500).forEach { (k, v) -> obj.put(k, v) }
            cacheFile.writeText(obj.toString())
        } catch (e: Exception) {
            Log.w(TAG, "Failed saving geocode cache: ${e.message}")
        }
    }

    companion object {
        private const val TAG = "ReverseGeocoder"
        private const val CACHE_FILE_NAME = "starlight_geocode_cache.json"
        private const val MIN_INTERVAL_MS = 1150L

        @Volatile
        private var instance: ReverseGeocoder? = null

        fun getInstance(context: Context): ReverseGeocoder {
            return instance ?: synchronized(this) {
                instance ?: ReverseGeocoder(context.applicationContext).also {
                    instance = it
                }
            }
        }
    }
}
