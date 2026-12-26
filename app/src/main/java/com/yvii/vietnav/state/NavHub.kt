package com.yvii.vietnav.state

import android.content.Context
import com.yvii.vietnav.CompanionSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONException
import org.json.JSONObject
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class WearableNodeInfo(
    val id: String,
    val name: String,
    val inferredDeviceType: String = NavHub.DEVICE_BAND10
)

data class LivePayloadPreview(
    val source: String = "",
    val direction: String = "",
    val distance: String = "",
    val street: String = "",
    val eta: String = "",
    val remaining: String = "",
    val speed: String = "",
    val limit: String = "",
    val alert: String = "",
    val thenTurn: String = "",
    val lanes: String = "",
    val avgZone: String = "",
    val rawJson: String = "",
    val byteSize: Int = 0,
    val updatedAtMs: Long = 0L
)

data class RawNotificationSnapshot(
    val packageName: String = "",
    val flags: Int = 0,
    val title: String = "",
    val text: String = "",
    val bigText: String = "",
    val subText: String = "",
    val lines: List<String> = emptyList(),
    val rvTexts: List<String> = emptyList(),
    val iconFallbackDir: String = "",
    val parsedSummary: String = "",
    val timestampMs: Long = 0L
)

data class DiagnosticLogEntry(
    val timestampMs: Long,
    val category: String,
    val message: String
)

data class NavUiState(
    val connected: Boolean = false,
    val connectionMessage: String = "Initializing",
    val connectedNodeId: String = "",
    val connectedNodeName: String = "",
    val connectedDeviceType: String = NavHub.DEVICE_BAND10,
    val protocolVersion: Int = 3,
    val availableNodes: List<WearableNodeInfo> = emptyList(),
    val selectedNodeId: String = "",
    val wazeLinkActive: Boolean = false,
    val wazeNavigating: Boolean = false,
    val wazeNeedsConsent: Boolean = false,
    val wazeStatus: String = "",
    val gmapsListenerBound: Boolean = false,
    val gmapsActive: Boolean = false,
    val gmapsStatus: String = "",
    val speedStatus: String = "",
    val livePreview: LivePayloadPreview? = null,
    val lastRawNotification: RawNotificationSnapshot? = null,
    val logs: List<DiagnosticLogEntry> = emptyList(),
    val settingsRevision: Long = 0L
)

/** Centralized reactive state hub shared between services and Compose UI. */
object NavHub {
    const val DEVICE_BAND10 = "band10"
    const val DEVICE_WATCHS4 = "watchs4"
    private const val MAX_LOGS = 120

    private val _state = MutableStateFlow(NavUiState())
    val state: StateFlow<NavUiState> = _state.asStateFlow()

    fun updateConnection(
        connected: Boolean,
        message: String,
        nodeId: String? = null,
        nodeName: String? = null,
        deviceType: String? = null
    ) {
        _state.update { current ->
            current.copy(
                connected = connected,
                connectionMessage = message,
                connectedNodeId = nodeId ?: if (connected) current.connectedNodeId else "",
                connectedNodeName = nodeName ?: if (connected) current.connectedNodeName else "",
                connectedDeviceType = deviceType ?: current.connectedDeviceType
            )
        }
    }

    fun updateNodes(nodes: List<WearableNodeInfo>, selectedNodeId: String) {
        _state.update { current ->
            current.copy(
                availableNodes = nodes,
                selectedNodeId = selectedNodeId
            )
        }
    }

    fun updateHandshake(deviceType: String, protocolVersion: Int) {
        _state.update { current ->
            current.copy(
                connected = true,
                connectedDeviceType = deviceType,
                protocolVersion = protocolVersion
            )
        }
    }

    fun updateWaze(
        linkActive: Boolean,
        navigating: Boolean,
        needsConsent: Boolean,
        status: String
    ) {
        _state.update { current ->
            current.copy(
                wazeLinkActive = linkActive,
                wazeNavigating = navigating,
                wazeNeedsConsent = needsConsent,
                wazeStatus = status
            )
        }
    }

    fun updateGmaps(
        listenerBound: Boolean,
        active: Boolean,
        status: String
    ) {
        _state.update { current ->
            current.copy(
                gmapsListenerBound = listenerBound,
                gmapsActive = active,
                gmapsStatus = status
            )
        }
    }

    fun updateSpeedStatus(status: String) {
        _state.update { current ->
            if (current.speedStatus == status) current else current.copy(speedStatus = status)
        }
    }

    fun recordOutgoingPayload(rawPayload: String) {
        val trimmed = rawPayload.trim()
        val byteSize = trimmed.toByteArray(StandardCharsets.UTF_8).size
        val now = System.currentTimeMillis()
        val preview = parsePreview(trimmed, byteSize, now)
        _state.update { current ->
            current.copy(livePreview = preview)
        }
    }

    fun recordRawNotification(snapshot: RawNotificationSnapshot) {
        _state.update { current ->
            current.copy(lastRawNotification = snapshot)
        }
    }

