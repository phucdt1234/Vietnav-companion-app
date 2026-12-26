package com.yvii.vietnav.xms

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import com.xiaomi.xms.wearable.Wearable
import com.xiaomi.xms.wearable.auth.Permission
import com.xiaomi.xms.wearable.message.MessageApi
import com.xiaomi.xms.wearable.message.OnMessageReceivedListener
import com.xiaomi.xms.wearable.node.Node
import com.xiaomi.xms.wearable.node.NodeApi
import com.xiaomi.xms.wearable.service.ServiceApi
import com.yvii.vietnav.CompanionSettings
import com.yvii.vietnav.NavSourceController
import com.yvii.vietnav.state.NavHub
import com.yvii.vietnav.state.WearableNodeInfo
import java.lang.ref.WeakReference
import java.nio.charset.StandardCharsets

class XmsWearableMessenger(
    context: Context,
    private val status: (String) -> Unit = {}
) {
    private val appContext = context.applicationContext
    private val nodeApi: NodeApi = Wearable.getNodeApi(appContext)
    private val messageApi: MessageApi = Wearable.getMessageApi(appContext)
    private val authApi = Wearable.getAuthApi(appContext)
    private val serviceApi: ServiceApi = Wearable.getServiceApi(appContext)

    var onConfigChanged: ((String) -> Unit)? = null

    init {
        synchronized(stateLock) {
            instances.removeAll { it.get() == null }
            instances.add(WeakReference(this))
        }
    }

    fun refreshNodes() {
        synchronized(stateLock) {
            sharedNode = null
            registeredNodeId = null
            handshaked = false
            lastHandshakeAt = 0L
            lastHandshakeSentAt = 0L
            lastLaunchAt = 0L
            nextConnectAllowedAt = 0L
            consecutiveSendFailures = 0
        }
        NavHub.updateConnection(connected = false, message = "Scanning wearables...")
        report("Xiaomi apps: ${installedXiaomiApps()}")
        connectNode(
            bypassBackoff = true,
            onSuccess = { node ->
                report("Connected: ${node.name} / ${node.id}")
                if (hasPending()) {
                    scheduleFlush(0L)
                }
            },
            onFailure = { error ->
                report(error)
            }
        )
    }

    fun selectNode(nodeId: String) {
        CompanionSettings.setSelectedNodeId(appContext, nodeId)
        synchronized(stateLock) {
            sharedNode = null
            registeredNodeId = null
            handshaked = false
            lastHandshakeAt = 0L
            lastHandshakeSentAt = 0L
            peerProtocolVersion = 3
        }
        refreshNodes()
    }

    fun ensureConnectedIfNeeded() {
        val current = synchronized(stateLock) { sharedNode }
        if (current != null) {
            registerIncoming(current)
            report("Connected: ${current.name} / ${current.id}")
            return
        }
        connectNode(
            bypassBackoff = false,
            onSuccess = { node ->
                report("Connected: ${node.name} / ${node.id}")
                if (hasPending()) {
                    scheduleFlush(0L)
                }
            },
            onFailure = { error ->
                report(error)
            }
        )
    }

    fun openMiFitness() {
        val candidates = XIAOMI_HEALTH_PACKAGES
        val launchIntent = candidates.firstNotNullOfOrNull { pkg ->
            appContext.packageManager.getLaunchIntentForPackage(pkg)
        }
        if (launchIntent == null) {
            report("Mi Fitness not found. Installed: ${installedXiaomiApps()}")
            return
        }
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        appContext.startActivity(launchIntent)
        report("Opened Mi Fitness. Sync band, then return and Refresh.")
    }

    fun diagnose() {
        report("Package=${appContext.packageName}; Xiaomi apps=${installedXiaomiApps()}")
        serviceApi.serviceApiLevel
            .addOnSuccessListener { level ->
                report("XMS service API level: $level")
            }
            .addOnFailureListener { error ->
                report("XMS service unavailable: ${error.message}")
            }
        nodeApi.connectedNodes
            .addOnSuccessListener { nodes ->
                if (nodes.isEmpty()) {
                    report("Diagnosis: SDK OK but node list empty. Mi Fitness may not expose this band to this third-party package/signature.")
                } else {
                    report("Diagnosis nodes: ${nodes.joinToString { "${it.name}/${it.id}" }}")
                }
            }
            .addOnFailureListener { error ->
                report("Diagnosis get nodes failed: ${error.javaClass.simpleName}: ${error.message}")
            }
    }

    fun requestWearablePermission() {
        connectNode(
            bypassBackoff = true,
            onSuccess = { node ->
                authApi.checkPermissions(node.id, arrayOf(Permission.DEVICE_MANAGER))
                    .addOnSuccessListener { results ->
                        if (results.isNotEmpty() && results[0]) {
                            report("Permission already granted")
                        } else {
                            authApi.requestPermission(node.id, Permission.DEVICE_MANAGER)
                                .addOnSuccessListener { granted ->
                                    report("Permission result: ${granted.joinToString { it.name }}")
                                }
                                .addOnFailureListener { error ->
                                    report("Permission request failed: ${error.message}")
                                }
                        }
                    }
                    .addOnFailureListener { error ->
                        report("Permission check failed: ${error.message}")
                    }
            },
            onFailure = { report(it) }
        )
    }

    fun launchWearApp() {
        connectNode(
            bypassBackoff = true,
            onSuccess = { node ->
                registerIncoming(node)
                lastLaunchAt = SystemClock.elapsedRealtime()
                launchPath(node, "/pages/index") {
                    launchPath(node, "/home") {
                        report("Launch failed on both paths")
                    }
                }
            },
            onFailure = { report(it) }
        )
    }

    fun checkInstallState() {
        connectNode(
            bypassBackoff = true,
            onSuccess = { node ->
                nodeApi.isWearAppInstalled(node.id)
                    .addOnSuccessListener { installed ->
                        report("RPK installed: $installed")
                    }
                    .addOnFailureListener { error ->
                        report("Install check failed: ${error.message}")
                    }
            },
            onFailure = { report(it) }
        )
    }

    fun sendConfig(cfgJson: String) {
        val msg = "{\"tag\":\"$CONFIG_TAG\",\"cfg\":$cfgJson}"
        synchronized(stateLock) {
            pendingConfigPayload = msg
        }
        val current = synchronized(stateLock) { sharedNode }
        if (current != null) {
            registerIncoming(current)
            scheduleFlush(0L)
        } else {
            connectNode(
                bypassBackoff = false,
                onSuccess = { node ->
                    registerIncoming(node)
                    scheduleFlush(0L)
                },
                onFailure = { report(it) }
            )
        }
    }

    fun sendNavigation(payload: String, allowLaunch: Boolean = true) {
        val safe = safePayload(payload)
        NavHub.recordOutgoingPayload(safe)
        synchronized(stateLock) {
            pendingNavPayload = safe
            pendingNavRetried = false
            pendingSpeedPayload = null
        }
        val current = synchronized(stateLock) { sharedNode }
        if (current != null) {
            registerIncoming(current)
            maybeLaunchAndHandshake(current, allowLaunch = allowLaunch)
            scheduleFlush(0L)
        } else {
            connectNode(
                bypassBackoff = false,
                onSuccess = { node ->
                    registerIncoming(node)
                    maybeLaunchAndHandshake(node, allowLaunch = allowLaunch)
                    scheduleFlush(0L)
                },
                onFailure = { report(it) }
            )
        }
    }

    fun sendSpeed(speedKmh: Int?, limitKmh: Int = -1, cam: String? = null) {
        val validSpeed = speedKmh != null && speedKmh >= 0
        if (!validSpeed && limitKmh <= 0 && cam == null) return
        val sb = StringBuilder("{\"tag\":\"$SPEED_TAG\"")
        if (validSpeed) sb.append(",\"speed\":\"").append(speedKmh).append('"')
        if (limitKmh > 0) sb.append(",\"limit\":\"").append(limitKmh).append('"')
        if (cam != null) sb.append(",\"cam\":\"").append(cam).append('"')
        sb.append('}')
        val payload = sb.toString()
        synchronized(stateLock) {
            if (pendingNavPayload != null) return
            pendingSpeedPayload = payload
        }
        val current = synchronized(stateLock) { sharedNode }
        if (current != null) {
            registerIncoming(current)
            scheduleFlush(0L)
        } else {
            connectNode(
                bypassBackoff = false,
                onSuccess = { node ->
                    registerIncoming(node)
                    scheduleFlush(0L)
                },
                onFailure = { report(it) }
            )
        }
    }

    private fun maybeLaunchAndHandshake(node: Node, allowLaunch: Boolean) {
        val nowMono = SystemClock.elapsedRealtime()
        if (allowLaunch) {
            val shouldLaunch = synchronized(stateLock) {
                val stale = lastLaunchAt == 0L || nowMono - lastLaunchAt > LAUNCH_TTL_MS
                if (!handshaked && stale) {
                    lastLaunchAt = nowMono
                    true
                } else {
                    false
                }
            }
            if (shouldLaunch) {
                launchPath(node, "/pages/index") {
                    report("Launch failed, send anyway")
                }
            }
        }
        val nowWall = System.currentTimeMillis()
        synchronized(stateLock) {
            val needsHs = !handshaked || nowWall - lastHandshakeAt > HANDSHAKE_TTL_MS
            val cooledDown = lastHandshakeSentAt == 0L || nowMono - lastHandshakeSentAt >= HANDSHAKE_RETRY_COOLDOWN_MS
            if (needsHs && cooledDown) {
                lastHandshakeSentAt = nowMono
                pendingHandshakePayload = "{\"tag\":\"$HANDSHAKE_TAG\",\"count\":0,\"version\":$PHONE_VERSION_CODE}"
            }
        }
    }

    private fun safePayload(payload: String): String {
        val maxBytes = if (connectedDeviceType == NavHub.DEVICE_WATCHS4 && peerProtocolVersion >= 4) {
            MAX_PAYLOAD_BYTES_WATCHS4
        } else {
            MAX_PAYLOAD_BYTES_BAND10
        }
        if (payload.toByteArray(StandardCharsets.UTF_8).size <= maxBytes) {
            return payload
        }
        val trimmed = payload.trim()
        if (trimmed.startsWith("{")) {
            try {
                val obj = org.json.JSONObject(trimmed)
                var street = obj.optString("street", "")
                while (street.isNotEmpty() && obj.toString().toByteArray(StandardCharsets.UTF_8).size > maxBytes) {
                    street = if (street.length > 2) street.dropLast(2) else ""
                    if (street.isEmpty()) {
                        obj.remove("street")
                    } else {
                        obj.put("street", street)
                    }
                }
                for (optionalKey in listOf("lanes", "then", "avg", "rem")) {
                    if (obj.toString().toByteArray(StandardCharsets.UTF_8).size <= maxBytes) break
                    obj.remove(optionalKey)
                }
                val compact = obj.toString()
                if (compact.toByteArray(StandardCharsets.UTF_8).size <= maxBytes) {
                    return compact
                }
            } catch (_: org.json.JSONException) {
            }
        }
        return payload.take(160)
    }

    private fun connectNode(
        onSuccess: (Node) -> Unit,
        onFailure: (String) -> Unit,
        bypassBackoff: Boolean = false
    ) {
        val existing = synchronized(stateLock) { sharedNode }
        if (existing != null) {
            onSuccess(existing)
            return
        }

        val action: Int = synchronized(stateLock) {
            val now = SystemClock.elapsedRealtime()
            if (!bypassBackoff && !connecting && now < nextConnectAllowedAt) {
                return@synchronized CONNECT_BACKOFF
            }
            if (connectWaiters.size < MAX_CONNECT_WAITERS) {
                connectWaiters.add(onSuccess to onFailure)
            }
            if (connecting) {
                CONNECT_JOINED
            } else {
                connecting = true
                CONNECT_STARTED
            }
        }

        when (action) {
            CONNECT_BACKOFF -> onFailure("Reconnect backoff active")
            CONNECT_JOINED -> return
            else -> {
                serviceApi.serviceApiLevel
                    .addOnSuccessListener { level ->
                        connectNodeAfterService(level, NODE_RETRY_COUNT)
                    }
                    .addOnFailureListener { error ->
                        finishConnectFailure("XMS service unavailable: ${error.message}. Open Mi Fitness once, then Refresh.")
                    }
            }
        }
    }

    private fun connectNodeAfterService(serviceLevel: Int, attemptsLeft: Int) {
        nodeApi.connectedNodes
            .addOnSuccessListener { nodes ->
                val savedId = CompanionSettings.selectedNodeId(appContext)
                val nodeInfos = nodes.map { WearableNodeInfo(it.id, it.name.orEmpty(), inferDeviceTypeFromName(it.name)) }
                NavHub.updateNodes(nodeInfos, savedId)
                val node = if (savedId.isNotBlank()) {
                    nodes.firstOrNull { it.id == savedId } ?: nodes.firstOrNull()
                } else {
                    nodes.firstOrNull()
                }
                if (node == null) {
                    if (attemptsLeft > 1) {
                        report("No node yet. XMS service=$serviceLevel, retry ${NODE_RETRY_COUNT - attemptsLeft + 1}/$NODE_RETRY_COUNT...")
                        mainHandler.postDelayed({
                            connectNodeAfterService(serviceLevel, attemptsLeft - 1)
                        }, NODE_RETRY_DELAY_MS)
                        return@addOnSuccessListener
                    }
                    NavHub.updateConnection(connected = false, message = "No wearable node found (XMS=$serviceLevel)")
                    finishConnectFailure("No node. XMS service=$serviceLevel OK, but Mi Fitness returned 0 devices. Open Mi Fitness > Device, sync Band/Watch, keep it foreground until sync finishes, then return here.")
                    return@addOnSuccessListener
                }
                val inferredType = inferDeviceTypeFromName(node.name)
                val waiters: List<Pair<(Node) -> Unit, (String) -> Unit>>
                synchronized(stateLock) {
                    sharedNode = node
                    connectedDeviceType = inferredType
                    connecting = false
                    nextConnectAllowedAt = 0L
                    consecutiveSendFailures = 0
                    waiters = connectWaiters.toList()
                    connectWaiters.clear()
                }
                NavHub.updateConnection(
                    connected = true,
                    message = "Connected: ${node.name} / ${node.id}",
                    nodeId = node.id,
                    nodeName = node.name.orEmpty(),
                    deviceType = inferredType
                )
                registerIncoming(node)
                for (waiter in waiters) {
                    waiter.first(node)
                }
                if (hasPending()) {
                    scheduleFlush(0L)
                }
            }
            .addOnFailureListener { error ->
                finishConnectFailure("Get nodes failed: ${error.message}")
            }
    }

    private fun finishConnectFailure(error: String) {
        val waiters: List<Pair<(Node) -> Unit, (String) -> Unit>>
        synchronized(stateLock) {
            connecting = false
            nextConnectAllowedAt = SystemClock.elapsedRealtime() + CONNECT_BACKOFF_MS
            waiters = connectWaiters.toList()
            connectWaiters.clear()
        }
        for (waiter in waiters) {
            waiter.second(error)
        }
    }

    private fun installedXiaomiApps(): String {
        val pm = appContext.packageManager
        return XIAOMI_HEALTH_PACKAGES
            .filter { pkg ->
                try {
                    pm.getPackageInfo(pkg, 0)
                    true
                } catch (_: PackageManager.NameNotFoundException) {
                    false
                }
            }
            .joinToString()
            .ifBlank { "none" }
    }

    private fun registerIncoming(node: Node) {
        synchronized(stateLock) {
            if (registeredNodeId == node.id) return
            registeredNodeId = node.id
            activeMessenger = this
        }
        messageApi.addListener(node.id, sharedIncomingListener)
            .addOnSuccessListener {
                Log.d(TAG, "Listener registered: ${node.id}")
            }
            .addOnFailureListener { error ->
                val msg = error.message.orEmpty()
                if (msg.contains("registered", ignoreCase = true)) {
                    Log.d(TAG, "Listener already registered")
                } else {
                    synchronized(stateLock) {
                        if (registeredNodeId == node.id) registeredNodeId = null
                    }
                    Log.w(TAG, "Register listener failed: $msg", error)
                }
            }
    }

    private fun launchPath(node: Node, path: String, onFailure: () -> Unit) {
        nodeApi.launchWearApp(node.id, path)
            .addOnSuccessListener {
                report("Launch OK: $path")
            }
            .addOnFailureListener { error ->
                report("Launch $path failed: ${error.message}")
                onFailure()
            }
    }

    private fun enqueueHandshake(message: String) {
        synchronized(stateLock) {
            pendingHandshakePayload = message
        }
        scheduleFlush(0L)
    }

    private fun scheduleFlush(delayMs: Long) {
        val delay = delayMs.coerceAtLeast(0L)
        val targetAt = SystemClock.elapsedRealtime() + delay
        val tokenToPost: Long
        synchronized(stateLock) {
            if (flushScheduled && scheduledFlushAt <= targetAt + 15L) {
                return
            }
            flushScheduled = true
            scheduledFlushAt = targetAt
            tokenToPost = ++flushPostToken
        }
        mainHandler.postDelayed({ flushNext(tokenToPost) }, delay)
    }

    private fun flushNext(postToken: Long) {
        var dispatchNode: Node? = null
        var dispatchMsg: String? = null
        var dispatchToken = 0L
        var dispatchKind = 0
        var dispatchRetried = false
        var retryDelayMs = -1L
        var reconnectNeeded = false

        synchronized(stateLock) {
            if (postToken != flushPostToken) {
                return
            }
            flushScheduled = false
            scheduledFlushAt = 0L
            val now = SystemClock.elapsedRealtime()
            if (sendInFlight) {
                val elapsed = now - inFlightStartedAt
                if (elapsed < IN_FLIGHT_TIMEOUT_MS) {
                    retryDelayMs = (IN_FLIGHT_TIMEOUT_MS - elapsed) + 60L
                    return@synchronized
                }
                sendInFlight = false
                inFlightToken++
                lastSendFailedAt = now
                consecutiveSendFailures++
                if (inFlightKind == KIND_NAV && !inFlightRetried && pendingNavPayload == null && inFlightPayload != null) {
                    pendingNavPayload = inFlightPayload
                    pendingNavRetried = true
                }
                if (consecutiveSendFailures >= 3) {
                    sharedNode = null
                    registeredNodeId = null
                    handshaked = false
                    lastHandshakeAt = 0L
                }
            }

            val node = sharedNode
            if (node == null) {
                pendingSpeedPayload = null
                reconnectNeeded = pendingConfigPayload != null || pendingNavPayload != null || pendingHandshakePayload != null
                return@synchronized
            }

            val sinceLast = now - lastTxCompletedAt
            if (lastTxCompletedAt > 0L && sinceLast < MIN_TX_GAP_MS) {
                retryDelayMs = MIN_TX_GAP_MS - sinceLast
                return@synchronized
            }

            var kind = 0
            var retried = false
            val nextPayload = when {
                pendingConfigPayload != null -> {
                    kind = KIND_CFG
                    val p = pendingConfigPayload!!
                    pendingConfigPayload = null
                    p
                }
                pendingNavPayload != null -> {
                    kind = KIND_NAV
                    retried = pendingNavRetried
                    pendingNavRetried = false
                    val p = pendingNavPayload!!
                    pendingNavPayload = null
                    p
                }
                pendingHandshakePayload != null -> {
                    kind = KIND_HS
                    val p = pendingHandshakePayload!!
                    pendingHandshakePayload = null
                    p
                }
                pendingSpeedPayload != null -> {
                    kind = KIND_SPEED
                    val p = pendingSpeedPayload!!
                    pendingSpeedPayload = null
                    p
                }
                else -> null
            }

            if (nextPayload != null) {
                sendInFlight = true
                inFlightStartedAt = now
                dispatchToken = ++inFlightToken
                inFlightKind = kind
                inFlightRetried = retried
                inFlightPayload = nextPayload
                dispatchNode = node
                dispatchMsg = nextPayload
                dispatchKind = kind
                dispatchRetried = retried
            }
        }

        if (reconnectNeeded) {
            connectNode(
                bypassBackoff = false,
                onSuccess = { connected ->
                    registerIncoming(connected)
                    if (hasPending()) {
                        scheduleFlush(0L)
                    }
                },
                onFailure = { report(it) }
            )
            return
        }

        if (retryDelayMs >= 0L) {
            scheduleFlush(retryDelayMs)
            return
        }

        val node = dispatchNode ?: return
        val message = dispatchMsg ?: return
        scheduleFlush(IN_FLIGHT_TIMEOUT_MS + 80L)
        sendRaw(node, message, dispatchToken, dispatchKind, dispatchRetried)
    }

    private fun sendRaw(node: Node, message: String, token: Long, kind: Int, retried: Boolean) {
        messageApi.sendMessage(node.id, message.toByteArray(StandardCharsets.UTF_8))
            .addOnSuccessListener {
                val hasMore: Boolean
                synchronized(stateLock) {
                    if (token != inFlightToken) return@addOnSuccessListener
                    sendInFlight = false
                    inFlightPayload = null
                    consecutiveSendFailures = 0
                    lastTxCompletedAt = SystemClock.elapsedRealtime()
                    if (handshaked) {
                        lastHandshakeAt = System.currentTimeMillis()
                    }
                    hasMore = hasPendingLocked()
                }
                report("Sent: $message")
                if (hasMore) {
                    scheduleFlush(MIN_TX_GAP_MS)
                }
            }
            .addOnFailureListener { error ->
                val msg = error.message.orEmpty()
                val hardDisconnect = msg.contains("not connect", ignoreCase = true) ||
                    msg.contains("disconnect", ignoreCase = true) ||
                    msg.contains("no node", ignoreCase = true) ||
                    msg.contains("dead", ignoreCase = true) ||
                    msg.contains("offline", ignoreCase = true)
                var shouldReconnect = false
                var retryDelay = -1L
                synchronized(stateLock) {
                    if (token != inFlightToken) return@addOnFailureListener
                    sendInFlight = false
                    inFlightPayload = null
                    val now = SystemClock.elapsedRealtime()
                    lastTxCompletedAt = now
                    lastSendFailedAt = now
                    consecutiveSendFailures++
                    if (kind == KIND_NAV && !retried && pendingNavPayload == null) {
                        pendingNavPayload = message
                        pendingNavRetried = true
                    }
                    if (hardDisconnect || consecutiveSendFailures >= 3) {
                        sharedNode = null
                        registeredNodeId = null
                        handshaked = false
                        lastHandshakeAt = 0L
                        shouldReconnect = hasPendingLocked()
                    } else if (hasPendingLocked()) {
                        retryDelay = 450L * consecutiveSendFailures
                    }
                }
                report("Send failed: ${error.message}")
                if (shouldReconnect) {
                    mainHandler.postDelayed({
                        connectNode(
                            bypassBackoff = false,
                            onSuccess = { connected ->
                                registerIncoming(connected)
                                if (hasPending()) {
                                    scheduleFlush(0L)
                                }
                            },
                            onFailure = { report(it) }
                        )
                    }, RECONNECT_DELAY_MS)
                } else if (retryDelay >= 0L) {
                    scheduleFlush(retryDelay)
                }
            }
    }

    private fun hasPending(): Boolean {
        return synchronized(stateLock) { hasPendingLocked() }
    }

    private fun report(message: String) {
        status(message)
        NavHub.appendLog("XMS", message)
        val lower = message.lowercase()
        when {
            lower.startsWith("connected:") ||
                lower.startsWith("handshake ok") ||
                lower.startsWith("launch ok") ||
                lower.startsWith("sent:") ||
                lower.startsWith("config ok") -> {
                val n = synchronized(stateLock) { sharedNode }
                NavHub.updateConnection(
                    connected = true,
                    message = message,
                    nodeId = n?.id,
                    nodeName = n?.name,
                    deviceType = connectedDeviceType
                )
            }
            lower.startsWith("no node") ||
                lower.startsWith("xms service unavailable") ||
                lower.startsWith("get nodes failed") ||
                lower.startsWith("send failed:") -> {
                val stillConnected = synchronized(stateLock) { sharedNode != null }
                NavHub.updateConnection(connected = stillConnected, message = message)
            }
        }
        Log.d(TAG, message)
    }

    private fun handleIncoming(nodeId: String, message: ByteArray) {
        val text = String(message, StandardCharsets.UTF_8)
        Log.d(TAG, "RX from $nodeId: $text")
        if (text.contains("\"tag\":\"$HANDSHAKE_TAG\"") || text.contains("\"tag\": \"$HANDSHAKE_TAG\"")) {
            var count = 0
            var parsedVer = 3
            var parsedDev = ""
            try {
                val jsonText = Regex("\\{.*\\}").find(text)?.value
                if (!jsonText.isNullOrBlank()) {
                    val obj = org.json.JSONObject(jsonText)
                    count = obj.optInt("count", 0)
                    parsedVer = obj.optInt("version", obj.optInt("ver", 3))
                    parsedDev = obj.optString("dev", "")
                }
            } catch (_: org.json.JSONException) {
                count = Regex("\"count\"\\s*:\\s*(\\d+)").find(text)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
                parsedVer = Regex("\"version\"\\s*:\\s*(\\d+)").find(text)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 3
            }
            val resolvedDevice = when (parsedDev) {
                NavHub.DEVICE_WATCHS4, NavHub.DEVICE_BAND10 -> parsedDev
                else -> synchronized(stateLock) { connectedDeviceType }
            }
            synchronized(stateLock) {
                handshaked = true
                handshakeSeq++
                peerProtocolVersion = parsedVer
                connectedDeviceType = resolvedDevice
                lastHandshakeAt = System.currentTimeMillis()
                lastHandshakeSentAt = SystemClock.elapsedRealtime()
            }
            NavHub.updateHandshake(resolvedDevice, parsedVer)
            report("Handshake OK ($resolvedDevice v$parsedVer): $nodeId")
            if (count == 0) {
                enqueueHandshake("{\"tag\":\"$HANDSHAKE_TAG\",\"count\":1,\"version\":$PHONE_VERSION_CODE}")
            }
            return
        }
        if (text.contains("\"tag\":\"$CONFIG_TAG\"") || text.contains("\"tag\": \"$CONFIG_TAG\"")) {
            val outerText = Regex("\\{.*\\}").find(text)?.value
            if (!outerText.isNullOrBlank()) {
                try {
                    val outer = org.json.JSONObject(outerText)
                    val isBandInit = outer.optBoolean("init", false)
                    val cfg = outer.optJSONObject("cfg") ?: outer
                    if (isBandInit) {
                        cfg.remove("navSource")
                    }
                    CompanionSettings.applyConfig(appContext, cfg)
                    NavSourceController.syncServices(appContext, startWazeIfInstalled = true)
                    if (isBandInit) {
                        sendConfig(CompanionSettings.configJson(appContext).toString())
                    }
                    report("Config OK từ band")
                    notifyConfigChanged(cfg.toString())
                } catch (e: org.json.JSONException) {
                    report("Config parse fail: ${e.message}")
                }
            }
            return
        }
        report("RX: $text")
    }

    companion object {
        private const val TAG = "XmsWearableMessenger"
        private const val HANDSHAKE_TAG = "__hs__"
        private const val CONFIG_TAG = "__cfg__"
        private const val SPEED_TAG = "__speed__"
        private const val PHONE_VERSION_CODE = 4
        private const val HANDSHAKE_TTL_MS = 120_000L
        private const val HANDSHAKE_RETRY_COOLDOWN_MS = 15_000L
        private const val LAUNCH_TTL_MS = 60_000L
        private const val MIN_TX_GAP_MS = 220L
        private const val IN_FLIGHT_TIMEOUT_MS = 2_500L
        private const val MAX_PAYLOAD_BYTES_BAND10 = 220
        private const val MAX_PAYLOAD_BYTES_WATCHS4 = 320
        private const val NODE_RETRY_COUNT = 4
        private const val NODE_RETRY_DELAY_MS = 1_000L
        private const val CONNECT_BACKOFF_MS = 2_500L
        private const val RECONNECT_DELAY_MS = 800L
        private const val MAX_CONNECT_WAITERS = 4
        private const val CONNECT_STARTED = 1
        private const val CONNECT_JOINED = 2
        private const val CONNECT_BACKOFF = 3
        private const val KIND_CFG = 1
        private const val KIND_NAV = 2
        private const val KIND_HS = 3
        private const val KIND_SPEED = 4
        private val XIAOMI_HEALTH_PACKAGES = listOf(
            "com.xiaomi.wearable",
            "com.mi.health",
            "com.xiaomi.hm.health",
            "com.huami.watch.hmwatchmanager",
            "com.xiaomi.wearable.debug"
        )

        private val stateLock = Any()
        private val mainHandler = Handler(Looper.getMainLooper())
        private val instances = mutableListOf<WeakReference<XmsWearableMessenger>>()
        private val connectWaiters = mutableListOf<Pair<(Node) -> Unit, (String) -> Unit>>()

        @Volatile private var activeMessenger: XmsWearableMessenger? = null
        @Volatile private var sharedNode: Node? = null
        @Volatile private var registeredNodeId: String? = null
        @Volatile private var connecting = false
        @Volatile private var nextConnectAllowedAt = 0L
        @Volatile private var handshaked = false
        @Volatile private var lastHandshakeAt = 0L
        @Volatile private var lastHandshakeSentAt = 0L
        @Volatile private var lastLaunchAt = 0L
        @Volatile var lastSendFailedAt = 0L
            private set
        @Volatile var handshakeSeq = 0L
            private set
        @Volatile var connectedDeviceType: String = NavHub.DEVICE_BAND10
            private set
        @Volatile var peerProtocolVersion: Int = 3
            private set

        fun inferDeviceTypeFromName(name: String?): String {
            val lower = name.orEmpty().lowercase()
            return if (lower.contains("watch") && !lower.contains("band")) {
                NavHub.DEVICE_WATCHS4
            } else {
                NavHub.DEVICE_BAND10
            }
        }
        @Volatile private var sendInFlight = false
        @Volatile private var inFlightStartedAt = 0L
        @Volatile private var inFlightToken = 0L
        @Volatile private var inFlightKind = 0
        @Volatile private var inFlightRetried = false
        @Volatile private var inFlightPayload: String? = null
        @Volatile private var consecutiveSendFailures = 0
        @Volatile private var lastTxCompletedAt = 0L
        @Volatile private var pendingHandshakePayload: String? = null
        @Volatile private var pendingConfigPayload: String? = null
        @Volatile private var pendingNavPayload: String? = null
        @Volatile private var pendingNavRetried = false
        @Volatile private var pendingSpeedPayload: String? = null
        @Volatile private var flushScheduled = false
        @Volatile private var scheduledFlushAt = 0L
        @Volatile private var flushPostToken = 0L

        private val sharedIncomingListener = OnMessageReceivedListener { nodeId, message ->
            val target = synchronized(stateLock) {
                activeMessenger ?: instances.firstNotNullOfOrNull { it.get() }
            }
            target?.handleIncoming(nodeId, message)
        }

        private fun hasPendingLocked(): Boolean {
            return pendingHandshakePayload != null ||
                pendingConfigPayload != null ||
                pendingNavPayload != null ||
                pendingSpeedPayload != null
        }

        private fun notifyConfigChanged(cfgJson: String) {
            val callbacks = synchronized(stateLock) {
                instances.removeAll { it.get() == null }
                instances.mapNotNull { it.get()?.onConfigChanged }
            }
            for (cb in callbacks) {
                cb(cfgJson)
            }
        }
    }
}
