package com.yvii.vietnav.wazemod

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import com.yvii.vietnav.CompanionSettings
import com.yvii.vietnav.SpeedProvider
import com.yvii.vietnav.notification.NavigationNotificationListener
import com.yvii.vietnav.state.NavHub
import com.yvii.vietnav.xms.XmsWearableMessenger

class WazeModRelayService : Service() {
    private lateinit var handler: Handler
    private lateinit var messenger: XmsWearableMessenger
    private lateinit var client: WazeModClient
    private var wasNavigating = false
    private var lastSpeedVal = -1
    private var lastSpeedSentAt = 0L
    private var lastSignature = ""
    private var lastRouteKey = ""
    private var lastFreeRoamKey = ""
    private var lastFreeRoamSig = ""
    private var lastFreeRoamSentAt = 0L
    private var lastSentAt = 0L
    private var lastSeenHandshakeSeq = 0L
    private var lastHandledFailureAt = 0L
    private var lastCamPresent = false
    private var camClearPendingAt = 0L
    private var pendingEndOfRoute: Runnable? = null
    private var pendingEndSnapshot: Bundle? = null
    private var pendingNavSnapshot: Bundle? = null
    private var pendingNavFlush: Runnable? = null
    private var pendingFreeRoamSnapshot: Bundle? = null
    private var pendingFreeRoamFlush: Runnable? = null
    private var inForeground = false

    override fun onCreate() {
        super.onCreate()
        handler = Handler(Looper.getMainLooper())
        messenger = XmsWearableMessenger(this) { }
        client = WazeModClient(this, handler)
        client.listener = object : WazeModClient.Listener {
            override fun onSnapshot(snapshot: Bundle) {
                handleSnapshot(snapshot)
            }

            override fun onRevoked() {
                publishStatus("WazeMod: quyền đã bị thu hồi, dừng truyền")
                stopRelay()
                stopSelf()
            }

            override fun onNeedsConsent() {
                needsConsent = true
                linkActive = false
                publishStatus("WazeMod: cần được cấp quyền trong Waze Mod")
            }

            override fun onState(state: String) {
                publishStatus(state)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopRelay()
                stopSelf()
                return START_NOT_STICKY
            }
            else -> {
                if (!CompanionSettings.wazeSourceEnabled(this)) {
                    stopRelay()
                    stopSelf()
                    return START_NOT_STICKY
                }
                startAsForeground()
                client.bind()
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        stopRelay()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startAsForeground() {
        if (inForeground) return
        val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Waze to Band relay",
                NotificationManager.IMPORTANCE_LOW
            )
            manager.createNotificationChannel(channel)
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        val notification = builder
            .setContentTitle("VietNav - Waze relay")
            .setContentText("Đưa dữ liệu dẫn đường Waze Mod lên band")
            .setSmallIcon(android.R.drawable.ic_menu_directions)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
                )
            } catch (_: Exception) {
                startForeground(NOTIFICATION_ID, notification)
            }
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        inForeground = true
    }

