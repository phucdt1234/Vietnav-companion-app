package com.yvii.vietnav.ui

import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yvii.vietnav.CompanionSettings
import com.yvii.vietnav.notification.NavigationNotificationListener
import com.yvii.vietnav.state.LivePayloadPreview
import com.yvii.vietnav.state.NavHub
import com.yvii.vietnav.state.NavUiState
import com.yvii.vietnav.state.WearableNodeInfo

@Composable
fun DashboardScreen(
    state: NavUiState,
    strings: UiStrings,
    navSource: String,
    wazeInstalled: Boolean,
    notifPermGranted: Boolean,
    onSelectNode: (String) -> Unit,
    onRefreshNodes: () -> Unit,
    onOpenMiFitness: () -> Unit,
    onSelectNavSource: (String) -> Unit,
    onRequestWazeConsent: () -> Unit,
    onOpenNotificationAccess: () -> Unit,
    onOpenDiagnosticsTab: () -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item(key = "connection") {
            ConnectionSummaryCard(state = state, strings = strings)
        }
        item(key = "wearable_picker") {
            WearablePickerCard(
                state = state,
                strings = strings,
                onSelectNode = onSelectNode,
                onRefreshNodes = onRefreshNodes,
                onOpenMiFitness = onOpenMiFitness
            )
        }
        item(key = "nav_source") {
            NavSourceCard(
                state = state,
                strings = strings,
                navSource = navSource,
                wazeInstalled = wazeInstalled,
                notifPermGranted = notifPermGranted,
                onSelectNavSource = onSelectNavSource,
                onRequestWazeConsent = onRequestWazeConsent,
                onOpenNotificationAccess = onOpenNotificationAccess
            )
        }
        item(key = "live_preview") {
            LivePayloadPreviewCard(
                preview = state.livePreview,
                strings = strings,
                onOpenDiagnosticsTab = onOpenDiagnosticsTab
            )
        }
    }
}

