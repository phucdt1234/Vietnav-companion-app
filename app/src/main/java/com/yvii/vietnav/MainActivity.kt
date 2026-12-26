package com.yvii.vietnav

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.service.notification.NotificationListenerService
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Troubleshoot
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.yvii.vietnav.notification.NavigationNotificationListener
import com.yvii.vietnav.state.NavHub
import com.yvii.vietnav.ui.DashboardScreen
import com.yvii.vietnav.ui.DiagnosticsScreen
import com.yvii.vietnav.ui.SettingsScreen
import com.yvii.vietnav.ui.VietNavTheme
import com.yvii.vietnav.ui.uiStringsFor
import com.yvii.vietnav.wazemod.WazeModClient
import com.yvii.vietnav.wazemod.WazeModRelayService
import com.yvii.vietnav.xms.XmsWearableMessenger
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private lateinit var messenger: XmsWearableMessenger
    private var pendingNavSource: String? = null
    private var notifPermGranted by mutableStateOf(false)
    private var wazeInstalled by mutableStateOf(false)
    private val snackbarEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)

    private val startupPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        SpeedProvider.syncSpeedSource(this)
        NavHub.updateSpeedStatus(SpeedProvider.statusText(this))
    }

    private val bluetoothPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val chosen = pendingNavSource ?: CompanionSettings.NAV_SOURCE_AUTO
        pendingNavSource = null
        if (granted) {
            applySelectedNavSource(chosen)
        } else {
            postSnackbar(currentStrings().btDenied)
        }
    }

    private val wazeConsentLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            postSnackbar(currentStrings().wazeConsentOk)
            NavSourceController.syncServices(this, startWazeIfInstalled = true)
            syncServiceStatusToHub()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        requestStartupPermissions()

        messenger = XmsWearableMessenger(this)
        messenger.onConfigChanged = {
            SpeedProvider.syncSpeedSource(this)
            NavHub.notifySettingsChanged()
        }

        notifPermGranted = isNotificationListenerEnabled()
        wazeInstalled = NavSourceController.isWazeInstalled(this)
        syncServiceStatusToHub()
        VietNavForegroundService.start(this)
        messenger.ensureConnectedIfNeeded()
        SpeedProvider.start(this)
        NavHub.updateSpeedStatus(SpeedProvider.statusText(this))

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    NavHub.updateSpeedStatus(SpeedProvider.statusText(this@MainActivity))
                    notifPermGranted = isNotificationListenerEnabled()
                    wazeInstalled = NavSourceController.isWazeInstalled(this@MainActivity)
                    delay(SPEED_REFRESH_INTERVAL_MS)
                }
            }
        }

        setContent {
            VietNavTheme {
                VietNavCompanionShell()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        notifPermGranted = isNotificationListenerEnabled()
        wazeInstalled = NavSourceController.isWazeInstalled(this)
        requestNotificationListenerRebind()
        VietNavForegroundService.start(this)
        NavSourceController.syncServices(this, startWazeIfInstalled = true)
        messenger.ensureConnectedIfNeeded()
        SpeedProvider.syncSpeedSource(this)
        syncServiceStatusToHub()
        NavHub.updateSpeedStatus(SpeedProvider.statusText(this))
        NavHub.notifySettingsChanged()
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    private fun VietNavCompanionShell() {
        val uiState by NavHub.state.collectAsStateWithLifecycle()
        val snackbarHostState = remember { SnackbarHostState() }
        var selectedTab by rememberSaveable { mutableIntStateOf(TAB_DASHBOARD) }

        val lang = remember(uiState.settingsRevision) { CompanionSettings.lang(this) }
        val navSource = remember(uiState.settingsRevision) { CompanionSettings.navSource(this) }
        val strings = remember(lang) { uiStringsFor(lang) }

        LaunchedEffect(Unit) {
            snackbarEvents.collect { message ->
                snackbarHostState.showSnackbar(message)
            }
        }

        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = strings.appBarTitle,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        titleContentColor = MaterialTheme.colorScheme.onSurface
                    )
                )
            },
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                NavigationBar(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                ) {
                    NavigationBarItem(
                        selected = selectedTab == TAB_DASHBOARD,
                        onClick = { selectedTab = TAB_DASHBOARD },
                        icon = { Icon(Icons.Rounded.Explore, contentDescription = null) },
                        label = { Text(text = strings.tabDashboard, maxLines = 1) }
                    )
                    NavigationBarItem(
                        selected = selectedTab == TAB_SETTINGS,
                        onClick = { selectedTab = TAB_SETTINGS },
                        icon = { Icon(Icons.Rounded.Tune, contentDescription = null) },
                        label = { Text(text = strings.tabSettings, maxLines = 1) }
                    )
                    NavigationBarItem(
                        selected = selectedTab == TAB_DIAGNOSTICS,
                        onClick = { selectedTab = TAB_DIAGNOSTICS },
                        icon = { Icon(Icons.Rounded.Troubleshoot, contentDescription = null) },
                        label = { Text(text = strings.tabDiagnostics, maxLines = 1) }
                    )
                }
            }
        ) { innerPadding ->
            when (selectedTab) {
                TAB_DASHBOARD -> DashboardScreen(
                    state = uiState,
                    strings = strings,
                    navSource = navSource,
                    wazeInstalled = wazeInstalled,
                    notifPermGranted = notifPermGranted,
                    onSelectNode = { nodeId -> messenger.selectNode(nodeId) },
                    onRefreshNodes = { messenger.refreshNodes() },
                    onOpenMiFitness = { messenger.openMiFitness() },
                    onSelectNavSource = { source -> onSelectNavSource(source) },
                    onRequestWazeConsent = { requestWazeConsent() },
                    onOpenNotificationAccess = { openNotificationAccess() },
                    onOpenDiagnosticsTab = { selectedTab = TAB_DIAGNOSTICS },
                    modifier = Modifier.padding(innerPadding)
                )
                TAB_SETTINGS -> SettingsScreen(
                    state = uiState,
                    strings = strings,
                    onSettingMutated = { reconfigureGps -> onSettingMutated(reconfigureGps) },
                    modifier = Modifier.padding(innerPadding)
                )
                else -> DiagnosticsScreen(
                    state = uiState,
                    strings = strings,
                    onSendTest = { payload ->
                        messenger.sendNavigation(payload)
                        postSnackbar(strings.testSentSnackbar)
                    },
                    onLaunchAndSendTest = { payload ->
                        messenger.launchWearApp()
                        messenger.sendNavigation(payload)
                        postSnackbar(strings.testLaunchSentSnackbar)
                    },
                    onRescanNotifications = { NavigationNotificationListener.rescanActiveNow() },
                    onShowMessage = { message -> postSnackbar(message) },
                    onOpenMiFitness = { messenger.openMiFitness() },
                    onDiagnoseSdk = { messenger.diagnose() },
                    onRefreshNodes = { messenger.refreshNodes() },
                    onLaunchWearApp = { messenger.launchWearApp() },
                    onCheckInstallState = { messenger.checkInstallState() },
                    onOpenNotificationAccess = { openNotificationAccess() },
                    onAuthorizeWearable = { messenger.requestWearablePermission() },
                    onClearLogs = { NavHub.clearLogs() },
                    modifier = Modifier.padding(innerPadding)
                )
            }
        }
    }

    private fun requestStartupPermissions() {
        val needed = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            needed.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
                needed.add(Manifest.permission.ACCESS_FINE_LOCATION)
            }
            if (checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
                needed.add(Manifest.permission.ACCESS_COARSE_LOCATION)
            }
        }
        if (needed.isNotEmpty()) {
            startupPermissionLauncher.launch(needed.toTypedArray())
        }
    }

    private fun onSelectNavSource(source: String) {
        val installed = NavSourceController.isWazeInstalled(this)
        wazeInstalled = installed
        if (source == CompanionSettings.NAV_SOURCE_WAZE && !installed) {
            postSnackbar(currentStrings().wazeMissing)
            return
        }
        val needsWazeService = source != CompanionSettings.NAV_SOURCE_GMAPS && installed
        if (needsWazeService &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
        ) {
            pendingNavSource = source
            bluetoothPermissionLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
            return
        }
        applySelectedNavSource(source)
    }

    private fun applySelectedNavSource(source: String) {
        if (source != CompanionSettings.NAV_SOURCE_WAZE) {
            requestNotificationListenerRebind()
        }
        NavSourceController.applyNavSource(this, source, startWazeIfInstalled = true)
        pushConfig()
        syncServiceStatusToHub()
        NavHub.updateSpeedStatus(SpeedProvider.statusText(this))
        NavHub.notifySettingsChanged()
    }

    private fun onSettingMutated(reconfigureGps: Boolean) {
        if (reconfigureGps) {
            SpeedProvider.configure(this)
        }
        SpeedProvider.syncSpeedSource(this)
        pushConfig()
        NavHub.updateSpeedStatus(SpeedProvider.statusText(this))
        NavHub.notifySettingsChanged()
    }

    private fun requestWazeConsent() {
        try {
            val intent = Intent(WazeModClient.REQUEST_ACCESS_ACTION)
                .setPackage(WazeModClient.WAZE_PACKAGE)
            wazeConsentLauncher.launch(intent)
        } catch (_: ActivityNotFoundException) {
            postSnackbar(currentStrings().wazeConsentFail)
        }
    }

    private fun openNotificationAccess() {
        requestNotificationListenerRebind()
        try {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        } catch (_: ActivityNotFoundException) {
            postSnackbar(currentStrings().notifDisabled)
        }
    }

    private fun requestNotificationListenerRebind() {
        if (!isNotificationListenerEnabled()) {
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            NotificationListenerService.requestRebind(
                ComponentName(this, NavigationNotificationListener::class.java)
            )
        }
    }

    private fun isNotificationListenerEnabled(): Boolean {
        val enabled = Settings.Secure.getString(contentResolver, "enabled_notification_listeners")
            ?: return false
        val target = ComponentName(this, NavigationNotificationListener::class.java).flattenToString()
        return enabled.split(':').any { item -> item.equals(target, ignoreCase = true) }
    }

    private fun syncServiceStatusToHub() {
        NavHub.updateGmaps(
            listenerBound = NavigationNotificationListener.listenerConnected,
            active = NavigationNotificationListener.isGoogleMapsActive(),
            status = NavigationNotificationListener.lastStatus
        )
        NavHub.updateWaze(
            linkActive = WazeModRelayService.linkActive,
            navigating = WazeModRelayService.isWazeNavigatingActive(),
            needsConsent = WazeModRelayService.needsConsent,
            status = WazeModRelayService.lastStatus
        )
    }

    private fun pushConfig() {
        messenger.sendConfig(CompanionSettings.configJson(this).toString())
    }

    private fun currentStrings() = uiStringsFor(CompanionSettings.lang(this))

    private fun postSnackbar(message: String) {
        snackbarEvents.tryEmit(message)
    }

    companion object {
        private const val TAB_DASHBOARD = 0
        private const val TAB_SETTINGS = 1
        private const val TAB_DIAGNOSTICS = 2
        private const val SPEED_REFRESH_INTERVAL_MS = 1_000L
    }
}