    private fun handleSnapshot(snapshot: Bundle) {
        if (CompanionSettings.navSource(this) == CompanionSettings.NAV_SOURCE_GMAPS) {
            stopRelay()
            stopSelf()
            return
        }

        val currentHandshakeSeq = XmsWearableMessenger.handshakeSeq
        if (currentHandshakeSeq != lastSeenHandshakeSeq) {
            lastSeenHandshakeSeq = currentHandshakeSeq
            resetDedupState()
        }
        val failAt = XmsWearableMessenger.lastSendFailedAt
        if (failAt > lastHandledFailureAt && failAt >= lastSentAt) {
            lastHandledFailureAt = failAt
            resetDedupState()
        }

        val navigating = snapshot.getBoolean("navigating", false)
        if (!navigating) {
            clearPendingNavFlush()
            wazeNavigating = false
            NavHub.updateWaze(linkActive, false, needsConsent, lastStatus)
            if (CompanionSettings.navSource(this) == CompanionSettings.NAV_SOURCE_AUTO &&
                NavigationNotificationListener.isGoogleMapsActive()
            ) {
                cancelPendingEndOfRoute()
                clearPendingFreeRoamFlush()
                wasNavigating = false
                SpeedProvider.syncSpeedSource(this)
                return
            }
            if (wasNavigating) {
                pendingEndSnapshot = snapshot
                if (pendingEndOfRoute == null) {
                    val task = Runnable {
                        pendingEndOfRoute = null
                        wasNavigating = false
                        val finalSnapshot = pendingEndSnapshot ?: snapshot
                        pendingEndSnapshot = null
                        resetDedupState()
                        handleFreeRoamSnapshot(finalSnapshot, force = true)
                    }
                    pendingEndOfRoute = task
                    handler.postDelayed(task, END_OF_ROUTE_DEBOUNCE_MS)
                }
                return
            }
            handleFreeRoamSnapshot(snapshot, force = false)
            return
        }

        cancelPendingEndOfRoute()
        clearPendingFreeRoamFlush()
        lastFreeRoamKey = ""
        lastFreeRoamSig = ""
        wasNavigating = true
        wazeNavigating = true
        lastWazeNavAt = SystemClock.elapsedRealtime()
        linkActive = true
        NavHub.updateWaze(linkActive, true, needsConsent, lastStatus)
        SpeedProvider.syncSpeedSource(this)

        val useWazeSpeed = CompanionSettings.effectiveSpeedSource(this) == CompanionSettings.SPEED_SOURCE_WAZE
        val profile = WazePayload.TargetProfile.resolve(
            XmsWearableMessenger.connectedDeviceType,
            XmsWearableMessenger.peerProtocolVersion
        )
        val payload = WazePayload.fromSnapshot(snapshot, System.currentTimeMillis(), useWazeSpeed, profile) ?: return

        val camAlert = WazePayload.firstAlert(snapshot)
        val camKey = camAlert?.type.orEmpty()
        val camDistBucket = camAlert?.let { camDistanceBucketFor(it.meters) } ?: -1
        val limit = snapshot.getInt("speed_limit", -1)
        val thenTurn = if (profile.includeWatchFields) snapshot.getInt("then_turn", 0) else 0
        val lanesKey = if (profile.includeWatchFields) WazePayload.encodeLanes(WazePayload.extractLanes(snapshot)).orEmpty() else ""
        val avgZone = if (profile.includeRemAndAvg) WazePayload.extractAvgZone(snapshot) else null
        val avgBucket = avgZone?.let { "${it.recommendedSpeedKmh}:${camDistanceBucketFor(it.remainingMeters)}" }.orEmpty()
        val remBucket = if (profile.includeRemAndAvg) snapshot.getInt("remaining_m", -1).let { if (it >= 0) it / 100 else -1 } else -1

        val routeKey = snapshot.getInt("turn", 0).toString() + "/" +
            snapshot.getInt("roundabout_exit", 0) + "|" +
            snapshot.getString("next_street").orEmpty() + "|" +
            limit + "|" +
            camKey + "|" +
            thenTurn + "|" +
            lanesKey + "|" +
            profile.name
        val signature = routeKey + "|" +
            distanceBucket(snapshot.getInt("turn_distance_m", -1)) + "|" +
            camDistBucket + "|" +
            avgBucket + "|" +
            remBucket + "|" +
            snapshot.getString("eta_clock").orEmpty()

        val now = SystemClock.elapsedRealtime()
        val camClearDue = checkCamClearDue(camAlert != null, now)
        val routeChanged = routeKey != lastRouteKey
        val activeRefreshDue = (camAlert != null || limit > 0) && (now - lastSentAt >= ACTIVE_REFRESH_MS)
        val minInterval = if (routeChanged) MIN_ROUTE_INTERVAL_MS else MIN_SEND_INTERVAL_MS
        if (routeChanged || signature != lastSignature || activeRefreshDue || camClearDue) {
            val elapsed = now - lastSentAt
            if (elapsed >= minInterval) {
                clearPendingNavFlush()
                lastRouteKey = routeKey
                lastSignature = signature
                if (camAlert != null || camClearDue) {
                    camClearPendingAt = 0L
                }
                if (useWazeSpeed) {
                    val speed = snapshot.getInt("speed", -1)
                    if (speed >= 0) {
                        lastSpeedVal = speed
                        lastSpeedSentAt = now
                    }
                }
                send(payload, allowLaunch = true)
            } else {
                pendingNavSnapshot = snapshot
                if (pendingNavFlush == null) {
                    val delay = (minInterval - elapsed).coerceAtLeast(20L) + 5L
                    val flushTask = Runnable {
                        pendingNavFlush = null
                        val latest = pendingNavSnapshot
                        pendingNavSnapshot = null
                        if (latest != null) {
                            handleSnapshot(latest)
                        }
                    }
                    pendingNavFlush = flushTask
                    handler.postDelayed(flushTask, delay)
                }
            }
            return
        }

        if (pendingNavFlush == null && useWazeSpeed && now - lastSentAt >= 1000L) {
            pushWazeSpeedOnly(snapshot.getInt("speed", -1))
        }
    }

