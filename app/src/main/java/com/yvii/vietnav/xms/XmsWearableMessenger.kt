package com.yvii.vietnav.xms

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.yvii.vietnav.CompanionSettings
import com.xiaomi.xms.wearable.Wearable
import com.xiaomi.xms.wearable.auth.Permission
import com.xiaomi.xms.wearable.message.MessageApi
import com.xiaomi.xms.wearable.message.OnMessageReceivedListener
import com.xiaomi.xms.wearable.node.Node
import com.xiaomi.xms.wearable.node.NodeApi
import java.nio.charset.StandardCharsets

class XmsWearableMessenger(
    context: Context,
    private val status: (String) -> Unit = {}
) {
    private val appContext = context.applicationContext

    /*
     * Xiaomi Wearable SDK transport, not raw BLE GATT.
     *
     * NodeApi lists and launches the paired Vela device/app through Mi Fitness.
     * MessageApi sends small byte payloads over Xiaomi's interconnect channel.
     * AuthApi requests device-manager permission required by some Xiaomi firmware
     * before a third-party companion can launch the wearable quick app.
     */
    private val nodeApi: NodeApi = Wearable.getNodeApi(appContext)
    private val messageApi: MessageApi = Wearable.getMessageApi(appContext)
    private val authApi = Wearable.getAuthApi(appContext)
    private val handler = Handler(Looper.getMainLooper())

    private var currentNode: Node? = null
    private var handshaked = false
    private var lastHandshakeAt = 0L

    private val incomingListener = OnMessageReceivedListener { nodeId, message ->
        val text = String(message, StandardCharsets.UTF_8)
        Log.d(TAG, "RX from $nodeId: $text")
        if (text.contains("\"tag\":\"$HANDSHAKE_TAG\"") || text.contains("\"tag\": \"$HANDSHAKE_TAG\"")) {
            handshaked = true
            lastHandshakeAt = System.currentTimeMillis()
            report("Handshake OK: $nodeId")
            val count = Regex("\"count\"\\s*:\\s*(\\d+)").find(text)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
            if (count < 3) {
                sendRaw("{\"tag\":\"$HANDSHAKE_TAG\",\"count\":${count + 1},\"version\":$PHONE_VERSION_CODE}")
            }
            return@OnMessageReceivedListener
        }
        if (text.contains("\"tag\":\"$CONFIG_TAG\"") || text.contains("\"tag\": \"$CONFIG_TAG\"")) {
            val mode = Regex("\"refreshMode\"\\s*:\\s*\"([^\"]+)\"").find(text)?.groupValues?.getOrNull(1)
            if (!mode.isNullOrBlank()) {
                val saved = CompanionSettings.setRefreshMode(appContext, mode)
                report("Config OK: refresh=$saved")
            }
            return@OnMessageReceivedListener
        }
        report("RX: $text")
    }

    fun refreshNodes() {
        report("Xiaomi apps: ${installedXiaomiApps()}")
        connectNode(
            onSuccess = { node ->
                report("Connected: ${node.name} / ${node.id}")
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
        nodeApi.connectedNodes
            .addOnSuccessListener { nodes ->
                if (nodes.isEmpty()) {
                    report("Diagnosis: SDK OK but node list empty. Mi Fitness may not expose Band 10 to this third-party package/signature.")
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
            onSuccess = { node ->
                registerIncoming(node)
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

    fun sendNavigation(payload: String) {
        val safePayload = payload.take(MAX_PAYLOAD_CHARS)
        ensureReady(
            onReady = {
                // First packet warms the interconnect channel. Vela replies with
                // __hs__, then both sides can exchange compact nav payloads.
                if (!handshaked || System.currentTimeMillis() - lastHandshakeAt > HANDSHAKE_TTL_MS) {
                    sendRaw("{\"tag\":\"$HANDSHAKE_TAG\",\"count\":0,\"version\":$PHONE_VERSION_CODE}")
                    handler.postDelayed({ sendRaw(safePayload) }, 350)
                } else {
                    sendRaw(safePayload)
                }
            },
            onFailure = { report(it) }
        )
    }

    private fun ensureReady(onReady: () -> Unit, onFailure: (String) -> Unit) {
        connectNode(
            onSuccess = { node ->
                registerIncoming(node)
                launchPath(node, "/pages/index") {
                    report("Launch failed, send anyway")
                }
                onReady()
            },
            onFailure = onFailure
        )
    }

    private fun connectNode(onSuccess: (Node) -> Unit, onFailure: (String) -> Unit) {
        currentNode?.let {
            onSuccess(it)
            return
        }

        nodeApi.connectedNodes
            .addOnSuccessListener { nodes ->
                val node = nodes.firstOrNull()
                if (node == null) {
                    onFailure("No node. Installed Xiaomi apps: ${installedXiaomiApps()}. Open Mi Fitness, sync Band 10, then Refresh.")
                    return@addOnSuccessListener
                }
                currentNode = node
                registerIncoming(node)
                onSuccess(node)
            }
            .addOnFailureListener { error ->
                onFailure("Get nodes failed: ${error.message}")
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
        // addListener subscribes to bytes sent by @system.interconnect on Vela.
        // Listener is per node id; duplicate registration is harmless on SDK 1.4.
        messageApi.addListener(node.id, incomingListener)
            .addOnSuccessListener {
                Log.d(TAG, "Listener registered: ${node.id}")
            }
            .addOnFailureListener { error ->
                val msg = error.message.orEmpty()
                if (msg.contains("registered", ignoreCase = true)) {
                    Log.d(TAG, "Listener already registered")
                } else {
                    Log.w(TAG, "Register listener failed: $msg", error)
                }
            }
    }

    private fun launchPath(node: Node, path: String, onFailure: () -> Unit) {
        // launchWearApp asks the Xiaomi host app to open the quick app page on band.
        nodeApi.launchWearApp(node.id, path)
            .addOnSuccessListener {
                report("Launch OK: $path")
            }
            .addOnFailureListener { error ->
                report("Launch $path failed: ${error.message}")
                onFailure()
            }
    }

    private fun sendRaw(message: String) {
        val node = currentNode
        if (node == null) {
            report("No cached node")
            return
        }
        // sendMessage serializes UTF-8 bytes onto the Xiaomi interconnect bridge.
        // Keep payload tiny because watch-side quick apps have limited receive
        // buffers and navigation updates are frequent.
        messageApi.sendMessage(node.id, message.toByteArray(StandardCharsets.UTF_8))
            .addOnSuccessListener {
                report("Sent: $message")
            }
            .addOnFailureListener { error ->
                report("Send failed: ${error.message}")
                currentNode = null
                handshaked = false
            }
    }

    private fun report(message: String) {
        status(message)
        Log.d(TAG, message)
    }

    companion object {
        private const val TAG = "XmsWearableMessenger"
        private const val HANDSHAKE_TAG = "__hs__"
        private const val CONFIG_TAG = "__cfg__"
        private const val PHONE_VERSION_CODE = 3
        private const val HANDSHAKE_TTL_MS = 10_000L
        private const val MAX_PAYLOAD_CHARS = 120
        private val XIAOMI_HEALTH_PACKAGES = listOf(
            "com.xiaomi.wearable",
            "com.mi.health",
            "com.xiaomi.hm.health",
            "com.huami.watch.hmwatchmanager",
            "com.xiaomi.wearable.debug"
        )
    }
}
