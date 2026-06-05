package com.yvii.vietnav.notification

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import com.yvii.vietnav.CompanionSettings
import com.yvii.vietnav.xms.XmsWearableMessenger

class NavigationNotificationListener : NotificationListenerService() {
    private lateinit var messenger: XmsWearableMessenger
    private var lastPayload: String? = null
    private var lastRouteKey: String? = null

    override fun onCreate() {
        super.onCreate()
        messenger = XmsWearableMessenger(this) { message ->
            Log.d(TAG, message)
        }
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        Log.d(TAG, "Notification listener connected")
        activeNotifications
            ?.filter { isNavigationPackage(it.packageName) }
            ?.forEach { handleNotification(it, "active") }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (!isNavigationPackage(sbn.packageName)) return
        handleNotification(sbn, "posted")
    }

    private fun handleNotification(sbn: StatusBarNotification, reason: String) {
        val parts = extractNotificationParts(sbn.notification)
        Log.d(TAG, "Navigation notification $reason: pkg=${sbn.packageName}; key=${sbn.key}; parts=$parts")
        val rawPayload = NavigationFormatter.fromNotificationParts(parts) ?: return
        val routeKey = NavigationFormatter.routeKey(rawPayload)
        val changesMode = CompanionSettings.refreshMode(this) == CompanionSettings.REFRESH_CHANGES
        val meters = NavigationFormatter.distanceMeters(rawPayload)
        val keepCloseDistance = meters in 0..60
        if (changesMode && routeKey == lastRouteKey && !keepCloseDistance) {
            Log.d(TAG, "Skip distance-only update: $rawPayload")
            return
        }
        val payload = if (changesMode && !keepCloseDistance) {
            NavigationFormatter.withoutDistance(rawPayload)
        } else {
            rawPayload
        }
        if (payload == lastPayload) return
        lastPayload = payload
        lastRouteKey = routeKey

        Log.d(TAG, "Send nav payload: $payload")
        messenger.sendNavigation(payload)
    }

    private fun isNavigationPackage(packageName: String): Boolean {
        return packageName in NAVIGATION_PACKAGES
    }

    private fun extractNotificationParts(notification: Notification): List<String> {
        val extras = notification.extras
        val directParts = listOf(
            notification.tickerText?.toString().orEmpty(),
            extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty(),
            extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty(),
            extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString().orEmpty(),
            extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString().orEmpty(),
            extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
                ?.joinToString(" ") { it.toString() }
                .orEmpty()
        )

        val extraParts = extras.keySet().flatMap { key ->
            when (val value = extras.get(key)) {
                is CharSequence -> listOf(value.toString())
                is Array<*> -> value.mapNotNull { it?.toString() }
                is Iterable<*> -> value.mapNotNull { it?.toString() }
                else -> emptyList()
            }
        }

        return (directParts + extraParts)
            .map { it.replace('\n', ' ').trim() }
            .filter { it.isNotBlank() }
            .filter { it.length <= 180 }
            .distinct()
    }

    companion object {
        private const val TAG = "NavNotification"
        private val NAVIGATION_PACKAGES = setOf(
            "com.google.android.apps.maps",
            "com.waze",
            "com.here.app.maps",
            "vn.vietmap.vietmaplive",
            "com.vietmap.live"
        )
    }
}