    fun appendLog(category: String, message: String) {
        val entry = DiagnosticLogEntry(System.currentTimeMillis(), category, message)
        _state.update { current ->
            val next = (current.logs + entry).let { list ->
                if (list.size > MAX_LOGS) list.takeLast(MAX_LOGS) else list
            }
            current.copy(logs = next)
        }
    }

    fun clearLogs() {
        _state.update { current ->
            current.copy(logs = emptyList())
        }
    }

    fun notifySettingsChanged() {
        _state.update { current ->
            current.copy(settingsRevision = current.settingsRevision + 1L)
        }
    }

    fun formatDiagnosticDump(context: Context): String {
        val s = _state.value
        val fmt = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
        val pkgInfo = try {
            context.packageManager.getPackageInfo(context.packageName, 0)?.versionName ?: "?"
        } catch (_: Exception) {
            "?"
        }
        val sb = StringBuilder()
        sb.appendLine("VietNav Companion v$pkgInfo Diagnostic Dump")
        sb.appendLine("Time: ${fmt.format(Date())}")
        sb.appendLine("Connected: ${s.connected} | Node: ${s.connectedNodeName} (${s.connectedNodeId})")
        sb.appendLine("DeviceType: ${s.connectedDeviceType} | Protocol: v${s.protocolVersion}")
        sb.appendLine("SelectedNodeId: ${s.selectedNodeId.ifBlank { "auto" }} | AvailableNodes: ${s.availableNodes.joinToString { "${it.name}/${it.id}" }.ifBlank { "none" }}")
        sb.appendLine("NavSource: ${CompanionSettings.navSource(context)} | SpeedSource: ${CompanionSettings.effectiveSpeedSource(context)}")
        sb.appendLine("Waze: link=${s.wazeLinkActive}, nav=${s.wazeNavigating}, consent=${s.wazeNeedsConsent}, status=${s.wazeStatus}")
        sb.appendLine("GMaps: bound=${s.gmapsListenerBound}, active=${s.gmapsActive}, status=${s.gmapsStatus}")
        sb.appendLine("Speed: ${s.speedStatus}")
        sb.appendLine("--- Live Preview ---")
        val preview = s.livePreview
        if (preview == null) {
            sb.appendLine("(none)")
        } else {
            sb.appendLine("Bytes=${preview.byteSize} Json=${preview.rawJson}")
        }
        sb.appendLine("--- Last Raw Notification ---")
        val raw = s.lastRawNotification
        if (raw == null) {
            sb.appendLine("(none)")
        } else {
            sb.appendLine("Pkg=${raw.packageName} Flags=0x${raw.flags.toString(16)}")
            sb.appendLine("Title=${raw.title}")
            sb.appendLine("Text=${raw.text}")
            sb.appendLine("BigText=${raw.bigText}")
            sb.appendLine("SubText=${raw.subText}")
            sb.appendLine("Lines=${raw.lines.joinToString(" | ")}")
            sb.appendLine("RvTexts=${raw.rvTexts.joinToString(" | ")}")
            sb.appendLine("IconFallbackDir=${raw.iconFallbackDir}")
            sb.appendLine("Parsed=${raw.parsedSummary}")
        }
        sb.appendLine("--- Recent Logs (${s.logs.size}) ---")
        for (entry in s.logs.takeLast(60)) {
            sb.appendLine("[${fmt.format(Date(entry.timestampMs))}] ${entry.category}: ${entry.message}")
        }
        return sb.toString()
    }

    private fun parsePreview(raw: String, byteSize: Int, nowMs: Long): LivePayloadPreview {
        if (raw.startsWith("{")) {
            try {
                val obj = JSONObject(raw)
                return LivePayloadPreview(
                    source = obj.optString("app", obj.optString("source", "")),
                    direction = obj.optString("dir", obj.optString("direction", "")),
                    distance = obj.optString("dist", obj.optString("distance", "")),
                    street = obj.optString("street", ""),
                    eta = obj.optString("eta", ""),
                    remaining = obj.optString("rem", ""),
                    speed = obj.optString("speed", ""),
                    limit = obj.optString("limit", ""),
                    alert = obj.optString("cam", ""),
                    thenTurn = obj.optString("then", ""),
                    lanes = obj.optString("lanes", ""),
                    avgZone = obj.optString("avg", ""),
                    rawJson = raw,
                    byteSize = byteSize,
                    updatedAtMs = nowMs
                )
            } catch (_: JSONException) {
            }
        }
        val parts = raw.split("|")
        return LivePayloadPreview(
            source = "Legacy",
            direction = parts.getOrElse(0) { "" },
            distance = parts.getOrElse(1) { "" },
            street = parts.getOrElse(2) { "" },
            eta = parts.getOrElse(3) { "" },
            speed = parts.getOrElse(4) { "" },
            rawJson = raw,
            byteSize = byteSize,
            updatedAtMs = nowMs
        )
    }
}