    private fun handleFreeRoamSnapshot(snapshot: Bundle, force: Boolean) {
        linkActive = true
        SpeedProvider.syncSpeedSource(this)

        val useWazeSpeed = CompanionSettings.effectiveSpeedSource(this) == CompanionSettings.SPEED_SOURCE_WAZE
        val profile = WazePayload.TargetProfile.resolve(
            XmsWearableMessenger.connectedDeviceType,
            XmsWearableMessenger.peerProtocolVersion
        )
        val speed = snapshot.getInt("speed", -1)
        val limit = snapshot.getInt("speed_limit", -1)
        val street = snapshot.getString("current_street").orEmpty()
        val camAlert = WazePayload.firstAlert(snapshot)
        val camKey = camAlert?.type.orEmpty()
        val camDistBucket = camAlert?.let { camDistanceBucketFor(it.meters) } ?: -1
        val avgZone = if (profile.includeRemAndAvg) WazePayload.extractAvgZone(snapshot) else null
        val avgKey = avgZone?.let { "${it.recommendedSpeedKmh}:${camDistanceBucketFor(it.remainingMeters)}" }.orEmpty()
        val hasRoadInfo = limit > 0 || camAlert != null || avgZone != null || street.isNotBlank() || speed >= 3

        if (!force && !hasRoadInfo && lastFreeRoamSentAt == 0L) {
            return
        }

        val freeRoamKey = "$street|$limit|$camKey|$avgKey|${profile.name}"
        val freeRoamSig = "$freeRoamKey|$camDistBucket"
        val now = SystemClock.elapsedRealtime()
        val camClearDue = checkCamClearDue(camAlert != null, now)
        val keyChanged = force || freeRoamKey != lastFreeRoamKey
        val sigChanged = keyChanged || freeRoamSig != lastFreeRoamSig
        val refreshDue = hasRoadInfo && (limit > 0 || camAlert != null || avgZone != null) && (now - lastSentAt >= ACTIVE_REFRESH_MS)

        if (sigChanged || refreshDue || camClearDue) {
            val minInterval = if (keyChanged) MIN_ROUTE_INTERVAL_MS else MIN_SEND_INTERVAL_MS
            val elapsed = now - lastSentAt
            if (force || elapsed >= minInterval) {
                clearPendingFreeRoamFlush()
                lastFreeRoamKey = freeRoamKey
                lastFreeRoamSig = freeRoamSig
                lastFreeRoamSentAt = now
                if (camAlert != null || camClearDue) {
                    camClearPendingAt = 0L
                }
                if (useWazeSpeed && speed >= 0) {
                    lastSpeedVal = speed
                    lastSpeedSentAt = now
                }
                send(WazePayload.freeRoam(snapshot, useWazeSpeed, profile), allowLaunch = hasRoadInfo)
            } else {
                pendingFreeRoamSnapshot = snapshot
                if (pendingFreeRoamFlush == null) {
                    val delay = (minInterval - elapsed).coerceAtLeast(20L) + 5L
                    val flushTask = Runnable {
                        pendingFreeRoamFlush = null
                        val latest = pendingFreeRoamSnapshot
                        pendingFreeRoamSnapshot = null
                        if (latest != null) {
                            handleSnapshot(latest)
                        }
                    }
                    pendingFreeRoamFlush = flushTask
                    handler.postDelayed(flushTask, delay)
                }
            }
            return
        }

        if (pendingFreeRoamFlush == null && useWazeSpeed && speed >= 0) {
            pushWazeSpeedOnly(speed)
        }
    }

    private fun checkCamClearDue(camPresent: Boolean, now: Long): Boolean {
        if (camPresent) {
            lastCamPresent = true
            camClearPendingAt = 0L
            return false
        }
        if (lastCamPresent) {
            lastCamPresent = false
            camClearPendingAt = now
            return false
        }
        return camClearPendingAt > 0L && now - camClearPendingAt >= CAM_CLEAR_REFLUSH_MS
    }

