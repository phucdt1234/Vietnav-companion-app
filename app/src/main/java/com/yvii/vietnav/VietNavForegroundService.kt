package com.yvii.vietnav

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.content.pm.ServiceInfo
import android.os.Looper
import android.os.SystemClock
import com.yvii.vietnav.xms.XmsWearableMessenger

class VietNavForegroundService : Service() {
    private lateinit var messenger: XmsWearableMessenger
    private val handler = Handler(Looper.getMainLooper())
    private var nextSpeedTickDelayMs = 1000L
    private var lastGpsSpeed: Int? = null
    private var lastGpsSpeedSentAt = 0L
    private val speedTicker = object : Runnable {
        override fun run() {
            SpeedProvider.start(this@VietNavForegroundService)
            if (CompanionSettings.effectiveSpeedSource(this@VietNavForegroundService) == CompanionSettings.SPEED_SOURCE_GPS &&
                CompanionSettings.speedoEnabled(this@VietNavForegroundService)
            ) {
                val speed = SpeedProvider.currentSpeedKmh(this@VietNavForegroundService)
                val now = SystemClock.elapsedRealtime()
                if (speed != null && (speed != lastGpsSpeed || now - lastGpsSpeedSentAt >= GPS_HEARTBEAT_MS)) {
                    lastGpsSpeed = speed
                    lastGpsSpeedSentAt = now
                    messenger.sendSpeed(speed)
                }
            }
            nextSpeedTickDelayMs = SpeedProvider.speedUpdateIntervalMs(this@VietNavForegroundService)
            handler.postDelayed(this, nextSpeedTickDelayMs)
        }
    }

    override fun onCreate() {
        super.onCreate()
        messenger = XmsWearableMessenger(this)
        enterForeground()
        SpeedProvider.start(this)
        messenger.ensureConnectedIfNeeded()
        handler.post(speedTicker)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        enterForeground()
        SpeedProvider.start(this)
        val payload = intent?.getStringExtra(EXTRA_PAYLOAD)
        if (!payload.isNullOrBlank()) {
            messenger.sendNavigation(payload)
        }
        if (nextSpeedTickDelayMs != SpeedProvider.speedUpdateIntervalMs(this)) {
            handler.removeCallbacks(speedTicker)
            handler.post(speedTicker)
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun enterForeground() {
        val notification = buildNotification("VietNav bridge active")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
                SpeedProvider.hasLocationPermission(this)
            ) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION or ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            } else {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            }
            try {
                startForeground(NOTIFICATION_ID, notification, type)
                return
            } catch (_: Exception) {
            }
            try {
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            } catch (_: Exception) {
                startForeground(NOTIFICATION_ID, notification)
            }
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    override fun onDestroy() {
        handler.removeCallbacks(speedTicker)
        super.onDestroy()
    }

    private fun buildNotification(text: String): Notification {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                CHANNEL_ID,
                "VietNav background bridge",
                NotificationManager.IMPORTANCE_LOW
            )
            manager.createNotificationChannel(channel)
        }

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            Notification.Builder(this)
        }

        return builder
            .setSmallIcon(android.R.drawable.ic_dialog_map)
            .setContentTitle("VietNav")
            .setContentText(text)
            .setOngoing(true)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "vietnav_bridge"
        private const val NOTIFICATION_ID = 1007
        private const val GPS_HEARTBEAT_MS = 12_000L
        private const val ACTION_START = "com.yvii.vietnav.START_BRIDGE"
        private const val ACTION_SEND = "com.yvii.vietnav.SEND_NAV"
        private const val EXTRA_PAYLOAD = "payload"

        fun start(context: Context) {
            val intent = Intent(context, VietNavForegroundService::class.java).apply {
                action = ACTION_START
            }
            startCompat(context, intent)
        }

        fun sendNavigation(context: Context, payload: String) {
            val intent = Intent(context, VietNavForegroundService::class.java).apply {
                action = ACTION_SEND
                putExtra(EXTRA_PAYLOAD, payload)
            }
            startCompat(context, intent)
        }

        private fun startCompat(context: Context, intent: Intent) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }
    }
}
