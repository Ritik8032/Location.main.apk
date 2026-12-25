package com.example.ui

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.credentials.CredentialManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.R
import com.example.auth.performSignOut
import com.example.data.AppTab
import com.example.data.HistoryDateUtils
import com.example.data.LocalPrefsStore
import com.example.data.LocationHistoryStore
import com.example.data.LocationTracker
import com.example.data.ReverseGeocoder
import com.example.data.StarlightRepository
import com.example.ui.components.BackgroundPermissionsDialog
import com.example.ui.components.MapSideControls
import com.example.ui.components.StarlightBottomBar
import com.example.ui.components.StarlightMapView
import com.example.ui.theme.CardSlateSurface
import com.example.ui.theme.GlassBorderCyan
import com.example.ui.theme.GlassCardFill
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.InkSecondary
import com.example.ui.theme.NeonCyan
import com.example.util.PermissionHelper
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch

@Composable
fun StarlightApp(
    currentUser: FirebaseUser
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: StarlightViewModel = viewModel(
        key = currentUser.uid,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                StarlightViewModel(
                    repository = StarlightRepository(db),
                    prefsStore = LocalPrefsStore(app),
                    locationTracker = LocationTracker(app),
                    historyStore = LocationHistoryStore.getInstance(app),
                    reverseGeocoder = ReverseGeocoder.getInstance(app),
                    currentUserId = currentUser.uid
                )
            }
        }
    )

    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val recentCodesState by viewModel.recentCodesState.collectAsStateWithLifecycle()
    var showAccountMenu by remember { mutableStateOf(false) }
    var showPermissionsDialog by remember { mutableStateOf(false) }
    var showClearHistoryDialog by remember { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshPermissions(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        viewModel.refreshPermissions(context)
    }

    val fgLocationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.refreshPermissions(context)
    }

    val bgLocationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        viewModel.refreshPermissions(context)
    }

    val notificationsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        viewModel.refreshPermissions(context)
    }

    val launchForegroundLocation = {
        fgLocationLauncher.launch(
            arrayOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION
            )
        )
    }

    val launchBackgroundLocation = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            bgLocationLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
        }
    }

    val launchNotifications = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationsLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    val copiedMessage = stringResource(R.string.code_copied)
    val exportEmptyMessage = stringResource(R.string.export_empty)
    val clearedMessage = stringResource(R.string.history_cleared)

    val showHistoryOnMap = state.activeTab == AppTab.HISTORY
    val mapHistoryPoints = if (showHistoryOnMap) state.selectedDayPoints else emptyList()
    val mapHistoryStops = if (showHistoryOnMap) {
        if (state.historySearchQuery.isNotBlank()) state.filteredAllVisits else state.selectedDayVisits
    } else {
        emptyList()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF081224))
    ) {
        // Full-screen interactive Starlight Map
        StarlightMapView(
            layer = state.mapLayer,
            activeTab = state.activeTab,
            position = state.activeMapPosition,
            codeLabel = state.activeMapCode,
            isLive = state.activeMapLive,
            trail = state.activeTrail,
            historyPoints = mapHistoryPoints,
            historyStops = mapHistoryStops,
            historyFitToken = state.historyFitToken,
            focusedStopToken = state.focusedStopToken,
            centerCommandToken = state.centerCommandToken,
            zoomInCommandToken = state.zoomInCommandToken,
            zoomOutCommandToken = state.zoomOutCommandToken,
            onStopMarkerClicked = viewModel::onMapStopClicked,
            modifier = Modifier
                .fillMaxSize()
                .zIndex(0f)
        )

        // Top floating header + Viewer search bar
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp)
                .widthIn(max = 560.dp)
                .align(Alignment.TopCenter)
                .zIndex(3f),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = GlassCardFill,
                    border = BorderStroke(1.dp, GlassBorderCyan)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(NeonCyan)
                        )
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.5.sp
                            ),
                            color = InkPrimary
                        )
                    }
                }

                Box {
                    Surface(
                        shape = CircleShape,
                        color = GlassCardFill,
                        border = BorderStroke(1.dp, GlassBorderCyan.copy(alpha = 0.45f))
                    ) {
                        IconButton(
                            onClick = { showAccountMenu = true },
                            modifier = Modifier.testTag("account_menu_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.AccountCircle,
                                contentDescription = stringResource(R.string.account_menu),
                                tint = NeonCyan,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    DropdownMenu(
                        expanded = showAccountMenu,
                        onDismissRequest = { showAccountMenu = false },
                        containerColor = CardSlateSurface
                    ) {
                        currentUser.email?.let { email ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = email,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = InkSecondary
                                    )
                                },
                                onClick = { showAccountMenu = false },
                                enabled = false
                            )
                        }
                        DropdownMenuItem(
                            text = {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.Logout,
                                        contentDescription = null,
                                        tint = NeonCyan,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = stringResource(R.string.sign_out),
                                        color = InkPrimary
                                    )
                                }
                            },
                            onClick = {
                                showAccountMenu = false
                                viewModel.stopBackgroundSharing(context)
                                viewModel.clearTrackedDevice()
                                performSignOut(
                                    credentialManager = credentialManager,
                                    scope = scope
                                )
                            }
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = state.activeTab == AppTab.TRACK,
                enter = fadeIn() + slideInVertically { -it / 2 },
                exit = fadeOut() + slideOutVertically { -it / 2 }
            ) {
                TrackSearchBar(
                    state = state,
                    recentCodesState = recentCodesState,
                    onInputChange = viewModel::onSearchInputChanged,
                    onTrackClick = viewModel::trackCode,
                    onRemoveRecent = viewModel::removeRecentCode
                )
            }
        }

        // Right-side map layer, zoom & center controls anchored safely below top bar
        // so bottom Day Selector and History Timeline sheets never cover or block taps.
        val controlsTopPadding = if (state.activeTab == AppTab.TRACK) 186.dp else 72.dp
        MapSideControls(
            currentLayer = state.mapLayer,
            hasMarker = state.activeMapPosition != null || mapHistoryPoints.isNotEmpty() || mapHistoryStops.isNotEmpty(),
            onCycleLayer = viewModel::cycleMapLayer,
            onCenter = viewModel::requestCenterOnDevice,
            onZoomIn = viewModel::requestZoomIn,
            onZoomOut = viewModel::requestZoomOut,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(top = controlsTopPadding, end = 12.dp)
                .zIndex(4f)
        )

        // Bottom stacked Day Selector Bar + active telemetry/history sheet + floating tab bar
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 560.dp)
                .align(Alignment.BottomCenter)
                .imePadding()
                .zIndex(3f)
        ) {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
            ) { data ->
                Snackbar(
                    snackbarData = data,
                    containerColor = Color(0xEE0F172A),
                    contentColor = InkPrimary,
                    shape = RoundedCornerShape(14.dp)
                )
            }

            // Horizontally scrollable Day Selector pill bar (Today .. 7 Days Ago)
            AnimatedVisibility(
                visible = state.activeTab != AppTab.TRACK,
                enter = fadeIn() + slideInVertically { it / 2 },
                exit = fadeOut() + slideOutVertically { it / 2 }
            ) {
                DaySelectorBar(
                    selectedDayOffset = state.selectedDayOffset,
                    dayPointCounts = state.dayPointCounts,
                    onSelectDay = viewModel::selectHistoryDay,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
            }

            AnimatedContent(
                targetState = state.activeTab,
                transitionSpec = {
                    (fadeIn() + slideInVertically { it / 4 }) togetherWith
                        (fadeOut() + slideOutVertically { it / 4 })
                },
                label = "active_tab_sheet",
                modifier = Modifier.padding(horizontal = 14.dp)
            ) { tab ->
                when (tab) {
                    AppTab.SHARE -> ShareDeviceSheet(
                        state = state,
                        onCopyCode = {
                            val clipboard =
                                context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            clipboard?.setPrimaryClip(
                                ClipData.newPlainText("Starlight Code", state.myCode)
                            )
                            scope.launch {
                                snackbarHostState.showSnackbar("$copiedMessage: ${state.myCode}")
                            }
                        },
                        onToggleSharing = {
                            if (state.isSharing) {
                                viewModel.stopBackgroundSharing(context)
                            } else {
                                if (!state.permissions.foregroundLocation) {
                                    showPermissionsDialog = true
                                    launchForegroundLocation()
                                } else {
                                    viewModel.startBackgroundSharing(context)
                                    if (!state.permissions.allGranted) {
                                        showPermissionsDialog = true
                                    }
                                }
                            }
                        },
                        onOpenPermissions = {
                            viewModel.refreshPermissions(context)
                            showPermissionsDialog = true
                        }
                    )

                    AppTab.TRACK -> TrackInfoCard(
                        state = state,
                        onCenterClick = viewModel::requestCenterOnDevice,
                        onClearClick = viewModel::clearTrackedDevice
                    )

                    AppTab.HISTORY -> HistoryTimelineSheet(
                        state = state,
                        onSearchChange = viewModel::onHistorySearchChanged,
                        onVisitClick = viewModel::focusHistoryVisit,
                        onExportJson = {
                            val ok = viewModel.exportHistoryJson(context)
                            if (!ok) {
                                scope.launch { snackbarHostState.showSnackbar(exportEmptyMessage) }
                            }
                        },
                        onExportGpx = {
                            val ok = viewModel.exportHistoryGpx(context)
                            if (!ok) {
                                scope.launch { snackbarHostState.showSnackbar(exportEmptyMessage) }
                            }
                        },
                        onClearClick = { showClearHistoryDialog = true }
                    )
                }
            }

            Spacer(modifier = Modifier.height(2.dp))

            StarlightBottomBar(
                activeTab = state.activeTab,
                onSelectTab = viewModel::selectTab
            )
        }

        if (showPermissionsDialog) {
            BackgroundPermissionsDialog(
                snapshot = state.permissions,
                onRequestForegroundLocation = launchForegroundLocation,
                onRequestBackgroundLocation = launchBackgroundLocation,
                onRequestNotifications = launchNotifications,
                onRequestBatteryUnrestricted = {
                    PermissionHelper.requestIgnoreBatteryOptimizations(context)
                },
                onDismiss = {
                    viewModel.refreshPermissions(context)
                    showPermissionsDialog = false
                }
            )
        }

        if (showClearHistoryDialog) {
            ClearHistoryDialog(
                selectedDayLabel = HistoryDateUtils.shortDayChipLabel(state.selectedDayOffset),
                onClearDay = {
                    showClearHistoryDialog = false
                    viewModel.clearSelectedDayHistory()
                    scope.launch { snackbarHostState.showSnackbar(clearedMessage) }
                },
                onClearAll = {
                    showClearHistoryDialog = false
                    viewModel.clearAllHistory()
                    scope.launch { snackbarHostState.showSnackbar(clearedMessage) }
                },
                onDismiss = { showClearHistoryDialog = false }
            )
        }
    }
}
