package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.DeviceCodeUtils
import com.example.data.LocalPrefsStore
import com.example.data.LocationFix
import com.example.data.LocationHistoryStore
import com.example.data.LocationTracker
import com.example.data.StarlightRepository
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class BeaconServiceState(
    val isRunning: Boolean = false,
    val activeCode: String = "",
    val latestFix: LocationFix? = null,
    val lastUploadedMillis: Long? = null,
    val errorMessage: String? = null
)

class StarlightLocationService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var locationJob: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private lateinit var locationTracker: LocationTracker
    private lateinit var repository: StarlightRepository
    private lateinit var prefsStore: LocalPrefsStore
    private lateinit var historyStore: LocationHistoryStore
    private var lastUploadAtMs: Long = 0L
    private var activeCode: String = ""
    private var activeLabel: String = "My Device"

    override fun onCreate() {
        super.onCreate()
        locationTracker = LocationTracker(applicationContext)
        prefsStore = LocalPrefsStore(applicationContext)
        historyStore = LocationHistoryStore.getInstance(applicationContext)
        val db = FirebaseFirestore.getInstance(getString(R.string.firestore_database_id))
        repository = StarlightRepository(db)
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopBeaconSharing(updateRemoteStatus = true)
                return START_NOT_STICKY
            }
            ACTION_START, null -> {
                val uid = Firebase.auth.currentUser?.uid
                val passedCode = intent?.getStringExtra(EXTRA_DEVICE_CODE)
                activeCode = when {
                    !passedCode.isNullOrBlank() -> DeviceCodeUtils.normalizeCode(passedCode)
                    !uid.isNullOrBlank() -> prefsStore.getOrCreatePermanentCode(uid)
                    else -> ""
                }
                activeLabel = intent?.getStringExtra(EXTRA_DEVICE_LABEL)
                    ?.takeIf { it.isNotBlank() }
                    ?: prefsStore.getDeviceLabel()

                if (activeCode.isBlank() || uid.isNullOrBlank()) {
                    Log.w(TAG, "Cannot start sharing without signed-in user or valid code.")
                    stopSelf()
                    return START_NOT_STICKY
                }

                startForegroundSafe(buildNotification("Broadcasting beacon $activeCode", activeCode))
                acquireWakeLock()
                prefsStore.setSharingPersisted(true)
                _serviceState.update {
                    it.copy(isRunning = true, activeCode = activeCode, errorMessage = null)
                }
                startLocationLoop()
                return START_STICKY
            }
            else -> return START_STICKY
        }
    }

    private fun startForegroundSafe(notification: Notification) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to enter foreground location mode", e)
            _serviceState.update {
                it.copy(isRunning = false, errorMessage = e.localizedMessage ?: "Background service blocked.")
            }
            stopSelf()
        }
    }

    private fun startLocationLoop() {
        locationJob?.cancel()
        if (!locationTracker.hasLocationPermission()) {
            _serviceState.update {
                it.copy(isRunning = false, errorMessage = "Please grant GPS / Location permission.")
            }
            stopBeaconSharing(updateRemoteStatus = false)
            return
        }

        locationJob = serviceScope.launch {
            locationTracker.observeLocationUpdates(minTimeMs = 2000L, minDistanceMeters = 1f)
                .catch { error ->
                    Log.e(TAG, "Location stream failed", error)
                    _serviceState.update {
                        it.copy(errorMessage = error.localizedMessage ?: "GPS signal error.")
                    }
                }
                .collect { fix ->
                    _serviceState.update {
                        it.copy(latestFix = fix, errorMessage = null)
                    }
                    serviceScope.launch {
                        historyStore.recordPoint(fix)
                    }
                    uploadFixThrottled(fix)
                }
        }
    }

    private suspend fun uploadFixThrottled(fix: LocationFix) {
        val now = System.currentTimeMillis()
        if (now - lastUploadAtMs < 2000L) return
        lastUploadAtMs = now
        val result = repository.upsertDeviceBeacon(
            code = activeCode,
            label = activeLabel,
            fix = fix,
            sharing = true
        )
        result.onSuccess {
            val uploadedAt = System.currentTimeMillis()
            _serviceState.update {
                it.copy(lastUploadedMillis = uploadedAt, errorMessage = null)
            }
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            val accText = DeviceCodeUtils.formatAccuracy(fix.accuracyMeters)
            nm?.notify(
                NOTIFICATION_ID,
                buildNotification("Live • $activeCode • GPS $accText", activeCode)
            )
        }.onFailure { err ->
            _serviceState.update {
                it.copy(errorMessage = err.localizedMessage ?: "Failed to save location.")
            }
        }
    }

    private fun stopBeaconSharing(updateRemoteStatus: Boolean) {
        locationJob?.cancel()
        locationJob = null
        prefsStore.setSharingPersisted(false)
        val codeToPause = activeCode
        _serviceState.update {
            it.copy(isRunning = false)
        }
        releaseWakeLock()
        if (updateRemoteStatus && codeToPause.isNotBlank() && Firebase.auth.currentUser != null) {
            serviceScope.launch {
                repository.setSharingStatus(codeToPause, false)
            }
        }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun acquireWakeLock() {
        try {
            if (wakeLock?.isHeld == true) return
            val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
            wakeLock = pm.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                "Starlight::BeaconWakeLock"
            ).apply {
                setReferenceCounted(false)
                acquire(4 * 60 * 60 * 1000L) // Safe 4h max window per start
            }
        } catch (e: Exception) {
            Log.w(TAG, "Unable to acquire WakeLock: ${e.message}")
        }
    }

    private fun releaseWakeLock() {
        try {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
            }
        } catch (_: Exception) {
        } finally {
            wakeLock = null
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notification_channel_desc)
                setShowBadge(false)
            }
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            nm?.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(contentText: String, code: String): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val stopIntent = Intent(this, StarlightLocationService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Starlight Beacon ($code)")
            .setContentText(contentText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(openPending)
            .addAction(0, getString(R.string.stop_sharing), stopPending)
            .build()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        locationJob?.cancel()
        releaseWakeLock()
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "StarlightService"
        private const val CHANNEL_ID = "starlight_beacon_channel"
        private const val NOTIFICATION_ID = 7042
        const val ACTION_START = "com.example.action.START_BEACON"
        const val ACTION_STOP = "com.example.action.STOP_BEACON"
        const val EXTRA_DEVICE_CODE = "extra_device_code"
        const val EXTRA_DEVICE_LABEL = "extra_device_label"

        private val _serviceState = MutableStateFlow(BeaconServiceState())
        val serviceState: StateFlow<BeaconServiceState> = _serviceState.asStateFlow()

        fun start(context: Context, code: String, label: String) {
            val intent = Intent(context.applicationContext, StarlightLocationService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_DEVICE_CODE, code)
                putExtra(EXTRA_DEVICE_LABEL, label)
            }
            ContextCompat.startForegroundService(context.applicationContext, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context.applicationContext, StarlightLocationService::class.java).apply {
                action = ACTION_STOP
            }
            try {
                context.applicationContext.startService(intent)
            } catch (_: Exception) {
                context.applicationContext.stopService(intent)
            }
        }
    }
}