@Composable
private fun ConnectionSummaryCard(
    state: NavUiState,
    strings: UiStrings
) {
    val semantic = LocalVietNavColors.current
    val badgeBg = if (state.connected) semantic.connectedContainer else MaterialTheme.colorScheme.errorContainer
    val badgeFg = if (state.connected) semantic.onConnectedContainer else MaterialTheme.colorScheme.onErrorContainer
    val deviceLabel = deviceTypeLabel(state.connectedDeviceType, strings)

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
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = badgeBg
                ) {
                    Text(
                        text = if (state.connected) strings.connected else strings.disconnected,
                        color = badgeFg,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.secondaryContainer
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Watch,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "$deviceLabel · v${state.protocolVersion}",
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = state.connectionMessage,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )

            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(modifier = Modifier.height(10.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Speed,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = state.speedStatus.ifBlank { strings.speedWaiting },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun WearablePickerCard(
    state: NavUiState,
    strings: UiStrings,
    onSelectNode: (String) -> Unit,
    onRefreshNodes: () -> Unit,
    onOpenMiFitness: () -> Unit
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
                    text = strings.wearableSectionTitle,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                TextButton(
                    onClick = onRefreshNodes,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = strings.wearableRefresh)
                }
            }

            if (state.availableNodes.isEmpty()) {
                Spacer(modifier = Modifier.height(6.dp))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = strings.wearableEmptyTitle,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = strings.wearableEmptyBody,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            FilledTonalButton(
                                onClick = onOpenMiFitness,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                            ) {
                                Text(
                                    text = strings.openMiFitness,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            OutlinedButton(
                                onClick = onRefreshNodes,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                            ) {
                                Text(
                                    text = strings.wearableRefresh,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            } else {
                Spacer(modifier = Modifier.height(6.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    state.availableNodes.forEach { node ->
                        WearableNodeRow(
                            node = node,
                            selected = isNodeSelected(state, node),
                            explicitSelection = state.selectedNodeId == node.id,
                            strings = strings,
                            onSelect = { onSelectNode(node.id) }
                        )
                    }
                }
            }
        }
    }
}

private fun isNodeSelected(state: NavUiState, node: WearableNodeInfo): Boolean {
    return if (state.selectedNodeId.isNotBlank()) {
        state.selectedNodeId == node.id
    } else {
        state.connectedNodeId == node.id
    }
}

@Composable
private fun WearableNodeRow(
    node: WearableNodeInfo,
    selected: Boolean,
    explicitSelection: Boolean,
    strings: UiStrings,
    onSelect: () -> Unit
) {
    val container = if (selected) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val titleColor = if (selected) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val subtitleColor = if (selected) {
        MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(role = Role.RadioButton, onClick = onSelect),
        shape = MaterialTheme.shapes.medium,
        color = container
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            RadioButton(
                selected = selected,
                onClick = null
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = node.name.ifBlank { node.id },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = titleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${deviceTypeLabel(node.inferredDeviceType, strings)} · ${node.id}",
                    style = MaterialTheme.typography.bodySmall,
                    color = subtitleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (selected) {
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (explicitSelection) strings.wearableActiveTag else strings.wearableAutoTag,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = titleColor
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NavSourceCard(
    state: NavUiState,
    strings: UiStrings,
    navSource: String,
    wazeInstalled: Boolean,
    notifPermGranted: Boolean,
    onSelectNavSource: (String) -> Unit,
    onRequestWazeConsent: () -> Unit,
    onOpenNotificationAccess: () -> Unit
) {
    val options = listOf(
        CompanionSettings.NAV_SOURCE_AUTO to strings.navAuto,
        CompanionSettings.NAV_SOURCE_WAZE to strings.navWaze,
        CompanionSettings.NAV_SOURCE_GMAPS to strings.navGmaps
    )

    val needsWazeConsent = navSource != CompanionSettings.NAV_SOURCE_GMAPS &&
        wazeInstalled &&
        state.wazeNeedsConsent
    val needsNotifAction = navSource != CompanionSettings.NAV_SOURCE_WAZE &&
        (!notifPermGranted || !state.gmapsListenerBound)

    val cleanMapsStatus = state.gmapsStatus
        .takeIf { it != NavigationNotificationListener.STATUS_HIDDEN_WAZE }
        .orEmpty()

    val wazeStatusLine = when {
        !wazeInstalled -> if (navSource == CompanionSettings.NAV_SOURCE_WAZE) {
            strings.wazeMissing
        } else {
            strings.navAutoWazeMissing
        }
        needsWazeConsent -> strings.navStatusWazeConsent
        state.wazeStatus.isNotBlank() -> state.wazeStatus
        navSource == CompanionSettings.NAV_SOURCE_WAZE -> strings.navStatusWazeReady
        else -> strings.navStatusAutoWazeWait
    }

    val gmapsStatusLine = when {
        !notifPermGranted -> strings.navStatusGmapsNoPerm
        !state.gmapsListenerBound -> strings.navStatusGmapsUnbound
        cleanMapsStatus.isNotBlank() -> if (navSource == CompanionSettings.NAV_SOURCE_GMAPS) {
            "$cleanMapsStatus (${strings.navGpsSpeedForcedTag})"
        } else {
            cleanMapsStatus
        }
        navSource == CompanionSettings.NAV_SOURCE_GMAPS -> strings.navStatusGmapsReady
        else -> strings.navStatusAutoGmapsWait
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = strings.navSourceTitle,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = strings.navSourceDesc,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(12.dp))
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                options.forEachIndexed { index, (value, label) ->
                    SegmentedButton(
                        selected = navSource == value,
                        onClick = { onSelectNavSource(value) },
                        shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text(
                            text = label,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (navSource != CompanionSettings.NAV_SOURCE_GMAPS) {
                    Text(
                        text = wazeStatusLine,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (navSource != CompanionSettings.NAV_SOURCE_WAZE) {
                    Text(
                        text = gmapsStatusLine,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (needsWazeConsent) {
                Spacer(modifier = Modifier.height(12.dp))
                Button(
                    onClick = onRequestWazeConsent,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Security,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(text = strings.wazeConsentBtn)
                }
            }

            if (needsNotifAction) {
                Spacer(modifier = Modifier.height(10.dp))
                FilledTonalButton(
                    onClick = onOpenNotificationAccess,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.NotificationsActive,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (!notifPermGranted) strings.notifAccessBtn else strings.notifRebindBtn
                    )
                }
            }
        }
    }
}

@Composable
private fun LivePayloadPreviewCard(
    preview: LivePayloadPreview?,
    strings: UiStrings,
    onOpenDiagnosticsTab: () -> Unit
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
                    text = strings.previewTitle,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (preview != null) {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.tertiaryContainer
                    ) {
                        Text(
                            text = "${preview.source.ifBlank { "Nav" }} · ${preview.byteSize} B",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            if (preview == null) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = strings.previewEmptyTitle,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = strings.previewEmptyBody,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        FilledTonalButton(
                            onClick = onOpenDiagnosticsTab,
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text(text = strings.previewOpenTestBtn)
                        }
                    }
                }
            } else {
                // Lead with primary turn maneuver, distance, and street name.
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = preview.direction.ifBlank { "UNKNOWN" },
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = preview.distance.ifBlank { "--" },
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        if (preview.street.isNotBlank()) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = preview.street,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                val etaText = buildString {
                    append(preview.eta.ifBlank { "--:--" })
                    if (preview.remaining.isNotBlank()) {
                        append(" · ")
                        append(preview.remaining)
                    }
                }
                val speedText = buildString {
                    append(preview.speed.ifBlank { "--" })
                    append(" km/h")
                    if (preview.limit.isNotBlank()) {
                        append(" · ")
                        append(strings.previewLimitPrefix)
                        append(" ")
                        append(preview.limit)
                    }
                }

                PreviewMetricRow(label = strings.previewEtaRem, value = etaText)
                PreviewMetricRow(label = strings.previewSpeedLimit, value = speedText)

                if (preview.alert.isNotBlank()) {
                    val semantic = LocalVietNavColors.current
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = strings.previewAlert,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = semantic.warningContainer
                        ) {
                            Text(
                                text = preview.alert,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = semantic.onWarningContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }

                if (preview.avgZone.isNotBlank()) {
                    PreviewMetricRow(
                        label = strings.previewAvgZone,
                        value = formatAvgZone(preview.avgZone)
                    )
                }

                if (preview.thenTurn.isNotBlank()) {
                    PreviewMetricRow(label = strings.previewThen, value = preview.thenTurn)
                }

                if (preview.lanes.isNotBlank()) {
                    PreviewMetricRow(
                        label = strings.previewLanes,
                        value = preview.lanes,
                        monospace = true
                    )
                }

                PreviewMetricRow(
                    label = strings.previewBytes,
                    value = "${preview.byteSize} B",
                    monospace = true
                )
            }
        }
    }
}

@Composable
private fun PreviewMetricRow(
    label: String,
    value: String,
    monospace: Boolean = false
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontFamily = if (monospace) FontFamily.Monospace else FontFamily.Default,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private fun formatAvgZone(raw: String): String {
    val parts = raw.split(":")
    if (parts.size == 3) {
        return "${parts[0]} km/h · ${parts[1]}m · ${parts[2]}%"
    }
    return raw
}

private fun deviceTypeLabel(deviceType: String, strings: UiStrings): String {
    return if (deviceType == NavHub.DEVICE_WATCHS4) {
        strings.deviceWatchS4
    } else {
        strings.deviceBand10
    }
}
