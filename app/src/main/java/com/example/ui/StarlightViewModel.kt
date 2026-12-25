package com.example.ui

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AppTab
import com.example.data.DeviceBeacon
import com.example.data.DeviceCodeUtils
import com.example.data.LocalPrefsStore
import com.example.data.LocationFix
import com.example.data.LocationTracker
import com.example.data.MapLayer
import com.example.data.RecentCode
import com.example.data.StarlightRepository
import com.example.data.TrailPoint
import com.example.data.UiState
import com.example.service.StarlightLocationService
import com.example.util.PermissionHelper
import com.example.util.PermissionSnapshot
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class StarlightUiState(
    val activeTab: AppTab = AppTab.SHARE,
    val mapLayer: MapLayer = MapLayer.HYBRID,
    val myCode: String = "",
    val isCodeLockedInCloud: Boolean = false,
    val myLabel: String = "My Device",
    val isSharing: Boolean = false,
    val permissions: PermissionSnapshot = PermissionSnapshot(
        foregroundLocation = false,
        backgroundLocation = false,
        notifications = false,
        batteryUnrestricted = false
    ),
    val senderFix: LocationFix? = null,
    val senderLastUploadedMillis: Long? = null,
    val senderTrail: List<TrailPoint> = emptyList(),
    val senderNotice: String? = null,
    val searchInput: String = "",
    val trackedCode: String? = null,
    val trackedBeacon: DeviceBeacon? = null,
    val isTrackingLoading: Boolean = false,
    val trackedError: String? = null,
    val viewerTrail: List<TrailPoint> = emptyList(),
    val centerCommandToken: Int = 0,
    val zoomInCommandToken: Int = 0,
    val zoomOutCommandToken: Int = 0,
    val nowMillis: Long = System.currentTimeMillis()
) {
    val activeMapPosition: LocationFix?
        get() = when (activeTab) {
            AppTab.SHARE -> senderFix
            AppTab.TRACK -> trackedBeacon?.let {
                LocationFix(
                    lat = it.lat,
                    lng = it.lng,
                    accuracyMeters = it.accuracy,
                    speedMetersPerSec = it.speed,
                    headingDegrees = it.heading,
                    timestampMillis = it.updatedAt?.toDate()?.time ?: nowMillis
                )
            }
        }

    val activeMapCode: String
        get() = when (activeTab) {
            AppTab.SHARE -> myCode
            AppTab.TRACK -> trackedCode ?: ""
        }

    val activeMapLive: Boolean
        get() = when (activeTab) {
            AppTab.SHARE -> isSharing
            AppTab.TRACK -> trackedBeacon?.sharing == true
        }

    val activeTrail: List<TrailPoint>
        get() = if (activeTab == AppTab.SHARE) senderTrail else viewerTrail

    val distanceToTrackedMeters: Double?
        get() {
            val mine = senderFix ?: return null
            val target = trackedBeacon ?: return null
            return DeviceCodeUtils.distanceMeters(mine.lat, mine.lng, target.lat, target.lng)
        }
}