    private fun pushWazeSpeedOnly(speed: Int) {
        if (speed < 0) return
        val now = SystemClock.elapsedRealtime()
        val heartbeatDue = now - lastSpeedSentAt >= SPEED_HEARTBEAT_MS
        if (!heartbeatDue && (speed == lastSpeedVal || now - lastSpeedSentAt < 1000L)) return
        lastSpeedVal = speed
        lastSpeedSentAt = now
        messenger.sendSpeed(speed)
    }

    private fun send(payload: String, allowLaunch: Boolean = true) {
        lastSentAt = SystemClock.elapsedRealtime()
        messenger.sendNavigation(payload, allowLaunch = allowLaunch)
    }

    private fun cancelPendingEndOfRoute() {
        pendingEndOfRoute?.let { handler.removeCallbacks(it) }
        pendingEndOfRoute = null
        pendingEndSnapshot = null
    }

    private fun clearPendingNavFlush() {
        pendingNavFlush?.let { handler.removeCallbacks(it) }
        pendingNavFlush = null
        pendingNavSnapshot = null
    }

    private fun clearPendingFreeRoamFlush() {
        pendingFreeRoamFlush?.let { handler.removeCallbacks(it) }
        pendingFreeRoamFlush = null
        pendingFreeRoamSnapshot = null
    }

    private fun resetDedupState() {
        lastSignature = ""
        lastRouteKey = ""
        lastFreeRoamKey = ""
        lastFreeRoamSig = ""
        lastSpeedVal = -1
    }

    private fun camDistanceBucketFor(meters: Int): Int {
        return when {
            meters < 0 -> -1
            meters <= 100 -> meters / 10
            meters <= 300 -> meters / 20
            else -> meters / 50
        }
    }

    private fun stopRelay() {
        clearPendingNavFlush()
        clearPendingFreeRoamFlush()
        cancelPendingEndOfRoute()
        wasNavigating = false
        wazeNavigating = false
        lastWazeNavAt = 0L
        lastFreeRoamSentAt = 0L
        lastCamPresent = false
        camClearPendingAt = 0L
        resetDedupState()
        linkActive = false
        needsConsent = false
        client.unbind()
        SpeedProvider.syncSpeedSource(this)
        if (inForeground) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_REMOVE)
            } else {
                @Suppress("DEPRECATION")
                stopForeground(true)
            }
            inForeground = false
        }
    }

    private fun publishStatus(status: String) {
        linkActive = client.isActive && !needsConsent
        lastStatus = status
        NavHub.updateWaze(linkActive, wazeNavigating, needsConsent, status)
        NavHub.appendLog("WAZE", status)
        SpeedProvider.syncSpeedSource(this)
        val listeners = synchronized(statusListeners) { statusListeners.toList() }
        handler.post {
            for (listener in listeners) listener(status)
        }
    }

    companion object {
        private const val CHANNEL_ID = "waze_relay"
        private const val NOTIFICATION_ID = 41
        private const val MIN_SEND_INTERVAL_MS = 900L
        private const val MIN_ROUTE_INTERVAL_MS = 450L
        private const val END_OF_ROUTE_DEBOUNCE_MS = 2000L
        private const val ACTIVE_REFRESH_MS = 8_000L
        private const val CAM_CLEAR_REFLUSH_MS = 4_200L
        private const val SPEED_HEARTBEAT_MS = 12_000L
        private const val WAZE_NAV_TTL_MS = 15_000L
        const val ACTION_STOP = "com.yvii.vietnav.wazemod.STOP"

        @Volatile var linkActive: Boolean = false
            private set
        @Volatile var lastStatus: String = ""
            private set
        @Volatile var needsConsent: Boolean = false
            private set
        @Volatile var wazeNavigating: Boolean = false
            private set
        @Volatile var lastWazeNavAt: Long = 0L
            private set

        fun isWazeNavigatingActive(): Boolean {
            return wazeNavigating && (SystemClock.elapsedRealtime() - lastWazeNavAt) < WAZE_NAV_TTL_MS
        }

        private val statusListeners = mutableListOf<(String) -> Unit>()

        fun addStatusListener(listener: (String) -> Unit) {
            synchronized(statusListeners) { statusListeners.add(listener) }
            listener(lastStatus)
        }

        fun removeStatusListener(listener: (String) -> Unit) {
            synchronized(statusListeners) { statusListeners.remove(listener) }
        }

        private fun distanceBucket(meters: Int): Int {
            return when {
                meters < 0 -> -1
                meters <= 100 -> meters / 5
                meters <= 300 -> meters / 10
                meters <= 1000 -> meters / 20
                else -> meters / 100
            }
        }
    }
}
