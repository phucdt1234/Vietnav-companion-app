package com.yvii.vietnav.notification

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.RemoteViews
import android.widget.TextView
import com.yvii.vietnav.CompanionSettings
import com.yvii.vietnav.SpeedProvider
import com.yvii.vietnav.VietNavForegroundService
import com.yvii.vietnav.state.NavHub
import com.yvii.vietnav.state.RawNotificationSnapshot
import com.yvii.vietnav.wazemod.WazeModRelayService
import com.yvii.vietnav.xms.XmsWearableMessenger

class NavigationNotificationListener : NotificationListenerService() {
    private lateinit var messenger: XmsWearableMessenger
    private val handler = Handler(Looper.getMainLooper())
    private var lastPayload: String? = null
    private var lastRouteKey: String? = null
    private var lastSentAt = 0L
    private var lastSeenHandshakeSeq = 0L
    private var lastHandledFailureAt = 0L
    private var pendingPayload: String? = null
    private var pendingFlush: Runnable? = null
    @Volatile private var bridgeStarted = false

    override fun onCreate() {
        super.onCreate()
        messenger = XmsWearableMessenger(this) { message ->
            Log.d(TAG, message)
        }
        startBridgeIfAllowed()
        SpeedProvider.syncSpeedSource(this)
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        Log.d(TAG, "Notification listener connected")
        listenerConnected = true
        activeInstance = this
        resetDedup()
        if (CompanionSettings.navSource(this) == CompanionSettings.NAV_SOURCE_WAZE) {
            publishStatus(STATUS_HIDDEN_WAZE)
        } else {
            publishStatus(idleStatusText())
            rescanActiveNotifications()
        }
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        Log.d(TAG, "Notification listener disconnected")
        listenerConnected = false
        if (activeInstance === this) {
            activeInstance = null
        }
        gmapsActive = false
        lastGmapsNavAt = 0L
        bridgeStarted = false
        clearPendingFlush()
        publishStatus("Notification listener đang ngắt")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            requestRebind(ComponentName(this, NavigationNotificationListener::class.java))
        }
        startBridgeIfAllowed()
    }

    override fun onDestroy() {
        listenerConnected = false
        if (activeInstance === this) {
            activeInstance = null
        }
        clearPendingFlush()
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (!shouldAcceptPackage(sbn.packageName)) return
        if ((sbn.notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return
        handleNotification(sbn, "posted")
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        if (sbn.packageName !in EXTERNAL_NAV_PACKAGES) return
        val hasRemainingNav = try {
            activeNotifications?.any {
                it.packageName in EXTERNAL_NAV_PACKAGES && isOngoingNavNotification(it)
            } == true
        } catch (_: SecurityException) {
            false
        }
        if (!hasRemainingNav) {
            gmapsActive = false
            lastGmapsNavAt = 0L
            resetDedup()
            clearPendingFlush()
            SpeedProvider.syncSpeedSource(this)
            publishStatus(
                if (CompanionSettings.navSource(this) == CompanionSettings.NAV_SOURCE_WAZE) {
                    STATUS_HIDDEN_WAZE
                } else {
                    idleStatusText()
                }
            )
        }
    }

    private fun rescanActiveNotifications() {
        val list = try {
            activeNotifications
        } catch (_: SecurityException) {
            null
        } ?: return
        list.filter { shouldAcceptPackage(it.packageName) }
            .filter { (it.notification.flags and Notification.FLAG_GROUP_SUMMARY) == 0 }
            .forEach { handleNotification(it, "active") }
    }

    private fun shouldAcceptPackage(packageName: String): Boolean {
        if (packageName !in EXTERNAL_NAV_PACKAGES) return false
        return when (CompanionSettings.navSource(this)) {
            CompanionSettings.NAV_SOURCE_WAZE -> false
            CompanionSettings.NAV_SOURCE_GMAPS -> true
            else -> !WazeModRelayService.isWazeNavigatingActive()
        }
    }

    private fun isOngoingNavNotification(sbn: StatusBarNotification): Boolean {
        val notification = sbn.notification
        return sbn.isOngoing ||
            (notification.flags and Notification.FLAG_ONGOING_EVENT) != 0 ||
            (notification.flags and Notification.FLAG_FOREGROUND_SERVICE) != 0 ||
            notification.category == Notification.CATEGORY_NAVIGATION
    }

    private fun handleNotification(sbn: StatusBarNotification, reason: String) {
        if (!isOngoingNavNotification(sbn)) return

        val extras = sbn.notification.extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
            .ifBlank { extras.getCharSequence(Notification.EXTRA_TITLE_BIG)?.toString().orEmpty() }
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString().orEmpty()
        val subText = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString().orEmpty()
            .ifBlank { extras.getCharSequence(Notification.EXTRA_SUMMARY_TEXT)?.toString().orEmpty() }
            .ifBlank { extras.getCharSequence(Notification.EXTRA_INFO_TEXT)?.toString().orEmpty() }
        val lines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
            ?.map { it.toString() }
            .orEmpty()
        val ticker = sbn.notification.tickerText?.toString().orEmpty()

        val initialParsed = NavigationFormatter.parseNotificationFields(
            title = title,
            text = text,
            bigText = bigText,
            subText = subText,
            lines = lines,
            fallbackTexts = if (ticker.isNotBlank()) listOf(ticker) else emptyList()
        )

        var parsed = initialParsed
        var capturedRvTexts: List<String> = emptyList()
        if (parsed == null || (parsed.distance == "--" && parsed.street.isBlank())) {
            val rvTexts = extractRemoteViewTexts(this, sbn)
            capturedRvTexts = rvTexts
            val safeExtraTexts = extractSafeExtraTexts(extras)
            val combinedFallback = (listOf(ticker) + rvTexts + safeExtraTexts)
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .distinct()
            val retryParsed = NavigationFormatter.parseNotificationFields(
                title = title,
                text = text,
                bigText = bigText,
                subText = subText,
                lines = lines,
                fallbackTexts = combinedFallback
            )
            if (retryParsed != null) {
                parsed = retryParsed
            } else if (parsed == null) {
                NavHub.recordRawNotification(
                    RawNotificationSnapshot(
                        packageName = sbn.packageName,
                        flags = sbn.notification.flags,
                        title = title,
                        text = text,
                        bigText = bigText,
                        subText = subText,
                        lines = lines,
                        rvTexts = rvTexts,
                        iconFallbackDir = "",
                        parsedSummary = "UNPARSED",
                        timestampMs = System.currentTimeMillis()
                    )
                )
                NavHub.appendLog("GMAPS", "Unparsed ($reason): t=${title.take(24)} x=${text.take(24)} rv=${rvTexts.size}")
                Log.d(
                    TAG,
                    "Unparsed nav notification ($reason, ${sbn.packageName}): title=$title; text=$text; big=$bigText; sub=$subText; lines=$lines; rv=$rvTexts"
                )
                if (!isGoogleMapsActive()) {
                    publishStatus(
                        "Google Maps: đã nhận thông báo nhưng chưa đọc được hướng (t=${title.take(24)}, x=${text.take(24)}, rv=${rvTexts.size})"
                    )
                }
                return
            }
        }

        var resolved = parsed ?: return
        var iconFallbackDir = ""
        if (!resolved.directionFromText) {
            iconFallbackDir = classifyNotificationIcon(sbn)
            if (iconFallbackDir != "UNKNOWN") {
                resolved = resolved.copy(direction = iconFallbackDir)
            }
        }
        NavHub.recordRawNotification(
            RawNotificationSnapshot(
                packageName = sbn.packageName,
                flags = sbn.notification.flags,
                title = title,
                text = text,
                bigText = bigText,
                subText = subText,
                lines = lines,
                rvTexts = capturedRvTexts,
                iconFallbackDir = iconFallbackDir,
                parsedSummary = "${resolved.direction} | ${resolved.distance} | ${resolved.street} | ${resolved.eta}",
                timestampMs = System.currentTimeMillis()
            )
        )
        gmapsActive = true
        lastGmapsNavAt = SystemClock.elapsedRealtime()
        SpeedProvider.syncSpeedSource(this)

        val currentHandshakeSeq = XmsWearableMessenger.handshakeSeq
        if (currentHandshakeSeq != lastSeenHandshakeSeq) {
            lastSeenHandshakeSeq = currentHandshakeSeq
            resetDedup()
        }
        val failAt = XmsWearableMessenger.lastSendFailedAt
        if (failAt > lastHandledFailureAt && failAt >= lastSentAt) {
            lastHandledFailureAt = failAt
            resetDedup()
        }

        val appLabel = appLabelForPackage(sbn.packageName)
        val routeKey = "${resolved.direction}|${resolved.street}"
        val changesMode = CompanionSettings.refreshMode(this) == CompanionSettings.REFRESH_CHANGES
        val meters = NavigationFormatter.parseDistanceMeters(resolved.distance)
        val keepCloseDistance = meters in 0..60
        if (changesMode && routeKey == lastRouteKey && !keepCloseDistance) {
            Log.d(TAG, "Skip distance-only update ($reason): $resolved")
            return
        }

        val hideDistance = changesMode && !keepCloseDistance
        val speedKmh = if (CompanionSettings.speedoEnabled(this)) {
            SpeedProvider.currentSpeedKmh(this)
        } else {
            null
        }
        val payload = NavigationFormatter.buildJson(
            parsed = resolved,
            sourceApp = appLabel,
            speedKmh = speedKmh,
            hideDistance = hideDistance
        )
        publishStatus("$appLabel: ${resolved.direction} ${resolved.distance} ${resolved.street}".trim())

        if (payload == lastPayload) return
        val routeChanged = routeKey != lastRouteKey
        lastPayload = payload
        lastRouteKey = routeKey

        startBridgeIfAllowed()

        val now = SystemClock.elapsedRealtime()
        val elapsed = now - lastSentAt
        if (routeChanged || elapsed >= MIN_GMAPS_SEND_INTERVAL_MS) {
            clearPendingFlush()
            lastSentAt = now
            Log.d(TAG, "Send nav payload ($reason): $payload")
            messenger.sendNavigation(payload, allowLaunch = true)
            return
        }

        pendingPayload = payload
        if (pendingFlush == null) {
            val delay = (MIN_GMAPS_SEND_INTERVAL_MS - elapsed).coerceAtLeast(20L) + 5L
            val task = Runnable {
                pendingFlush = null
                val latest = pendingPayload
                pendingPayload = null
                if (latest != null) {
                    lastSentAt = SystemClock.elapsedRealtime()
                    Log.d(TAG, "Send deferred nav payload: $latest")
                    messenger.sendNavigation(latest, allowLaunch = true)
                }
            }
            pendingFlush = task
            handler.postDelayed(task, delay)
        }
    }

    private fun appLabelForPackage(packageName: String): String {
        return when {
            packageName == "com.google.android.apps.maps" -> "Google Maps"
            packageName.contains("vietmap") -> "VietMap"
            packageName.contains("here") -> "HERE"
            else -> "Navigation"
        }
    }

    private fun idleStatusText(): String {
        return STATUS_WAITING
    }

    private fun resetDedup() {
        lastPayload = null
        lastRouteKey = null
    }

    private fun clearPendingFlush() {
        pendingFlush?.let { handler.removeCallbacks(it) }
        pendingFlush = null
        pendingPayload = null
    }

    private fun startBridgeIfAllowed() {
        if (bridgeStarted) return
        try {
            VietNavForegroundService.start(this)
            bridgeStarted = true
        } catch (e: RuntimeException) {
            Log.w(TAG, "Foreground bridge start blocked", e)
        }
    }

    @Suppress("DEPRECATION")
    private fun classifyNotificationIcon(sbn: StatusBarNotification): String {
        val notification = sbn.notification
        val targetContext = try {
            createPackageContext(sbn.packageName, Context.CONTEXT_IGNORE_SECURITY)
        } catch (_: Throwable) {
            this
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                notification.getLargeIcon()?.loadDrawable(targetContext)?.let { drawable ->
                    val dir = GmapsIconClassifier.classifyDrawable(drawable)
                    if (dir != "UNKNOWN") return dir
                }
            }
            val legacyBitmap = notification.extras.getParcelable<Bitmap>(Notification.EXTRA_LARGE_ICON)
                ?: notification.largeIcon
            if (legacyBitmap != null && !legacyBitmap.isRecycled) {
                val dir = GmapsIconClassifier.classifyBitmap(legacyBitmap)
                if (dir != "UNKNOWN") return dir
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                notification.smallIcon?.loadDrawable(targetContext)?.let { drawable ->
                    val dir = GmapsIconClassifier.classifyDrawable(drawable)
                    if (dir != "UNKNOWN") return dir
                }
            }
        } catch (t: Throwable) {
            Log.d(TAG, "Icon classify fail: ${t.message}")
        }
        return "UNKNOWN"
    }

    private fun extractSafeExtraTexts(extras: android.os.Bundle): List<String> {
        val out = mutableListOf<String>()
        for (key in extras.keySet()) {
            if (key in SKIP_EXTRA_KEYS) continue
            val value = extras.get(key)
            val candidateStrings = when (value) {
                is CharSequence -> listOf(value.toString())
                is Array<*> -> value.mapNotNull { (it as? CharSequence)?.toString() }
                else -> emptyList()
            }
            for (raw in candidateStrings) {
                val item = raw.replace('\n', ' ').trim()
                if (item.isNotBlank() &&
                    item.length <= 160 &&
                    !item.startsWith("android.") &&
                    !item.startsWith("com.")
                ) {
                    out.add(item)
                }
            }
        }
        return out.distinct()
    }

    private fun extractRemoteViewTexts(context: Context, sbn: StatusBarNotification): List<String> {
        val notification = sbn.notification
        val out = mutableListOf<String>()
        val targetContext = try {
            context.createPackageContext(sbn.packageName, Context.CONTEXT_IGNORE_SECURITY)
        } catch (_: Throwable) {
            context
        }
        val views = listOfNotNull(notification.bigContentView, notification.contentView)
        for (remoteViews in views) {
            try {
                val container = FrameLayout(targetContext)
                val inflated = remoteViews.apply(targetContext, container)
                collectTextViews(inflated, out)
            } catch (_: Throwable) {
            }
            if (out.isEmpty()) {
                extractRemoteViewActionTexts(remoteViews, out)
            }
            if (out.isNotEmpty()) break
        }
        return out.distinct()
    }

    private fun extractRemoteViewActionTexts(remoteViews: RemoteViews, out: MutableList<String>) {
        try {
            val actionsField = RemoteViews::class.java.getDeclaredField("mActions")
            actionsField.isAccessible = true
            val actions = actionsField.get(remoteViews) as? List<*> ?: return
            for (action in actions) {
                if (action == null) continue
                var clazz: Class<*>? = action.javaClass
                while (clazz != null && clazz != Any::class.java) {
                    for (field in clazz.declaredFields) {
                        if (CharSequence::class.java.isAssignableFrom(field.type)) {
                            field.isAccessible = true
                            val text = (field.get(action) as? CharSequence)?.toString()?.trim().orEmpty()
                            if (text.isNotBlank() && text.length <= 160 && text !in out) {
                                out.add(text)
                            }
                        }
                    }
                    clazz = clazz.superclass
                }
            }
        } catch (_: Throwable) {
        }
    }

    private fun collectTextViews(view: View?, out: MutableList<String>) {
        if (view == null || out.size >= 16) return
        if (view is TextView && view.visibility == View.VISIBLE) {
            val content = view.text?.toString()?.trim().orEmpty()
            if (content.isNotBlank() && content.length <= 160) {
                out.add(content)
            }
            return
        }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                collectTextViews(view.getChildAt(i), out)
            }
        }
    }

    companion object {
        private const val TAG = "NavNotification"
        private const val MIN_GMAPS_SEND_INTERVAL_MS = 850L
        private const val GMAPS_ACTIVE_TTL_MS = 25_000L
        const val STATUS_HIDDEN_WAZE = "Google Maps: đang tạm ẩn (chế độ Waze)"
        private const val STATUS_WAITING = "Google Maps: đang chờ chỉ đường"
        private val SKIP_EXTRA_KEYS = setOf(
            "android.template",
            "android.appInfo",
            "android.icon",
            "android.largeIcon",
            "android.largeIcon.big",
            "android.picture",
            "android.reduced.images",
            "android.showWhen",
            "android.showChronometer"
        )
        private val EXTERNAL_NAV_PACKAGES = setOf(
            "com.google.android.apps.maps",
            "com.here.app.maps",
            "vn.vietmap.vietmaplive",
            "com.vietmap.live"
        )
        private val mainHandler = Handler(Looper.getMainLooper())
        private val statusListeners = mutableListOf<(String) -> Unit>()

        @Volatile private var activeInstance: NavigationNotificationListener? = null
        @Volatile var listenerConnected: Boolean = false
            private set
        @Volatile var gmapsActive: Boolean = false
            private set
        @Volatile var lastGmapsNavAt: Long = 0L
            private set
        @Volatile var lastStatus: String = ""
            private set

        fun isGoogleMapsActive(): Boolean {
            return gmapsActive && (SystemClock.elapsedRealtime() - lastGmapsNavAt) < GMAPS_ACTIVE_TTL_MS
        }

        fun clearActiveState() {
            gmapsActive = false
            lastGmapsNavAt = 0L
            activeInstance?.let { instance ->
                mainHandler.post {
                    instance.resetDedup()
                    instance.clearPendingFlush()
                }
            }
            publishStatus(STATUS_HIDDEN_WAZE)
        }

        fun setYieldToWazeStatus() {
            gmapsActive = false
            lastGmapsNavAt = 0L
            publishStatus("Google Maps: tạm nhường Waze đang dẫn đường")
        }

        fun prepareForActiveMode(@Suppress("UNUSED_PARAMETER") mode: String) {
            val instance = activeInstance
            if (!listenerConnected || instance == null) {
                publishStatus("")
                return
            }
            if (!isGoogleMapsActive()) {
                publishStatus(STATUS_WAITING)
            }
            mainHandler.post {
                instance.resetDedup()
                instance.rescanActiveNotifications()
            }
        }

        fun rescanActiveNow() {
            val instance = activeInstance
            if (instance == null) {
                prepareForActiveMode(CompanionSettings.NAV_SOURCE_GMAPS)
            } else {
                prepareForActiveMode(CompanionSettings.navSource(instance))
            }
        }

        fun addStatusListener(listener: (String) -> Unit) {
            synchronized(statusListeners) { statusListeners.add(listener) }
            listener(lastStatus)
        }

        fun removeStatusListener(listener: (String) -> Unit) {
            synchronized(statusListeners) { statusListeners.remove(listener) }
        }

        private fun publishStatus(status: String) {
            lastStatus = status
            NavHub.updateGmaps(listenerConnected, isGoogleMapsActive(), status)
            if (status.isNotBlank()) {
                NavHub.appendLog("GMAPS", status)
            }
            val listeners = synchronized(statusListeners) { statusListeners.toList() }
            mainHandler.post {
                for (listener in listeners) listener(status)
            }
        }
    }
}