class StarlightViewModel(
    private val repository: StarlightRepository,
    private val prefsStore: LocalPrefsStore,
    private val locationTracker: LocationTracker,
    private val currentUserId: String
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        StarlightUiState(
            mapLayer = prefsStore.getMapLayer(),
            myCode = prefsStore.getOrCreatePermanentCode(currentUserId),
            myLabel = prefsStore.getDeviceLabel(),
            isSharing = StarlightLocationService.serviceState.value.isRunning ||
                prefsStore.isSharingPersisted()
        )
    )
    val uiState: StateFlow<StarlightUiState> = _uiState.asStateFlow()

    val recentCodesState: StateFlow<UiState<List<RecentCode>>> =
        repository.observeRecentCodes(currentUserId)
            .map<List<RecentCode>, UiState<List<RecentCode>>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing recent codes", rootError)
                emit(UiState.Error(rootError.message ?: "Failed to load recent codes"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = UiState.Loading
            )

    private var trackingJob: Job? = null
    private var tickerJob: Job? = null

    init {
        syncPermanentCodeWithCloud()
        observeBackgroundService()
        if (locationTracker.hasLocationPermission()) {
            locationTracker.getLastKnownFix()?.let { fix ->
                _uiState.update { it.copy(senderFix = fix) }
            }
        }
        startTicker()
    }

    private fun syncPermanentCodeWithCloud() {
        val localCode = prefsStore.getOrCreatePermanentCode(currentUserId)
        val label = prefsStore.getDeviceLabel()
        viewModelScope.launch {
            val result = repository.getOrCreatePermanentDeviceCode(
                userId = currentUserId,
                localFallbackCode = localCode,
                label = label
            )
            result.onSuccess { lockedCode ->
                prefsStore.savePermanentCode(currentUserId, lockedCode)
                _uiState.update {
                    it.copy(myCode = lockedCode, isCodeLockedInCloud = true)
                }
            }.onFailure { err ->
                Log.w(TAG, "Using cached permanent code locally: ${err.message}")
            }
        }
    }

    private fun observeBackgroundService() {
        viewModelScope.launch {
            StarlightLocationService.serviceState.collect { svc ->
                _uiState.update { current ->
                    val nextTrail = if (svc.latestFix != null) {
                        appendTrail(current.senderTrail, svc.latestFix)
                    } else {
                        current.senderTrail
                    }
                    current.copy(
                        isSharing = svc.isRunning,
                        senderFix = svc.latestFix ?: current.senderFix,
                        senderLastUploadedMillis = svc.lastUploadedMillis ?: current.senderLastUploadedMillis,
                        senderTrail = nextTrail,
                        senderNotice = svc.errorMessage
                    )
                }
            }
        }
    }

    fun refreshPermissions(context: Context) {
        val snap = PermissionHelper.snapshot(context)
        _uiState.update { it.copy(permissions = snap) }
        if (snap.foregroundLocation && _uiState.value.senderFix == null) {
            locationTracker.getLastKnownFix()?.let { fix ->
                _uiState.update { it.copy(senderFix = fix) }
            }
        }
    }

    private fun startTicker() {
        tickerJob?.cancel()
        tickerJob = viewModelScope.launch {
            while (true) {
                delay(1000L)
                _uiState.update { it.copy(nowMillis = System.currentTimeMillis()) }
            }
        }
    }

    fun selectTab(tab: AppTab) {
        _uiState.update { it.copy(activeTab = tab) }
    }

    fun cycleMapLayer() {
        val all = MapLayer.entries
        val next = all[(all.indexOf(_uiState.value.mapLayer) + 1) % all.size]
        setMapLayer(next)
    }

    fun setMapLayer(layer: MapLayer) {
        prefsStore.setMapLayer(layer)
        _uiState.update { it.copy(mapLayer = layer) }
    }

    fun startBackgroundSharing(context: Context) {
        refreshPermissions(context)
        if (!PermissionHelper.hasForegroundLocation(context)) {
            _uiState.update {
                it.copy(senderNotice = "Please enable GPS / Location permission first.")
            }
            return
        }
        val state = _uiState.value
        StarlightLocationService.start(context, state.myCode, state.myLabel)
        _uiState.update {
            it.copy(
                isSharing = true,
                senderNotice = null,
                centerCommandToken = it.centerCommandToken + 1
            )
        }
    }

    fun stopBackgroundSharing(context: Context) {
        StarlightLocationService.stop(context)
        prefsStore.setSharingPersisted(false)
        _uiState.update { it.copy(isSharing = false, senderNotice = null) }
    }

    fun onSearchInputChanged(input: String) {
        _uiState.update {
            it.copy(
                searchInput = DeviceCodeUtils.normalizeCode(input),
                trackedError = null
            )
        }
    }

    fun trackCode(rawCode: String = _uiState.value.searchInput) {
        val normalized = DeviceCodeUtils.normalizeCode(rawCode)
        if (!DeviceCodeUtils.isValidCode(normalized)) {
            _uiState.update {
                it.copy(trackedError = "Enter a valid 4–12 character code (e.g. ST-8492).")
            }
            return
        }

        trackingJob?.cancel()
        _uiState.update {
            it.copy(
                searchInput = normalized,
                trackedCode = normalized,
                trackedBeacon = null,
                isTrackingLoading = true,
                trackedError = null,
                viewerTrail = emptyList()
            )
        }

        viewModelScope.launch {
            repository.saveRecentCode(currentUserId, normalized, "")
        }

        trackingJob = viewModelScope.launch {
            repository.observeDevice(normalized)
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val rootError = firestoreError ?: error
                    _uiState.update {
                        it.copy(
                            isTrackingLoading = false,
                            trackedError = rootError.message ?: "Unable to subscribe to beacon."
                        )
                    }
                }
                .collect { beacon ->
                    if (beacon == null) {
                        _uiState.update {
                            it.copy(
                                isTrackingLoading = false,
                                trackedBeacon = null,
                                trackedError = "No beacon found for $normalized yet."
                            )
                        }
                    } else {
                        _uiState.update { current ->
                            val fix = LocationFix(
                                lat = beacon.lat,
                                lng = beacon.lng,
                                accuracyMeters = beacon.accuracy,
                                speedMetersPerSec = beacon.speed,
                                headingDegrees = beacon.heading,
                                timestampMillis = beacon.updatedAt?.toDate()?.time ?: System.currentTimeMillis()
                            )
                            val wasEmpty = current.trackedBeacon == null
                            current.copy(
                                isTrackingLoading = false,
                                trackedBeacon = beacon,
                                trackedError = null,
                                viewerTrail = appendTrail(current.viewerTrail, fix),
                                centerCommandToken = if (wasEmpty) current.centerCommandToken + 1 else current.centerCommandToken
                            )
                        }
                    }
                }
        }
    }

    fun clearTrackedDevice() {
        trackingJob?.cancel()
        _uiState.update {
            it.copy(
                trackedCode = null,
                trackedBeacon = null,
                isTrackingLoading = false,
                trackedError = null,
                viewerTrail = emptyList()
            )
        }
    }

    fun removeRecentCode(code: String) {
        viewModelScope.launch {
            repository.removeRecentCode(currentUserId, code)
        }
    }

    fun requestCenterOnDevice() {
        _uiState.update { it.copy(centerCommandToken = it.centerCommandToken + 1) }
    }

    fun requestZoomIn() {
        _uiState.update { it.copy(zoomInCommandToken = it.zoomInCommandToken + 1) }
    }

    fun requestZoomOut() {
        _uiState.update { it.copy(zoomOutCommandToken = it.zoomOutCommandToken + 1) }
    }

    private fun appendTrail(existing: List<TrailPoint>, fix: LocationFix): List<TrailPoint> {
        val last = existing.lastOrNull()
        if (last != null) {
            val moved = DeviceCodeUtils.distanceMeters(last.lat, last.lng, fix.lat, fix.lng)
            // Ignore small stationary GPS jitter so trail stays clean while stopped
            if (moved < 5.0) return existing
        }
        return (existing + TrailPoint(fix.lat, fix.lng)).takeLast(40)
    }

    override fun onCleared() {
        super.onCleared()
        trackingJob?.cancel()
        tickerJob?.cancel()
    }

    private companion object {
        const val TAG = "StarlightVM"
    }
}
