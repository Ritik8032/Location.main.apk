package com.example.data

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

object HistoryExporter {
    fun buildJson(
        points: List<HistoryPoint>,
        visits: List<HistoryVisit>,
        scopeLabel: String
    ): String {
        val root = JSONObject()
        root.put("app", "Starlight")
        root.put("scope", scopeLabel)
        root.put("exportedAt", isoUtc(System.currentTimeMillis()))

        val visitsArr = JSONArray()
        visits.forEach { v ->
            visitsArr.put(
                JSONObject().apply {
                    put("stopNumber", v.stopNumber)
                    put("date", v.dayKey)
                    put("placeName", v.placeName)
                    put("lat", v.lat)
                    put("lng", v.lng)
                    put("arrival", isoUtc(v.arrivalMillis))
                    put("departure", isoUtc(v.departureMillis))
                    put("durationText", v.durationText)
                    put("pointCount", v.pointCount)
                }
            )
        }
        root.put("visits", visitsArr)

        val pointsArr = JSONArray()
        points.sortedBy { it.timestampMillis }.forEach { p ->
            pointsArr.put(
                JSONObject().apply {
                    put("lat", p.lat)
                    put("lng", p.lng)
                    put("accuracy", p.accuracy)
                    put("speed", p.speed)
                    put("timestamp", isoUtc(p.timestampMillis))
                }
            )
        }
        root.put("points", pointsArr)
        return root.toString(2)
    }

    fun buildGpx(
        points: List<HistoryPoint>,
        visits: List<HistoryVisit>,
        scopeLabel: String
    ): String {
        val sb = StringBuilder()
        sb.appendLine("""<?xml version="1.0" encoding="UTF-8"?>""")
        sb.appendLine("""<gpx version="1.1" creator="Starlight Android" xmlns="http://www.topografix.com/GPX/1/1">""")
        sb.appendLine("  <metadata><name>${xmlEscape("Starlight History - $scopeLabel")}</name><time>${isoUtc(System.currentTimeMillis())}</time></metadata>")

        visits.forEach { v ->
            sb.appendLine("""  <wpt lat="${v.lat}" lon="${v.lng}">""")
            sb.appendLine("    <time>${isoUtc(v.arrivalMillis)}</time>")
            sb.appendLine("    <name>${xmlEscape("#${v.stopNumber} ${v.placeName}")}</name>")
            sb.appendLine("    <desc>${xmlEscape("${v.dateLabel} • ${v.timeRangeText} • Stayed ${v.durationText}")}</desc>")
            sb.appendLine("  </wpt>")
        }

        sb.appendLine("  <trk>")
        sb.appendLine("    <name>${xmlEscape("Starlight Track - $scopeLabel")}</name>")
        sb.appendLine("    <trkseg>")
        points.sortedBy { it.timestampMillis }.forEach { p ->
            sb.appendLine("""      <trkpt lat="${p.lat}" lon="${p.lng}"><time>${isoUtc(p.timestampMillis)}</time></trkpt>""")
        }
        sb.appendLine("    </trkseg>")
        sb.appendLine("  </trk>")
        sb.appendLine("</gpx>")
        return sb.toString()
    }

    fun shareFile(
        context: Context,
        fileName: String,
        mimeType: String,
        content: String,
        title: String
    ): Boolean {
        return try {
            val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
            val file = File(exportDir, fileName)
            file.writeText(content)
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, title)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(
                Intent.createChooser(shareIntent, title).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun isoUtc(millis: Long): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
        fmt.timeZone = TimeZone.getTimeZone("UTC")
        return fmt.format(Date(millis))
    }

    private fun xmlEscape(value: String): String {
        return value
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&apos;")
    }
}
