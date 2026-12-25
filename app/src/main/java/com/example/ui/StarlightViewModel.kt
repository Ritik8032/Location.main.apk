package com.example.ui

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AppTab
import com.example.data.DeviceBeacon
import com.example.data.DeviceCodeUtils
import com.example.data.HistoryDateUtils
import com.example.data.HistoryExporter
import com.example.data.HistoryPoint
import com.example.data.HistoryVisit
import com.example.data.LocalPrefsStore
import com.example.data.LocationFix
import com.example.data.LocationHistoryStore
import com.example.data.LocationTracker
import com.example.data.MapLayer
import com.example.data.RecentCode
import com.example.data.ReverseGeocoder
import com.example.data.StarlightRepository
import com.example.data.TrailPoint
import com.example.data.UiState
import com.example.data.VisitClusterer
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
    // 7-day Location History & Timeline
    val selectedDayOffset: Int = 0,
    val historySearchQuery: String = "",
    val allHistoryPoints: List<HistoryPoint> = emptyList(),
    val allVisitsLast7Days: List<HistoryVisit> = emptyList(),
    val dayPointCounts: Map<Int, Int> = emptyMap(),
    val selectedStopId: String? = null,
    val focusedStopToken: Pair<String, Int>? = null,
    val historyFitToken: Int = 0,
    val isGeocodingHistory: Boolean = false,
    // Map camera controls
    val centerCommandToken: Int = 0,
    val zoomInCommandToken: Int = 0,
    val zoomOutCommandToken: Int = 0,
    val nowMillis: Long = System.currentTimeMillis()
) {
    val activeMapPosition: LocationFix?
        get() = when (activeTab) {
            AppTab.SHARE -> senderFix
            AppTab.HISTORY -> senderFix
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
            AppTab.SHARE, AppTab.HISTORY -> myCode
            AppTab.TRACK -> trackedCode ?: ""
        }

    val activeMapLive: Boolean
        get() = when (activeTab) {
            AppTab.SHARE, AppTab.HISTORY -> isSharing
            AppTab.TRACK -> trackedBeacon?.sharing == true
        }

    val activeTrail: List<TrailPoint>
        get() = when (activeTab) {
            AppTab.SHARE -> senderTrail
            AppTab.TRACK -> viewerTrail
            AppTab.HISTORY -> emptyList()
        }

    val selectedDayPoints: List<HistoryPoint>
        get() {
            val start = HistoryDateUtils.dayStartMillis(selectedDayOffset, nowMillis)
            val end = HistoryDateUtils.dayEndMillis(selectedDayOffset, nowMillis)
            return allHistoryPoints.filter { it.timestampMillis in start..end }
        }

    val selectedDayVisits: List<HistoryVisit>
        get() = allVisitsLast7Days.filter { it.dayOffset == selectedDayOffset }

    val selectedDayDistanceMeters: Double
        get() = VisitClusterer.routeDistanceMeters(selectedDayPoints)

    val filteredAllVisits: List<HistoryVisit>
        get() {
            val q = historySearchQuery.trim().lowercase()
            if (q.isEmpty()) return selectedDayVisits
            return allVisitsLast7Days.filter { v ->
                v.placeName.lowercase().contains(q) ||
                    v.dateLabel.lowercase().contains(q) ||
                    v.dayKey.lowercase().contains(q) ||
                    HistoryDateUtils.shortDayChipLabel(v.dayOffset).lowercase().contains(q) ||
                    v.timeRangeText.lowercase().contains(q)
            }.sortedByDescending { it.arrivalMillis }
        }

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
    private val historyStore: LocationHistoryStore,
    private val reverseGeocoder: ReverseGeocoder,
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
    private var geocodeJob: Job? = null
    private var focusCounter: Int = 0

    init {
        syncPermanentCodeWithCloud()
        observeBackgroundService()
        observeLocationHistory()
        if (locationTracker.hasLocationPermission()) {
            locationTracker.getLastKnownFix()?.let { fix ->
                _uiState.update { it.copy(senderFix = fix) }
                viewModelScope.launch { historyStore.recordPoint(fix) }
            }
        }
        startTicker()
    }

    private fun observeLocationHistory() {
        viewModelScope.launch {
            reverseGeocoder.ensureLoaded()
            historyStore.ensureLoaded()
            historyStore.points.collect { pts ->
                rebuildHistoryDerived(pts)
            }
        }
    }

    private fun rebuildHistoryDerived(allPoints: List<HistoryPoint>) {
        val now = System.currentTimeMillis()
        val counts = mutableMapOf<Int, Int>()
        val visitsAll = mutableListOf<HistoryVisit>()

        for (dayOffset in 0..HistoryDateUtils.MAX_HISTORY_DAYS) {
            val start = HistoryDateUtils.dayStartMillis(dayOffset, now)
            val end = HistoryDateUtils.dayEndMillis(dayOffset, now)
            val dayPts = allPoints.filter { it.timestampMillis in start..end }
            counts[dayOffset] = dayPts.size
            if (dayPts.isNotEmpty()) {
                visitsAll += VisitClusterer.clusterDay(
                    points = dayPts,
                    dayOffset = dayOffset,
                    placeNameLookup = { lat, lng -> reverseGeocoder.getCachedName(lat, lng) },
                    nowMillis = now
                )
            }
        }

        _uiState.update {
            it.copy(
                allHistoryPoints = allPoints,
                allVisitsLast7Days = visitsAll,
                dayPointCounts = counts
            )
        }

        val uncached = visitsAll.filter { reverseGeocoder.getCachedName(it.lat, it.lng) == null }
        if (uncached.isNotEmpty()) {
            scheduleReverseGeocoding(uncached)
        }
    }

    private fun scheduleReverseGeocoding(visits: List<HistoryVisit>) {
        if (geocodeJob?.isActive == true) return
        geocodeJob = viewModelScope.launch {
            _uiState.update { it.copy(isGeocodingHistory = true) }
            var resolvedAny = false
            for (visit in visits.take(20)) {
                val name = reverseGeocoder.resolvePlaceName(visit.lat, visit.lng)
                if (!name.isNullOrBlank()) {
                    resolvedAny = true
                }
            }
            _uiState.update { it.copy(isGeocodingHistory = false) }
            if (resolvedAny) {
                rebuildHistoryDerived(_uiState.value.allHistoryPoints)
            }
        }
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
                viewModelScope.launch { historyStore.recordPoint(fix) }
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
        _uiState.update {
            it.copy(
                activeTab = tab,
                historyFitToken = if (tab == AppTab.HISTORY) it.historyFitToken + 1 else it.historyFitToken
            )
        }
    }

    fun selectHistoryDay(dayOffset: Int) {
        _uiState.update {
            it.copy(
                activeTab = AppTab.HISTORY,
                selectedDayOffset = dayOffset.coerceIn(0, HistoryDateUtils.MAX_HISTORY_DAYS),
                historySearchQuery = "",
                selectedStopId = null,
                focusedStopToken = null,
                historyFitToken = it.historyFitToken + 1
            )
        }
    }

    fun onHistorySearchChanged(query: String) {
        _uiState.update { it.copy(historySearchQuery = query) }
    }

    fun focusHistoryVisit(visit: HistoryVisit) {
        focusCounter++
        _uiState.update {
            it.copy(
                activeTab = AppTab.HISTORY,
                selectedDayOffset = visit.dayOffset,
                selectedStopId = visit.id,
                focusedStopToken = visit.id to focusCounter
            )
        }
    }

    fun onMapStopClicked(stopId: String) {
        val match = _uiState.value.allVisitsLast7Days.firstOrNull { it.id == stopId } ?: return
        _uiState.update {
            it.copy(selectedStopId = match.id)
        }
    }

    fun clearSelectedDayHistory() {
        val offset = _uiState.value.selectedDayOffset
        viewModelScope.launch {
            historyStore.clearDay(offset)
            _uiState.update { it.copy(selectedStopId = null, focusedStopToken = null) }
        }
    }

    fun clearAllHistory() {
        viewModelScope.launch {
            historyStore.clearAll()
            _uiState.update { it.copy(selectedStopId = null, focusedStopToken = null) }
        }
    }

    fun exportHistoryJson(context: Context): Boolean {
        val s = _uiState.value
        val isSearching = s.historySearchQuery.isNotBlank()
        val points = if (isSearching) s.allHistoryPoints else s.selectedDayPoints
        val visits = if (isSearching) s.filteredAllVisits else s.selectedDayVisits
        if (points.isEmpty() && visits.isEmpty()) return false
        val label = if (isSearching) "Last_7_Days" else HistoryDateUtils.dayKey(
            HistoryDateUtils.dayStartMillis(s.selectedDayOffset, s.nowMillis)
        )
        val json = HistoryExporter.buildJson(points, visits, label)
        return HistoryExporter.shareFile(
            context = context,
            fileName = "starlight_history_$label.json",
            mimeType = "application/json",
            content = json,
            title = "Export Starlight History (JSON)"
        )
    }

    fun exportHistoryGpx(context: Context): Boolean {
        val s = _uiState.value
        val isSearching = s.historySearchQuery.isNotBlank()
        val points = if (isSearching) s.allHistoryPoints else s.selectedDayPoints
        val visits = if (isSearching) s.filteredAllVisits else s.selectedDayVisits
        if (points.isEmpty() && visits.isEmpty()) return false
        val label = if (isSearching) "Last_7_Days" else HistoryDateUtils.dayKey(
            HistoryDateUtils.dayStartMillis(s.selectedDayOffset, s.nowMillis)
        )
        val gpx = HistoryExporter.buildGpx(points, visits, label)
        return HistoryExporter.shareFile(
            context = context,
            fileName = "starlight_history_$label.gpx",
            mimeType = "application/gpx+xml",
            content = gpx,
            title = "Export Starlight History (GPX)"
        )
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
            if (moved < 5.0) return existing
        }
        return (existing + TrailPoint(fix.lat, fix.lng)).takeLast(40)
    }

    override fun onCleared() {
        super.onCleared()
        trackingJob?.cancel()
        tickerJob?.cancel()
        geocodeJob?.cancel()
    }

    private companion object {
        const val TAG = "StarlightVM"
    }
}
