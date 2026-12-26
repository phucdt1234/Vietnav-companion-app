package com.yvii.vietnav.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yvii.vietnav.state.DiagnosticLogEntry
import com.yvii.vietnav.state.NavHub
import com.yvii.vietnav.state.NavUiState
import com.yvii.vietnav.state.RawNotificationSnapshot
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class TestPayloadPreset(
    val label: String,
    val payload: String
)

private val TEST_PRESETS = listOf(
    TestPayloadPreset(
        label = "Band 10 v4 (rem + avg + cam)",
        payload = "{\"dir\":\"LEFT\",\"dist\":\"350m\",\"street\":\"Nguyễn Văn Linh\",\"app\":\"Waze\",\"eta\":\"14:30\",\"rem\":\"4.2km\",\"speed\":\"52\",\"limit\":\"60\",\"cam\":\"speed:450\",\"avg\":\"58:1200:45\"}"
    ),
    TestPayloadPreset(
        label = "Watch S4 v4 full cockpit (lanes + then + rem + avg + cam)",
        payload = "{\"dir\":\"ROUNDABOUT_EXIT_2\",\"dist\":\"180m\",\"street\":\"Đường Nguyễn Văn Linh\",\"app\":\"Waze\",\"eta\":\"14:35\",\"rem\":\"4.2km\",\"speed\":\"52\",\"limit\":\"60\",\"cam\":\"speed:140\",\"avg\":\"58:1200:45\",\"then\":\"RIGHT\",\"lanes\":\"4:0,1:1,32:32\"}"
    ),
    TestPayloadPreset(
        label = "Waze free-roam + avg + cam",
        payload = "{\"dir\":\"STRAIGHT\",\"dist\":\"--\",\"street\":\"Nguyễn Văn Linh\",\"app\":\"Waze\",\"eta\":\"--:--\",\"speed\":\"48\",\"limit\":\"60\",\"cam\":\"speed:350\",\"avg\":\"55:900:60\"}"
    ),
    TestPayloadPreset(
        label = "Google Maps VN roundabout",
        payload = "{\"dir\":\"ROUNDABOUT_EXIT_2\",\"dist\":\"200m\",\"app\":\"Google Maps\",\"eta\":\"14:35\",\"speed\":\"38\",\"street\":\"Vòng xoay Dân Chủ\"}"
    ),
    TestPayloadPreset(
        label = "Waze roadwork hazard",
        payload = "{\"dir\":\"STRAIGHT\",\"dist\":\"300m\",\"street\":\"Xa lộ Hà Nội\",\"app\":\"Waze\",\"eta\":\"14:30\",\"speed\":\"48\",\"limit\":\"60\",\"cam\":\"work:300\"}"
    ),
    TestPayloadPreset(
        label = "Waze accident hazard",
        payload = "{\"dir\":\"KEEP_LEFT\",\"dist\":\"250m\",\"street\":\"Võ Văn Kiệt\",\"app\":\"Waze\",\"eta\":\"14:35\",\"speed\":\"40\",\"limit\":\"60\",\"cam\":\"crash:250\"}"
    ),
    TestPayloadPreset(
        label = "Basic turn: Left",
        payload = "LEFT|100m|Left road|10:18|35"
    ),
    TestPayloadPreset(
        label = "Basic turn: Right",
        payload = "RIGHT|100m|Right road|10:18|35"
    ),
    TestPayloadPreset(
        label = "Basic turn: U-turn left",
        payload = "UTURN_LEFT|40m|U-turn left|10:18|15"
    ),
    TestPayloadPreset(
        label = "Basic turn: Roundabout exit 2",
        payload = "ROUNDABOUT_EXIT_2|120m|Exit 2|10:18|25"
    ),
    TestPayloadPreset(
        label = "Basic turn: Straight",
        payload = "STRAIGHT|300m|Continue|10:18|42"
    ),
    TestPayloadPreset(
        label = "Basic turn: Arrive",
        payload = "ARRIVE|--|Destination|10:18|0"
    )
)

