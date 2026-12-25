package com.example.ui.components

import android.annotation.SuppressLint
import android.graphics.Color
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.example.data.LocationFix
import com.example.data.MapLayer
import com.example.data.TrailPoint
import org.json.JSONArray
import org.json.JSONObject

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun StarlightMapView(
    layer: MapLayer,
    position: LocationFix?,
    codeLabel: String,
    isLive: Boolean,
    trail: List<TrailPoint>,
    centerCommandToken: Int,
    zoomInCommandToken: Int,
    zoomOutCommandToken: Int,
    modifier: Modifier = Modifier
) {
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var isPageReady by remember { mutableStateOf(false) }

    AndroidView(
        modifier = modifier,
        factory = { context ->
            WebView(context).apply {
                setBackgroundColor(Color.parseColor("#0B1528"))
                isVerticalScrollBarEnabled = false
                isHorizontalScrollBarEnabled = false
                overScrollMode = WebView.OVER_SCROLL_NEVER
                settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    databaseEnabled = true
                    cacheMode = WebSettings.LOAD_DEFAULT
                    loadWithOverviewMode = true
                    useWideViewPort = true
                    builtInZoomControls = false
                    displayZoomControls = false
                    allowFileAccess = true
                    mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                    // OSM/CartoDB require a standard mobile browser User-Agent header
                    userAgentString = "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36 StarlightApp/1.0"
                }
                webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView?, url: String?) {
                        super.onPageFinished(view, url)
                        isPageReady = true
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
            webView.stopLoading()
            webView.destroy()
            webViewRef = null
        }
    )

    // Layer updates
    LaunchedEffect(isPageReady, layer) {
        if (!isPageReady) return@LaunchedEffect
        webViewRef?.evaluateJavascript("window.starlight && window.starlight.setLayer('${layer.id}');", null)
    }

    // Device marker updates
    LaunchedEffect(isPageReady, position, codeLabel, isLive) {
        if (!isPageReady) return@LaunchedEffect
        val wv = webViewRef ?: return@LaunchedEffect
        if (position == null) {
            wv.evaluateJavascript("window.starlight && window.starlight.clearMarker();", null)
        } else {
            val safeLabel = codeLabel.replace("'", "").replace("\\", "")
            val showHeading = position.speedMetersPerSec >= com.example.data.LocationTracker.MIN_MOVING_SPEED_MPS
            val js = "window.starlight && window.starlight.setDevicePosition(" +
                "${position.lat}, ${position.lng}, ${position.accuracyMeters}, " +
                "${position.headingDegrees}, '$safeLabel', $isLive, $showHeading, false);"
            wv.evaluateJavascript(js, null)
        }
    }

    // Trail polyline updates
    LaunchedEffect(isPageReady, trail) {
        if (!isPageReady) return@LaunchedEffect
        val arr = JSONArray()
        trail.forEach { pt ->
            arr.put(JSONObject().apply {
                put("lat", pt.lat)
                put("lng", pt.lng)
            })
        }
        val escaped = arr.toString().replace("'", "\\'")
        webViewRef?.evaluateJavascript("window.starlight && window.starlight.setTrail('$escaped');", null)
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
