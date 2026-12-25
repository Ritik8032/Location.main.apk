package com.example.ui.components

import android.annotation.SuppressLint
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.webkit.ConsoleMessage
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.example.data.AppTab
import com.example.data.HistoryPoint
import com.example.data.HistoryVisit
import com.example.data.LocationFix
import com.example.data.LocationTracker
import com.example.data.MapLayer
import com.example.data.TrailPoint
import org.json.JSONArray
import org.json.JSONObject

private const val MAP_TAG = "StarlightMap"

private class StarlightJsBridge(
    private val mainHandler: Handler,
    private val onStopClicked: (String) -> Unit
) {
    @JavascriptInterface
    fun onStopClicked(stopId: String) {
        mainHandler.post { onStopClicked.invoke(stopId) }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun StarlightMapView(
    layer: MapLayer,
    activeTab: AppTab,
    position: LocationFix?,
    codeLabel: String,
    isLive: Boolean,
    trail: List<TrailPoint>,
    historyPoints: List<HistoryPoint>,
    historyStops: List<HistoryVisit>,
    historyFitToken: Int,
    focusedStopToken: Pair<String, Int>?,
    centerCommandToken: Int,
    zoomInCommandToken: Int,
    zoomOutCommandToken: Int,
    onStopMarkerClicked: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var isPageReady by remember { mutableStateOf(false) }
    val latestOnStopClicked by rememberUpdatedState(onStopMarkerClicked)
    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    AndroidView(
        modifier = modifier,
        factory = { context ->
            WebView(context).apply {
                setBackgroundColor(Color.parseColor("#081224"))
                isVerticalScrollBarEnabled = false
                isHorizontalScrollBarEnabled = false
                overScrollMode = WebView.OVER_SCROLL_NEVER
                settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    databaseEnabled = true
                    cacheMode = WebSettings.LOAD_DEFAULT
                    // Keep 1:1 CSS pixel viewport so map width/height match screen dp properly
                    loadWithOverviewMode = false
                    useWideViewPort = false
                    builtInZoomControls = false
                    displayZoomControls = false
                    allowFileAccess = true
                    mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                    javaScriptCanOpenWindowsAutomatically = false
                    userAgentString = "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36 StarlightApp/1.0"
                }
                addJavascriptInterface(
                    StarlightJsBridge(mainHandler) { stopId ->
                        latestOnStopClicked(stopId)
                    },
                    "StarlightBridge"
                )
                webChromeClient = object : WebChromeClient() {
                    override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean {
                        if (consoleMessage != null && consoleMessage.messageLevel() == ConsoleMessage.MessageLevel.ERROR) {
                            Log.w(MAP_TAG, "JS error: ${consoleMessage.message()} (${consoleMessage.lineNumber()})")
                        }
                        return super.onConsoleMessage(consoleMessage)
                    }
                }
                webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView?, url: String?) {
                        super.onPageFinished(view, url)
                        isPageReady = true
                        view?.evaluateJavascript("window.starlight && window.starlight.invalidateSize();", null)
                    }

                    override fun onReceivedError(
                        view: WebView?,
                        request: WebResourceRequest?,
                        error: WebResourceError?
                    ) {
                        super.onReceivedError(view, request, error)
                        if (request?.isForMainFrame == true) {
                            Log.w(MAP_TAG, "Map main frame error: ${error?.description}")
                        }
                    }
                }
                loadUrl("file:///android_asset/starlight_map.html")
                webViewRef = this
            }
        },
        update = { webView ->
            webViewRef = webView
        },
        onRelease = { webView ->
            webView.removeJavascriptInterface("StarlightBridge")
            webView.stopLoading()
            webView.destroy()
            webViewRef = null
        }
    )

    // Invalidate map size when switching tabs
    LaunchedEffect(isPageReady, activeTab) {
        if (!isPageReady) return@LaunchedEffect
        webViewRef?.evaluateJavascript("window.starlight && window.starlight.invalidateSize();", null)
    }

    // Layer updates (always applied cleanly)
    LaunchedEffect(isPageReady, layer) {
        if (!isPageReady) return@LaunchedEffect
        webViewRef?.evaluateJavascript(
            "window.starlight && window.starlight.setLayer('${layer.id}');",
            null
        )
    }

    // Live device marker updates
    LaunchedEffect(isPageReady, position, codeLabel, isLive) {
        if (!isPageReady) return@LaunchedEffect
        val wv = webViewRef ?: return@LaunchedEffect
        if (position == null) {
            wv.evaluateJavascript("window.starlight && window.starlight.clearMarker();", null)
        } else {
            val safeLabel = codeLabel.replace("'", "").replace("\\", "")
            val showHeading = position.speedMetersPerSec >= LocationTracker.MIN_MOVING_SPEED_MPS
            val js = "window.starlight && window.starlight.setDevicePosition(" +
                "${position.lat}, ${position.lng}, ${position.accuracyMeters}, " +
                "${position.headingDegrees}, '$safeLabel', $isLive, $showHeading, false);"
            wv.evaluateJavascript(js, null)
        }
    }

    // Live trail polyline updates
    LaunchedEffect(isPageReady, trail) {
        if (!isPageReady) return@LaunchedEffect
        val arr = JSONArray()
        trail.forEach { pt ->
            arr.put(JSONObject().apply {
                put("lat", pt.lat)
                put("lng", pt.lng)
            })
        }
        val escaped = JSONObject.quote(arr.toString())
        webViewRef?.evaluateJavascript(
            "window.starlight && window.starlight.setTrail($escaped);",
            null
        )
    }

    // 7-day history route polyline + numbered stop markers
    LaunchedEffect(isPageReady, historyPoints, historyStops, historyFitToken) {
        if (!isPageReady) return@LaunchedEffect
        val wv = webViewRef ?: return@LaunchedEffect
        if (historyPoints.isEmpty() && historyStops.isEmpty()) {
            wv.evaluateJavascript("window.starlight && window.starlight.clearHistoryRoute();", null)
        } else {
            val ptsArr = JSONArray()
            historyPoints.forEach { pt ->
                ptsArr.put(JSONObject().apply {
                    put("lat", pt.lat)
                    put("lng", pt.lng)
                })
            }
            val stopsArr = JSONArray()
            historyStops.forEach { stop ->
                stopsArr.put(JSONObject().apply {
                    put("id", stop.id)
                    put("stopNumber", stop.stopNumber)
                    put("lat", stop.lat)
                    put("lng", stop.lng)
                    put("placeName", stop.placeName)
                    put("timeRange", stop.timeRangeText)
                    put("durationText", stop.durationText)
                    put("dateLabel", stop.dateLabel)
                })
            }
            val ptsJson = JSONObject.quote(ptsArr.toString())
            val stopsJson = JSONObject.quote(stopsArr.toString())
            val shouldFit = historyFitToken > 0
            wv.evaluateJavascript(
                "window.starlight && window.starlight.setHistoryRoute($ptsJson, $stopsJson, $shouldFit);",
                null
            )
        }
    }

    // Focus specific stop marker & open popup
    LaunchedEffect(isPageReady, focusedStopToken) {
        if (!isPageReady || focusedStopToken == null) return@LaunchedEffect
        val stopId = JSONObject.quote(focusedStopToken.first)
        webViewRef?.evaluateJavascript(
            "window.starlight && window.starlight.focusStop($stopId);",
            null
        )
    }

    // Camera center command
    LaunchedEffect(isPageReady, centerCommandToken) {
        if (!isPageReady || centerCommandToken == 0) return@LaunchedEffect
        webViewRef?.evaluateJavascript("window.starlight && window.starlight.centerOnDevice();", null)
    }

    // Zoom commands
    LaunchedEffect(isPageReady, zoomInCommandToken) {
        if (!isPageReady || zoomInCommandToken == 0) return@LaunchedEffect
        webViewRef?.evaluateJavascript("window.starlight && window.starlight.zoomIn();", null)
    }
    LaunchedEffect(isPageReady, zoomOutCommandToken) {
        if (!isPageReady || zoomOutCommandToken == 0) return@LaunchedEffect
        webViewRef?.evaluateJavascript("window.starlight && window.starlight.zoomOut();", null)
    }
}