@Composable
fun DiagnosticsScreen(
    state: NavUiState,
    strings: UiStrings,
    onSendTest: (String) -> Unit,
    onLaunchAndSendTest: (String) -> Unit,
    onRescanNotifications: () -> Unit,
    onShowMessage: (String) -> Unit,
    onOpenMiFitness: () -> Unit,
    onDiagnoseSdk: () -> Unit,
    onRefreshNodes: () -> Unit,
    onLaunchWearApp: () -> Unit,
    onCheckInstallState: () -> Unit,
    onOpenNotificationAccess: () -> Unit,
    onAuthorizeWearable: () -> Unit,
    onClearLogs: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item(key = "test_presets") {
            TestPresetsCard(
                strings = strings,
                onSendTest = onSendTest,
                onLaunchAndSendTest = onLaunchAndSendTest
            )
        }
        item(key = "raw_inspector") {
            RawNotificationInspectorCard(
                snapshot = state.lastRawNotification,
                strings = strings,
                onCopyLog = {
                    copyDiagnosticDump(context)
                    onShowMessage(strings.copyLogSnackbar)
                },
                onRescan = {
                    onRescanNotifications()
                    onShowMessage(strings.rescanSnackbar)
                }
            )
        }
        item(key = "sdk_actions") {
            SdkDiagnosticsCard(
                strings = strings,
                onOpenMiFitness = onOpenMiFitness,
                onDiagnoseSdk = onDiagnoseSdk,
                onRefreshNodes = onRefreshNodes,
                onLaunchWearApp = onLaunchWearApp,
                onCheckInstallState = onCheckInstallState,
                onOpenNotificationAccess = onOpenNotificationAccess,
                onAuthorizeWearable = onAuthorizeWearable
            )
        }
        item(key = "recent_logs") {
            RecentLogsCard(
                logs = state.logs,
                strings = strings,
                onClearLogs = onClearLogs
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TestPresetsCard(
    strings: UiStrings,
    onSendTest: (String) -> Unit,
    onLaunchAndSendTest: (String) -> Unit
) {
    var selectedIndex by rememberSaveable { mutableIntStateOf(0) }
    var expanded by remember { mutableStateOf(false) }
    val preset = TEST_PRESETS[selectedIndex.coerceIn(0, TEST_PRESETS.lastIndex)]
    val byteCount = remember(preset) {
        preset.payload.toByteArray(StandardCharsets.UTF_8).size
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = strings.testPresetTitle,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = strings.testPresetDesc,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(12.dp))
            ExposedDropdownMenuBox(
                expanded = expanded,
                onExpandedChange = { expanded = !expanded }
            ) {
                OutlinedTextField(
                    value = preset.label,
                    onValueChange = {},
                    readOnly = true,
                    singleLine = true,
                    label = { Text(text = strings.testPresetLabel) },
                    trailingIcon = {
                        ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded)
                    },
                    modifier = Modifier
                        .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                        .fillMaxWidth()
                )
                ExposedDropdownMenu(
                    expanded = expanded,
                    onDismissRequest = { expanded = false }
                ) {
                    TEST_PRESETS.forEachIndexed { index, item ->
                        DropdownMenuItem(
                            text = { Text(text = item.label) },
                            onClick = {
                                selectedIndex = index
                                expanded = false
                            },
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainerHighest
            ) {
                SelectionContainer {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = "${strings.previewBytes}: $byteCount B",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = preset.payload,
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = { onSendTest(preset.payload) },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Send,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = strings.testSendBtn,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                FilledTonalButton(
                    onClick = { onLaunchAndSendTest(preset.payload) },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = strings.testLaunchSendBtn,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun RawNotificationInspectorCard(
    snapshot: RawNotificationSnapshot?,
    strings: UiStrings,
    onCopyLog: () -> Unit,
    onRescan: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = strings.inspectorTitle,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )

            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FilledTonalButton(
                    onClick = onCopyLog,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ContentCopy,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = strings.copyLogBtn,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                OutlinedButton(
                    onClick = onRescan,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = strings.rescanBtn,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            if (snapshot == null) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = strings.inspectorEmptyTitle,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = strings.inspectorEmptyBody,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                val formatted = remember(snapshot) { formatRawNotification(snapshot) }
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerHighest
                ) {
                    SelectionContainer {
                        Text(
                            text = formatted,
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SdkDiagnosticsCard(
    strings: UiStrings,
    onOpenMiFitness: () -> Unit,
    onDiagnoseSdk: () -> Unit,
    onRefreshNodes: () -> Unit,
    onLaunchWearApp: () -> Unit,
    onCheckInstallState: () -> Unit,
    onOpenNotificationAccess: () -> Unit,
    onAuthorizeWearable: () -> Unit
) {
    val actions = listOf(
        strings.openMiFitness to onOpenMiFitness,
        strings.diagnoseSdkBtn to onDiagnoseSdk,
        strings.refreshNodesBtn to onRefreshNodes,
        strings.launchWearBtn to onLaunchWearApp,
        strings.checkRpkBtn to onCheckInstallState,
        strings.notifAccessBtn to onOpenNotificationAccess,
        strings.authorizeWearBtn to onAuthorizeWearable
    )

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = strings.sdkDiagnosticsTitle,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(2.dp))
            actions.forEach { (label, onClick) ->
                FilledTonalButton(
                    onClick = onClick,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                ) {
                    Text(
                        text = label,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun RecentLogsCard(
    logs: List<DiagnosticLogEntry>,
    strings: UiStrings,
    onClearLogs: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${strings.logsTitle} (${logs.size})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (logs.isNotEmpty()) {
                    TextButton(
                        onClick = onClearLogs,
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text(text = strings.logsClearBtn)
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            if (logs.isEmpty()) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = strings.logsEmptyTitle,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = strings.logsEmptyBody,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                val logText = remember(logs) {
                    val fmt = SimpleDateFormat("HH:mm:ss", Locale.US)
                    logs.asReversed().take(60).joinToString("\n") { entry ->
                        "[${fmt.format(Date(entry.timestampMs))}] ${entry.category}: ${entry.message}"
                    }
                }
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerHighest
                ) {
                    SelectionContainer {
                        Text(
                            text = logText,
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }
        }
    }
}

private fun copyDiagnosticDump(context: Context) {
    val dump = NavHub.formatDiagnosticDump(context)
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    clipboard.setPrimaryClip(ClipData.newPlainText("VietNav Diagnostic Dump", dump))
}

private fun formatRawNotification(snapshot: RawNotificationSnapshot): String {
    val fmt = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
    val time = if (snapshot.timestampMs > 0L) fmt.format(Date(snapshot.timestampMs)) else "--"
    return buildString {
        appendLine("time: $time")
        appendLine("pkg: ${snapshot.packageName.ifBlank { "(none)" }}")
        appendLine("flags: 0x${snapshot.flags.toString(16)}")
        appendLine("title: ${snapshot.title.ifBlank { "(empty)" }}")
        appendLine("text: ${snapshot.text.ifBlank { "(empty)" }}")
        appendLine("bigText: ${snapshot.bigText.ifBlank { "(empty)" }}")
        appendLine("subText: ${snapshot.subText.ifBlank { "(empty)" }}")
        appendLine("lines: ${snapshot.lines.joinToString(" | ").ifBlank { "(empty)" }}")
        appendLine("rvTexts: ${snapshot.rvTexts.joinToString(" | ").ifBlank { "(empty)" }}")
        appendLine("iconFallbackDir: ${snapshot.iconFallbackDir.ifBlank { "(none)" }}")
        append("parsedSummary: ${snapshot.parsedSummary.ifBlank { "(none)" }}")
    }
}
