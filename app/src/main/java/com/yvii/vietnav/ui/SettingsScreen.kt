package com.yvii.vietnav.ui

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.yvii.vietnav.CompanionSettings
import com.yvii.vietnav.state.NavUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    state: NavUiState,
    strings: UiStrings,
    onSettingMutated: (reconfigureGps: Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    // Read settingsRevision so Compose recomposes on both local edits and wearable __cfg__ updates.
    val revision = state.settingsRevision
    val speedoEnabled = CompanionSettings.speedoEnabled(context)
    val speedoStyle = CompanionSettings.speedoStyle(context)
    val showLimit = CompanionSettings.showLimit(context)
    val camLayout = CompanionSettings.camLayout(context)
    val camAlert = CompanionSettings.camAlert(context)
    val camVib = CompanionSettings.camVibEnabled(context)
    val overVib = CompanionSettings.overspeedVibEnabled(context)
    val vibIntensity = CompanionSettings.vibrationIntensity(context)
    val vibPattern = CompanionSettings.vibrationPattern(context)
    val navSource = CompanionSettings.navSource(context)
    val prefSpeedSource = CompanionSettings.speedSource(context)
    val effectiveSpeedSource = CompanionSettings.effectiveSpeedSource(context)
    val mapsForcesGps = navSource == CompanionSettings.NAV_SOURCE_GMAPS ||
        (effectiveSpeedSource == CompanionSettings.SPEED_SOURCE_GPS &&
            prefSpeedSource == CompanionSettings.SPEED_SOURCE_WAZE)
    val refreshMode = CompanionSettings.refreshMode(context)
    val speedMode = CompanionSettings.speedMode(context)
    val gpsProfile = CompanionSettings.gpsProfile(context)
    val speedProvider = CompanionSettings.speedProvider(context)
    val autoExitMinutes = CompanionSettings.autoExitMinutes(context)
    val lang = CompanionSettings.lang(context)

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item(key = "display_$revision") {
            SettingsGroupCard(title = strings.settingsDisplayTitle) {
                SwitchSettingRow(
                    title = strings.rowSpeedo,
                    description = strings.rowSpeedoDesc,
                    checked = speedoEnabled,
                    onCheckedChange = { enabled ->
                        CompanionSettings.setSpeedoEnabled(context, enabled)
                        onSettingMutated(false)
                    }
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                ChoiceSettingBlock(
                    title = strings.rowSpeedoStyle,
                    options = listOf(
                        CompanionSettings.SPEEDO_SMOOTH to strings.styleSmooth,
                        CompanionSettings.SPEEDO_TICK to strings.styleTick
                    ),
                    selected = speedoStyle,
                    onSelect = { value ->
                        CompanionSettings.setSpeedoStyle(context, value)
                        onSettingMutated(false)
                    }
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SwitchSettingRow(
                    title = strings.rowShowLimit,
                    description = strings.rowShowLimitDesc,
                    checked = showLimit,
                    onCheckedChange = { enabled ->
                        CompanionSettings.setShowLimit(context, enabled)
                        onSettingMutated(false)
                    }
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                ChoiceSettingBlock(
                    title = strings.rowCamLayout,
                    options = listOf(
                        CompanionSettings.CAM_SIDE to strings.camLayoutSide,
                        CompanionSettings.CAM_TOP to strings.camLayoutTop,
                        CompanionSettings.CAM_HINT to strings.camLayoutHint
                    ),
                    selected = camLayout,
                    onSelect = { value ->
                        CompanionSettings.setCamLayout(context, value)
                        onSettingMutated(false)
                    }
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SwitchSettingRow(
                    title = strings.rowCamAlert,
                    description = strings.rowCamAlertDesc,
                    checked = camAlert,
                    onCheckedChange = { enabled ->
                        CompanionSettings.setCamAlert(context, enabled)
                        onSettingMutated(false)
                    }
                )
            }
        }

        item(key = "haptics_$revision") {
            SettingsGroupCard(title = strings.settingsHapticsTitle) {
                SwitchSettingRow(
                    title = strings.rowCamVib,
                    description = strings.rowCamVibDesc,
                    checked = camVib,
                    onCheckedChange = { enabled ->
                        CompanionSettings.setCamVibEnabled(context, enabled)
                        onSettingMutated(false)
                    }
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SwitchSettingRow(
                    title = strings.rowOverVib,
                    description = strings.rowOverVibDesc,
                    checked = overVib,
                    onCheckedChange = { enabled ->
                        CompanionSettings.setOverspeedVibEnabled(context, enabled)
                        onSettingMutated(false)
                    }
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                ChoiceSettingBlock(
                    title = strings.rowVibIntensity,
                    options = listOf(
                        "strong" to strings.vibStrong,
                        "medium" to strings.vibMedium,
                        "light" to strings.vibLight
                    ),
                    selected = vibIntensity,
                    onSelect = { value ->
                        CompanionSettings.setVibrationIntensity(context, value)
                        onSettingMutated(false)
                    }
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                ChoiceSettingBlock(
                    title = strings.rowVibPattern,
                    options = listOf(
                        "smart" to strings.patSmart,
                        "long" to strings.patLong,
                        "double" to strings.patDouble,
                        "off" to strings.patOff
                    ),
                    selected = vibPattern,
                    onSelect = { value ->
                        CompanionSettings.setVibrationPattern(context, value)
                        onSettingMutated(false)
                    }
                )
            }
        }

        item(key = "sync_$revision") {
            SettingsGroupCard(title = strings.settingsSyncTitle) {
                ChoiceSettingBlock(
                    title = strings.rowSpeedSource,
                    badge = if (mapsForcesGps) strings.speedSrcGpsMaps else null,
                    options = listOf(
                        CompanionSettings.SPEED_SOURCE_WAZE to strings.speedSrcWaze,
                        CompanionSettings.SPEED_SOURCE_GPS to strings.speedSrcGps
                    ),
                    selected = prefSpeedSource,
                    onSelect = { value ->
                        CompanionSettings.setSpeedSource(context, value)
                        onSettingMutated(false)
                    }
                )
                if (mapsForcesGps || navSource != CompanionSettings.NAV_SOURCE_WAZE) {
                    val semantic = LocalVietNavColors.current
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 10.dp),
                        shape = MaterialTheme.shapes.small,
                        color = if (mapsForcesGps) {
                            semantic.warningContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        }
                    ) {
                        Text(
                            text = strings.rowSpeedSourceForcedMaps,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (mapsForcesGps) {
                                semantic.onWarningContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        )
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                ChoiceSettingBlock(
                    title = strings.rowRefreshMode,
                    options = listOf(
                        CompanionSettings.REFRESH_REALTIME to strings.refreshRealtime,
                        CompanionSettings.REFRESH_CHANGES to strings.refreshChanges
                    ),
                    selected = refreshMode,
                    onSelect = { value ->
                        CompanionSettings.setRefreshMode(context, value)
                        onSettingMutated(false)
                    }
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                ChoiceSettingBlock(
                    title = strings.rowSpeedMode,
                    options = listOf(
                        "distance" to strings.speedModeDistance,
                        "gps" to strings.speedModeGps
                    ),
                    selected = speedMode,
                    onSelect = { value ->
                        CompanionSettings.setSpeedMode(context, value)
                        onSettingMutated(false)
                    }
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                ChoiceSettingBlock(
                    title = strings.rowGpsProfile,
                    options = listOf(
                        CompanionSettings.GPS_SMOOTH to strings.gpsSmooth,
                        CompanionSettings.GPS_BALANCED to strings.gpsBalanced,
                        CompanionSettings.GPS_RESPONSIVE to strings.gpsResponsive,
                        CompanionSettings.GPS_REALTIME to strings.gpsRealtime
                    ),
                    selected = gpsProfile,
                    onSelect = { value ->
                        CompanionSettings.setGpsProfile(context, value)
                        onSettingMutated(true)
                    }
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                ChoiceSettingBlock(
                    title = strings.rowSpeedProvider,
                    options = listOf(
                        CompanionSettings.SPEED_PROVIDER_FUSED to strings.providerFused,
                        CompanionSettings.SPEED_PROVIDER_LOCATION_MANAGER to strings.providerLm
                    ),
                    selected = speedProvider,
                    onSelect = { value ->
                        CompanionSettings.setSpeedProvider(context, value)
                        onSettingMutated(true)
                    }
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                ChoiceSettingBlock(
                    title = strings.rowAutoExit,
                    options = listOf(
                        "0" to strings.autoExitOff,
                        "5" to "5m",
                        "10" to "10m",
                        "20" to "20m"
                    ),
                    selected = autoExitMinutes.toString(),
                    onSelect = { value ->
                        CompanionSettings.setAutoExitMinutes(context, value.toIntOrNull() ?: 10)
                        onSettingMutated(false)
                    }
                )
            }
        }

        item(key = "language_$revision") {
            LanguageCard(
                context = context,
                strings = strings,
                selectedLang = lang,
                onSettingMutated = onSettingMutated
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LanguageCard(
    context: Context,
    strings: UiStrings,
    selectedLang: String,
    onSettingMutated: (reconfigureGps: Boolean) -> Unit
) {
    val options = listOf(
        CompanionSettings.LANG_EN to strings.langEnglish,
        CompanionSettings.LANG_VI to strings.langVietnamese
    )
    SettingsGroupCard(title = strings.settingsLangTitle) {
        Text(
            text = strings.rowLangDesc,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(12.dp))
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            options.forEachIndexed { index, (code, label) ->
                SegmentedButton(
                    selected = selectedLang == code,
                    onClick = {
                        if (selectedLang != code) {
                            CompanionSettings.setLang(context, code)
                            onSettingMutated(false)
                        }
                    },
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(text = label)
                }
            }
        }
    }
}

@Composable
private fun SettingsGroupCard(
    title: String,
    content: @Composable () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.height(8.dp))
            content()
        }
    }
}

@Composable
private fun SwitchSettingRow(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(role = Role.Switch) { onCheckedChange(!checked) }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChoiceSettingBlock(
    title: String,
    options: List<Pair<String, String>>,
    selected: String,
    onSelect: (String) -> Unit,
    badge: String? = null
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (!badge.isNullOrBlank()) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.secondaryContainer
                ) {
                    Text(
                        text = badge,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            options.forEach { (value, label) ->
                FilterChip(
                    selected = selected == value,
                    onClick = { onSelect(value) },
                    label = { Text(text = label) },
                    modifier = Modifier.heightIn(min = 48.dp)
                )
            }
        }
    }
}
