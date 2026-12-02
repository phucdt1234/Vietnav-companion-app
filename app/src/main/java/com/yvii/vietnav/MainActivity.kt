package com.yvii.vietnav

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.view.Gravity
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import com.yvii.vietnav.notification.NavigationNotificationListener
import com.yvii.vietnav.wazemod.WazeModClient
import com.yvii.vietnav.wazemod.WazeModRelayService
import com.yvii.vietnav.xms.XmsWearableMessenger

class MainActivity : Activity() {
    private lateinit var messenger: XmsWearableMessenger
    private lateinit var statusChip: TextView
    private lateinit var statusDetail: TextView
    private lateinit var speedDetail: TextView
    private lateinit var navSourceStatus: TextView
    private lateinit var navAutoButton: Button
    private lateinit var navWazeButton: Button
    private lateinit var navGmapsButton: Button
    private lateinit var wazeConsent: Button
    private lateinit var notifAccessQuick: Button
    private lateinit var tabMainButton: Button
    private lateinit var tabTestButton: Button
    private lateinit var contentMain: ScrollView
    private lateinit var contentTest: ScrollView
    private val settingLabelViews = HashMap<String, TextView>()
    private val settingValueViews = HashMap<String, TextView>()
    private val uiHandler = Handler(Looper.getMainLooper())
    private var currentTab = TAB_MAIN
    private var renderedLang = ""
    private var pendingNavSource: String? = null

    private val wazeStatusListener: (String) -> Unit = {
        runOnUiThread { updateNavSourceUi() }
    }

    private val gmapsStatusListener: (String) -> Unit = {
        runOnUiThread {
            updateNavSourceUi()
            refreshSettingRows()
        }
    }

    private val speedTicker = object : Runnable {
        override fun run() {
            updateSpeedText()
            uiHandler.postDelayed(this, SPEED_REFRESH_INTERVAL_MS)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 100)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            requestPermissions(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                ),
                101
            )
        }

        messenger = XmsWearableMessenger(this) { message ->
            runOnUiThread {
                updateConnectionState(message)
            }
        }
        messenger.onConfigChanged = {
            runOnUiThread {
                if (CompanionSettings.lang(this) != renderedLang) {
                    buildUi()
                } else {
                    refreshSettingRows()
                    updateNavSourceUi()
                }
            }
        }

        buildUi()
        updateConnectionState("starting")
        VietNavForegroundService.start(this)
        messenger.ensureConnectedIfNeeded()
        SpeedProvider.start(this)
        updateSpeedText()
        uiHandler.post(speedTicker)
    }

    private fun s(key: String): String {
        val vi = CompanionSettings.lang(this) == CompanionSettings.LANG_VI
        return if (vi) STR_VI[key] ?: key else STR_EN[key] ?: key
    }

    private fun buildUi() {
        renderedLang = CompanionSettings.lang(this)
        settingLabelViews.clear()
        settingValueViews.clear()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(18), dp(20), dp(24))
            setBackgroundColor(COLOR_BACKGROUND)
        }

        root.addView(TextView(this).apply {
            text = "VietNav Companion v1.0.25"
            textSize = 30f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(COLOR_ON_BACKGROUND)
        })
        root.addView(buildTabBar())

        val mainScroll = ScrollView(this).apply { setBackgroundColor(COLOR_BACKGROUND) }
        val mainColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        mainColumn.addView(statusCard())
        mainColumn.addView(navSourceCard())
        mainColumn.addView(settingsCard())
        mainScroll.addView(mainColumn)
        contentMain = mainScroll

        val testScroll = ScrollView(this).apply {
            setBackgroundColor(COLOR_BACKGROUND)
            visibility = View.GONE
        }
        val testColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        testColumn.addView(testConnectionCard())
        testColumn.addView(diagnosticsCard())
        testScroll.addView(testColumn)
        contentTest = testScroll

        root.addView(contentMain, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
        ))
        root.addView(contentTest, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
        ))

        setContentView(root)
        applyTab(currentTab)
        refreshSettingRows()
        updateNavSourceUi()
    }

    private fun buildTabBar(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = matchWrap().apply { topMargin = dp(10); bottomMargin = dp(6) }
            tabMainButton = tabButton(s("tabMain")) { applyTab(TAB_MAIN) }
            addView(tabMainButton, LinearLayout.LayoutParams(0, dp(46), 1f))
            tabTestButton = tabButton(s("tabTest")) { applyTab(TAB_TEST) }
            val params = LinearLayout.LayoutParams(0, dp(46), 1f)
            params.leftMargin = dp(10)
            addView(tabTestButton, params)
        }
    }

    private fun applyTab(tab: Int) {
        currentTab = tab
        contentMain.visibility = if (tab == TAB_MAIN) View.VISIBLE else View.GONE
        contentTest.visibility = if (tab == TAB_TEST) View.VISIBLE else View.GONE
        val activeBg = COLOR_PRIMARY
        val idleBg = COLOR_PRIMARY_CONTAINER
        tabMainButton.background = rounded(if (tab == TAB_MAIN) activeBg else idleBg, dp(22).toFloat())
        tabMainButton.setTextColor(if (tab == TAB_MAIN) Color.WHITE else COLOR_PRIMARY)
        tabTestButton.background = rounded(if (tab == TAB_TEST) activeBg else idleBg, dp(22).toFloat())
        tabTestButton.setTextColor(if (tab == TAB_TEST) Color.WHITE else COLOR_PRIMARY)
    }

    private fun tabButton(text: String, onClick: () -> Unit): Button {
        return Button(this).apply {
            this.text = text
            textSize = 14f
            minimumHeight = dp(46)
            background = rounded(COLOR_PRIMARY_CONTAINER, dp(22).toFloat())
            setOnClickListener { onClick() }
        }
    }

    private fun statusCard(): View {
        return card().apply {
            addView(sectionLabel(s("connection")))
            statusChip = TextView(this@MainActivity).apply {
                textSize = 13f
                typeface = Typeface.DEFAULT_BOLD
                setPadding(dp(12), dp(6), dp(12), dp(6))
            }
            addView(statusChip, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) })
            statusDetail = TextView(this@MainActivity).apply {
                textSize = 14f
                setTextColor(COLOR_ON_SURFACE_VARIANT)
                setPadding(0, dp(10), 0, 0)
            }
            addView(statusDetail)
            speedDetail = TextView(this@MainActivity).apply {
                textSize = 13f
                setTextColor(COLOR_ON_SURFACE_VARIANT)
                setPadding(0, dp(6), 0, 0)
            }
            addView(speedDetail)
        }
    }

    private fun navSourceCard(): View {
        return card().apply {
            addView(sectionLabel(s("navSourceTitle")))
            addView(body(s("navSourceDesc")))

            val row = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = matchWrap().apply { topMargin = dp(10) }
            }
            navAutoButton = navSegmentButton(s("navAuto")) {
                onSelectNavSource(CompanionSettings.NAV_SOURCE_AUTO)
            }
            navWazeButton = navSegmentButton(s("navWaze")) {
                onSelectNavSource(CompanionSettings.NAV_SOURCE_WAZE)
            }
            navGmapsButton = navSegmentButton(s("navGmaps")) {
                onSelectNavSource(CompanionSettings.NAV_SOURCE_GMAPS)
            }
            row.addView(navAutoButton, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(navWazeButton, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                leftMargin = dp(8)
            })
            row.addView(navGmapsButton, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                leftMargin = dp(8)
            })
            addView(row)

            navSourceStatus = TextView(this@MainActivity).apply {
                textSize = 13f
                setTextColor(COLOR_ON_SURFACE_VARIANT)
                setPadding(0, dp(10), 0, dp(2))
            }
            addView(navSourceStatus)

            wazeConsent = tonalButton(s("wazeConsent")) { requestWazeConsent() }
            wazeConsent.visibility = View.GONE
            addView(wazeConsent, spaced())

            notifAccessQuick = tonalButton(s("notifAccess")) {
                startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            }
            notifAccessQuick.visibility = View.GONE
            addView(notifAccessQuick, spaced())
        }
    }

    private fun navSegmentButton(label: String, onClick: () -> Unit): Button {
        return Button(this).apply {
            text = label
            textSize = 13f
            isAllCaps = false
            minimumHeight = dp(46)
            setPadding(dp(6), dp(8), dp(6), dp(8))
            setOnClickListener { onClick() }
        }
    }

    private fun settingsCard(): View {
        val card = card().apply { addView(sectionLabel(s("settingsTitle"))) }

        val groups = listOf(
            s("groupSpeedo") to listOf(
                SettingRow("speedSource"),
                SettingRow("speedo"),
                SettingRow("speedoStyle"),
                SettingRow("showLimit"),
                SettingRow("camLayout"),
                SettingRow("camAlert")
            ),
            s("groupHaptic") to listOf(
                SettingRow("vibrationIntensity"),
                SettingRow("vibrationPattern")
            ),
            s("groupSync") to listOf(
                SettingRow("refreshMode"),
                SettingRow("speedMode"),
                SettingRow("gpsProfile"),
                SettingRow("speedProvider"),
                SettingRow("autoExitMinutes")
            ),
            s("groupLang") to listOf(
                SettingRow("lang")
            )
        )

        groups.forEach { (groupLabel, rows) ->
            addViewTo(card, TextView(this).apply {
                text = groupLabel
                textSize = 12f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(COLOR_PRIMARY)
                layoutParams = matchWrap().apply { topMargin = dp(12) }
            })
            rows.forEach { row ->
                val rowView = settingRowView(row)
                addViewTo(card, rowView, spaced().apply { topMargin = dp(6) })
            }
        }
        return card
    }

    private fun settingRowView(row: SettingRow): View {
        val labelView = TextView(this).apply {
            text = rowLabel(row.key)
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(COLOR_ON_SURFACE)
        }
        val valueView = TextView(this).apply {
            text = settingValue(row.key)
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(COLOR_PRIMARY)
            setPadding(dp(12), dp(6), dp(12), dp(6))
            background = rounded(COLOR_ROW_PILL, dp(14).toFloat())
        }
        settingLabelViews[row.key] = labelView
        settingValueViews[row.key] = valueView

        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(52)
            setPadding(dp(14), dp(10), dp(14), dp(10))
            background = rounded(COLOR_ROW_BG, dp(16).toFloat())
            isClickable = true
            isFocusable = true
            addView(labelView, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                rightMargin = dp(8)
            })
            addView(valueView, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ))
            setOnClickListener { onSettingRow(row) }
        }
    }

    private fun refreshSettingRows() {
        settingLabelViews.forEach { (key, view) ->
            view.text = rowLabel(key)
        }
        settingValueViews.forEach { (key, view) ->
            view.text = settingValue(key)
        }
    }

    private fun rowLabel(key: String): String {
        return when (key) {
            "speedSource" -> s("rowSpeedSource")
            "speedo" -> s("rowSpeedo")
            "speedoStyle" -> s("rowStyle")
            "showLimit" -> s("rowLimit")
            "camLayout" -> s("rowCamLayout")
            "camAlert" -> s("rowCamera")
            "vibrationIntensity" -> s("rowStrength")
            "vibrationPattern" -> s("rowPattern")
            "refreshMode" -> s("rowRefresh")
            "speedMode" -> s("rowSpeedMode")
            "gpsProfile" -> s("rowGpsFilter")
            "speedProvider" -> s("rowGpsProvider")
            "autoExitMinutes" -> s("rowAutoExit")
            else -> s("rowLang")
        }
    }

    private fun settingValue(key: String): String {
        return when (key) {
            "speedSource" -> {
                val eff = CompanionSettings.effectiveSpeedSource(this)
                val pref = CompanionSettings.speedSource(this)
                if (eff == CompanionSettings.SPEED_SOURCE_GPS && pref == CompanionSettings.SPEED_SOURCE_WAZE) {
                    "GPS (Maps)"
                } else if (pref == CompanionSettings.SPEED_SOURCE_GPS) {
                    "GPS"
                } else {
                    "Waze"
                }
            }
            "speedo" -> onOff(CompanionSettings.speedoEnabled(this))
            "speedoStyle" -> {
                val vi = CompanionSettings.lang(this) == CompanionSettings.LANG_VI
                if (CompanionSettings.speedoStyle(this) == CompanionSettings.SPEEDO_TICK) {
                    if (vi) "Vạch" else "Tick"
                } else {
                    if (vi) "Mượt" else "Smooth"
                }
            }
            "showLimit" -> onOff(CompanionSettings.showLimit(this))
            "camLayout" -> camLayoutLabel(CompanionSettings.camLayout(this))
            "camAlert" -> onOff(CompanionSettings.camAlert(this))
            "vibrationIntensity" -> CompanionSettings.vibrationIntensity(this)
            "vibrationPattern" -> CompanionSettings.vibrationPattern(this)
            "refreshMode" -> CompanionSettings.refreshMode(this)
            "speedMode" -> CompanionSettings.speedMode(this)
            "gpsProfile" -> CompanionSettings.gpsProfile(this)
            "speedProvider" -> CompanionSettings.speedProvider(this)
            "autoExitMinutes" -> {
                val minutes = CompanionSettings.autoExitMinutes(this)
                if (minutes == 0) s("off") else "${minutes}m"
            }
            else -> if (CompanionSettings.lang(this) == CompanionSettings.LANG_VI) "Tiếng Việt" else "English"
        }
    }

    private fun onOff(enabled: Boolean): String {
        return if (enabled) s("on") else s("off")
    }

    private fun camLayoutLabel(value: String): String {
        val vi = CompanionSettings.lang(this) == CompanionSettings.LANG_VI
        return when (value) {
            CompanionSettings.CAM_TOP -> if (vi) "Trên gauge" else "Top"
            CompanionSettings.CAM_HINT -> if (vi) "Dòng nguồn" else "Hint"
            else -> if (vi) "Bên phải" else "Side"
        }
    }

    private fun onSettingRow(row: SettingRow) {
        when (row.key) {
            "speedSource" -> CompanionSettings.toggleSpeedSource(this)
            "speedo" -> CompanionSettings.setSpeedoEnabled(this, !CompanionSettings.speedoEnabled(this))
            "speedoStyle" -> CompanionSettings.setSpeedoStyle(
                this,
                if (CompanionSettings.speedoStyle(this) == CompanionSettings.SPEEDO_SMOOTH) {
                    CompanionSettings.SPEEDO_TICK
                } else {
                    CompanionSettings.SPEEDO_SMOOTH
                }
            )
            "showLimit" -> CompanionSettings.setShowLimit(this, !CompanionSettings.showLimit(this))
            "camLayout" -> CompanionSettings.setCamLayout(
                this,
                when (CompanionSettings.camLayout(this)) {
                    CompanionSettings.CAM_SIDE -> CompanionSettings.CAM_TOP
                    CompanionSettings.CAM_TOP -> CompanionSettings.CAM_HINT
                    else -> CompanionSettings.CAM_SIDE
                }
            )
            "camAlert" -> CompanionSettings.setCamAlert(this, !CompanionSettings.camAlert(this))
            "vibrationIntensity" -> CompanionSettings.setVibrationIntensity(
                this,
                nextIn(listOf("strong", "medium", "light"), CompanionSettings.vibrationIntensity(this))
            )
            "vibrationPattern" -> CompanionSettings.setVibrationPattern(
                this,
                nextIn(listOf("smart", "long", "double", "off"), CompanionSettings.vibrationPattern(this))
            )
            "refreshMode" -> CompanionSettings.setRefreshMode(
                this,
                if (CompanionSettings.refreshMode(this) == CompanionSettings.REFRESH_REALTIME) {
                    CompanionSettings.REFRESH_CHANGES
                } else {
                    CompanionSettings.REFRESH_REALTIME
                }
            )
            "speedMode" -> CompanionSettings.setSpeedMode(
                this,
                if (CompanionSettings.speedMode(this) == "distance") "gps" else "distance"
            )
            "gpsProfile" -> CompanionSettings.setGpsProfile(
                this,
                nextIn(
                    listOf("smooth", "balanced", "responsive", "realtime"),
                    CompanionSettings.gpsProfile(this)
                )
            )
            "speedProvider" -> CompanionSettings.setSpeedProvider(
                this,
                if (CompanionSettings.speedProvider(this) == CompanionSettings.SPEED_PROVIDER_FUSED) {
                    CompanionSettings.SPEED_PROVIDER_LOCATION_MANAGER
                } else {
                    CompanionSettings.SPEED_PROVIDER_FUSED
                }
            )
            "autoExitMinutes" -> CompanionSettings.setAutoExitMinutes(
                this,
                nextIn(listOf(0, 5, 10, 20), CompanionSettings.autoExitMinutes(this))
            )
            "lang" -> {
                CompanionSettings.setLang(
                    this,
                    if (CompanionSettings.lang(this) == CompanionSettings.LANG_EN) {
                        CompanionSettings.LANG_VI
                    } else {
                        CompanionSettings.LANG_EN
                    }
                )
                pushConfig()
                buildUi()
                applyTab(currentTab)
                return
            }
        }
        if (row.key == "gpsProfile" || row.key == "speedProvider") {
            SpeedProvider.configure(this)
        }
        SpeedProvider.syncSpeedSource(this)
        pushConfig()
        refreshSettingRows()
    }

    private fun pushConfig() {
        messenger.sendConfig(CompanionSettings.configJson(this).toString())
    }

    private fun nextIn(options: List<String>, current: String): String {
        val index = options.indexOf(current)
        return options[(index + 1) % options.size]
    }

    private fun nextIn(options: List<Int>, current: Int): Int {
        val index = options.indexOf(current)
        return options[(index + 1) % options.size]
    }

    private fun diagnosticsCard(): View {
        return card().apply {
            addView(sectionLabel(s("diagnostics")))
            addView(tonalButton(s("openMiFitness")) { messenger.openMiFitness() })
            addView(tonalButton(s("diagnose")) { messenger.diagnose() }, spaced())
            addView(tonalButton(s("refreshNodes")) { messenger.refreshNodes() }, spaced())
            addView(tonalButton(s("launchBand")) { messenger.launchWearApp() }, spaced())
            addView(tonalButton(s("checkRpk")) { messenger.checkInstallState() }, spaced())
            addView(tonalButton(s("notifAccess")) {
                startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            }, spaced())
            addView(tonalButton(s("authorize")) { messenger.requestWearablePermission() }, spaced())
        }
    }

    private fun testConnectionCard(): View {
        val testPayloads = listOf(
            "Left" to "LEFT|100m|Left road|10:18|35",
            "Right" to "RIGHT|100m|Right road|10:18|35",
            "Slight left" to "SLIGHT_LEFT|80m|Slight left|10:18|28",
            "Slight right" to "SLIGHT_RIGHT|80m|Slight right|10:18|28",
            "Sharp left" to "SHARP_LEFT|50m|Sharp left|10:18|20",
            "Sharp right" to "SHARP_RIGHT|50m|Sharp right|10:18|20",
            "Keep left" to "KEEP_LEFT|180m|Keep left|10:18|38",
            "Keep right" to "KEEP_RIGHT|180m|Keep right|10:18|38",
            "Straight" to "STRAIGHT|300m|Continue|10:18|42",
            "Unknown" to "UNKNOWN|300m|Unknown turn|10:18|42",
            "U-turn left" to "UTURN_LEFT|40m|U-turn left|10:18|15",
            "U-turn right" to "UTURN_RIGHT|40m|U-turn right|10:18|15",
            "Merge" to "MERGE|500m|Merge right|10:18|55",
            "Ramp left" to "RAMP_LEFT|300m|Ramp left|10:18|50",
            "Ramp right" to "RAMP_RIGHT|300m|Ramp right|10:18|50",
            "Fork left" to "FORK_LEFT|250m|Fork left|10:18|45",
            "Fork right" to "FORK_RIGHT|250m|Fork right|10:18|45",
            "Roundabout" to "ROUNDABOUT|120m|Roundabout|10:18|25",
            "Roundabout exit 2" to "ROUNDABOUT_EXIT_2|120m|Exit 2|10:18|25",
            "Arrive" to "ARRIVE|--|Destination|10:18|0",
            "Waze + limit + cam" to "{\"dir\":\"LEFT\",\"dist\":\"350m\",\"street\":\"Nguyễn Văn Linh\",\"app\":\"Waze\",\"eta\":\"14:30\",\"speed\":\"42\",\"limit\":\"60\",\"cam\":\"speed:450\"}",
            "Roundabout + limit + cam" to "{\"dir\":\"ROUNDABOUT_EXIT_2\",\"dist\":\"150m\",\"street\":\"Đường Nguyễn Văn Linh\",\"app\":\"Waze\",\"eta\":\"14:30\",\"speed\":\"45\",\"limit\":\"60\",\"cam\":\"speed:350\"}",
            "Waze + roadwork" to "{\"dir\":\"STRAIGHT\",\"dist\":\"300m\",\"street\":\"Xa lộ Hà Nội\",\"app\":\"Waze\",\"eta\":\"14:30\",\"speed\":\"48\",\"limit\":\"60\",\"cam\":\"work:300\"}",
            "Waze + pothole" to "{\"dir\":\"RIGHT\",\"dist\":\"120m\",\"street\":\"Nguyễn Hữu Thọ\",\"app\":\"Waze\",\"eta\":\"14:32\",\"speed\":\"35\",\"limit\":\"50\",\"cam\":\"hole:120\"}",
            "Waze + accident" to "{\"dir\":\"KEEP_LEFT\",\"dist\":\"250m\",\"street\":\"Võ Văn Kiệt\",\"app\":\"Waze\",\"eta\":\"14:35\",\"speed\":\"40\",\"limit\":\"60\",\"cam\":\"crash:250\"}",
            "Waze + traffic jam" to "{\"dir\":\"STRAIGHT\",\"dist\":\"400m\",\"street\":\"Cách Mạng Tháng 8\",\"app\":\"Waze\",\"eta\":\"14:40\",\"speed\":\"18\",\"limit\":\"50\",\"cam\":\"jam:400\"}",
            "Waze free-roam + limit + cam" to "{\"dir\":\"STRAIGHT\",\"dist\":\"--\",\"app\":\"Waze\",\"eta\":\"--:--\",\"speed\":\"48\",\"limit\":\"60\",\"cam\":\"speed:350\",\"street\":\"Nguyễn Văn Linh\"}",
            "Google Maps VN turn" to "{\"dir\":\"ROUNDABOUT_EXIT_2\",\"dist\":\"200m\",\"app\":\"Google Maps\",\"eta\":\"14:35\",\"speed\":\"38\",\"street\":\"Vòng xoay Dân Chủ\"}"
        )
        var selectedPayload = testPayloads.first().second

        return card().apply {
            addView(sectionLabel(s("testTitle")))
            addView(body(s("testDesc")))
            addView(Spinner(this@MainActivity).apply {
                adapter = ArrayAdapter(
                    this@MainActivity,
                    android.R.layout.simple_spinner_dropdown_item,
                    testPayloads.map { it.first }
                )
                onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                    override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                        selectedPayload = testPayloads[position].second
                    }

                    override fun onNothingSelected(parent: AdapterView<*>?) = Unit
                }
            }, matchWrap().apply { topMargin = dp(12) })
            addView(primaryButton(s("testSend")) {
                messenger.sendNavigation(selectedPayload)
            }, matchWrap().apply { topMargin = dp(12) })
            addView(tonalButton(s("testLaunchSend")) {
                messenger.launchWearApp()
                messenger.sendNavigation(selectedPayload)
            }, matchWrap().apply { topMargin = dp(8) })
        }
    }

    private fun onSelectNavSource(source: String) {
        if (source == CompanionSettings.NAV_SOURCE_WAZE && !NavSourceController.isWazeInstalled(this)) {
            navSourceStatus.text = s("wazeMissing")
            return
        }
        val needsWazeService = source != CompanionSettings.NAV_SOURCE_GMAPS && NavSourceController.isWazeInstalled(this)
        if (needsWazeService &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
        ) {
            pendingNavSource = source
            requestPermissions(arrayOf(Manifest.permission.BLUETOOTH_CONNECT), REQUEST_BLUETOOTH)
            return
        }
        if (source != CompanionSettings.NAV_SOURCE_WAZE) {
            requestNotificationListenerRebind()
        }
        NavSourceController.applyNavSource(this, source, startWazeIfInstalled = true)
        pushConfig()
        updateNavSourceUi()
        refreshSettingRows()
        updateSpeedText()
    }

    private fun requestWazeConsent() {
        try {
            val intent = Intent(WazeModClient.REQUEST_ACCESS_ACTION)
                .setPackage(WazeModClient.WAZE_PACKAGE)
            @Suppress("DEPRECATION")
            startActivityForResult(intent, REQUEST_WAZE_CONSENT)
        } catch (_: ActivityNotFoundException) {
            navSourceStatus.text = s("wazeConsentFail")
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_BLUETOOTH) {
            val chosen = pendingNavSource ?: CompanionSettings.NAV_SOURCE_AUTO
            pendingNavSource = null
            if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
                NavSourceController.applyNavSource(this, chosen, startWazeIfInstalled = true)
                pushConfig()
                updateNavSourceUi()
                refreshSettingRows()
                updateSpeedText()
            } else {
                navSourceStatus.text = s("btDenied")
            }
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_WAZE_CONSENT && resultCode == RESULT_OK) {
            navSourceStatus.text = s("wazeConsentOk")
            NavSourceController.syncServices(this, startWazeIfInstalled = true)
            updateNavSourceUi()
        }
    }

    override fun onResume() {
        super.onResume()
        WazeModRelayService.addStatusListener(wazeStatusListener)
        NavigationNotificationListener.addStatusListener(gmapsStatusListener)
        requestNotificationListenerRebind()
        VietNavForegroundService.start(this)
        NavSourceController.syncServices(this, startWazeIfInstalled = true)
        messenger.ensureConnectedIfNeeded()
        SpeedProvider.syncSpeedSource(this)
        refreshSettingRows()
        updateNavSourceUi()
    }

    override fun onPause() {
        super.onPause()
        WazeModRelayService.removeStatusListener(wazeStatusListener)
        NavigationNotificationListener.removeStatusListener(gmapsStatusListener)
    }

    override fun onDestroy() {
        super.onDestroy()
        uiHandler.removeCallbacks(speedTicker)
        WazeModRelayService.removeStatusListener(wazeStatusListener)
        NavigationNotificationListener.removeStatusListener(gmapsStatusListener)
    }

    private fun requestNotificationListenerRebind() {
        if (!isNotificationListenerEnabled()) {
            updateConnectionState(s("notifDisabled"))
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
        return enabled.split(':').any { item ->
            item.equals(ComponentName(this, NavigationNotificationListener::class.java).flattenToString(), true)
        }
    }

    private fun updateConnectionState(message: String) {
        if (!::statusChip.isInitialized) return
        val connected = isConnectedMessage(message)
        statusChip.text = if (connected) s("connected") else s("disconnected")
        statusChip.setTextColor(if (connected) COLOR_CONNECTED_TEXT else COLOR_DISCONNECTED_TEXT)
        statusChip.background = rounded(
            if (connected) COLOR_CONNECTED_BG else COLOR_DISCONNECTED_BG,
            dp(10).toFloat()
        )
        statusDetail.text = message
    }

    private fun isConnectedMessage(message: String): Boolean {
        val text = message.lowercase()
        return text.startsWith("connected:") ||
            text.startsWith("handshake ok") ||
            text.startsWith("launch ok") ||
            text.startsWith("sent:") ||
            text.startsWith("permission already granted") ||
            text.startsWith("permission result") ||
            text.startsWith("config ok")
    }

    private fun updateSpeedText() {
        if (!::speedDetail.isInitialized) return
        speedDetail.text = SpeedProvider.statusText(this)
    }

    private fun updateNavSourceUi() {
        if (!::navAutoButton.isInitialized) return
        val mode = CompanionSettings.navSource(this)
        styleSegment(navAutoButton, mode == CompanionSettings.NAV_SOURCE_AUTO)
        styleSegment(navWazeButton, mode == CompanionSettings.NAV_SOURCE_WAZE)
        styleSegment(navGmapsButton, mode == CompanionSettings.NAV_SOURCE_GMAPS)

        val wazeInstalled = NavSourceController.isWazeInstalled(this)
        val notifPerm = isNotificationListenerEnabled()
        val listenerBound = NavigationNotificationListener.listenerConnected
        val needsConsent = mode != CompanionSettings.NAV_SOURCE_GMAPS && WazeModRelayService.needsConsent
        wazeConsent.visibility = if (needsConsent) View.VISIBLE else View.GONE

        val needNotifAction = mode != CompanionSettings.NAV_SOURCE_WAZE && (!notifPerm || !listenerBound)
        notifAccessQuick.visibility = if (needNotifAction) View.VISIBLE else View.GONE
        if (needNotifAction) {
            notifAccessQuick.text = if (!notifPerm) s("notifAccess") else s("notifRebindBtn")
        }

        val cleanMapsStatus = NavigationNotificationListener.lastStatus
            .takeIf { it != NavigationNotificationListener.STATUS_HIDDEN_WAZE }
            .orEmpty()

        navSourceStatus.text = when (mode) {
            CompanionSettings.NAV_SOURCE_GMAPS -> when {
                !notifPerm -> s("navStatusGmapsNoPerm")
                !listenerBound -> s("navStatusGmapsUnbound")
                cleanMapsStatus.isNotBlank() -> "$cleanMapsStatus (${s("navGpsSpeedForced")})"
                else -> s("navStatusGmapsReady")
            }
            CompanionSettings.NAV_SOURCE_WAZE -> when {
                !wazeInstalled -> s("wazeMissing")
                needsConsent -> s("navStatusWazeConsent")
                WazeModRelayService.lastStatus.isNotBlank() -> WazeModRelayService.lastStatus
                else -> s("navStatusWazeReady")
            }
            else -> {
                val wazeLine = when {
                    !wazeInstalled -> s("navAutoWazeMissing")
                    needsConsent -> s("navStatusWazeConsent")
                    WazeModRelayService.lastStatus.isNotBlank() -> WazeModRelayService.lastStatus
                    else -> s("navStatusAutoWazeWait")
                }
                val mapsLine = when {
                    !notifPerm -> s("navStatusGmapsNoPerm")
                    !listenerBound -> s("navStatusGmapsUnbound")
                    cleanMapsStatus.isNotBlank() -> cleanMapsStatus
                    else -> s("navStatusAutoGmapsWait")
                }
                "$wazeLine\n$mapsLine"
            }
        }
    }

    private fun styleSegment(button: Button, active: Boolean) {
        button.background = rounded(
            if (active) COLOR_PRIMARY else COLOR_PRIMARY_CONTAINER,
            dp(16).toFloat()
        )
        button.setTextColor(if (active) Color.WHITE else COLOR_PRIMARY)
        button.typeface = if (active) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
    }

    private fun sectionLabel(text: String): TextView {
        return TextView(this).apply {
            this.text = text
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(COLOR_ON_SURFACE)
        }
    }

    private fun body(text: String): TextView {
        return TextView(this).apply {
            this.text = text
            textSize = 14f
            setTextColor(COLOR_ON_SURFACE_VARIANT)
            setPadding(0, dp(2), 0, dp(2))
        }
    }

    private fun card(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(16), dp(18), dp(16))
            background = rounded(COLOR_SURFACE, dp(24).toFloat())
            elevation = dp(1).toFloat()
            layoutParams = matchWrap().apply {
                topMargin = dp(16)
            }
        }
    }

    private fun addViewTo(parent: LinearLayout, view: View) {
        parent.addView(view)
    }

    private fun addViewTo(parent: LinearLayout, view: View, params: LinearLayout.LayoutParams) {
        parent.addView(view, params)
    }

    private fun primaryButton(text: String, onClick: () -> Unit): Button {
        return Button(this).apply {
            this.text = text
            textSize = 14f
            minimumHeight = dp(46)
            setTextColor(Color.WHITE)
            background = rounded(COLOR_PRIMARY, dp(22).toFloat())
            setPadding(dp(12), dp(10), dp(12), dp(10))
            setOnClickListener { onClick() }
        }
    }

    private fun tonalButton(text: String, onClick: () -> Unit): Button {
        return Button(this).apply {
            this.text = text
            textSize = 14f
            minimumHeight = dp(46)
            setTextColor(COLOR_PRIMARY)
            background = rounded(COLOR_PRIMARY_CONTAINER, dp(22).toFloat())
            setPadding(dp(12), dp(10), dp(12), dp(10))
            setOnClickListener { onClick() }
        }
    }

    private fun rounded(color: Int, radius: Float): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(color)
            cornerRadius = radius
        }
    }

    private fun matchWrap(): LinearLayout.LayoutParams {
        return LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
    }

    private fun spaced(): LinearLayout.LayoutParams {
        return matchWrap().apply {
            topMargin = dp(8)
        }
    }

    private fun dp(value: Int): Int {
        return (value * resources.displayMetrics.density).toInt()
    }

    private data class SettingRow(val key: String)

    companion object {
        private const val TAB_MAIN = 0
        private const val TAB_TEST = 1
        private const val REQUEST_BLUETOOTH = 103
        private const val REQUEST_WAZE_CONSENT = 104
        private const val SPEED_REFRESH_INTERVAL_MS = 1_000L
        private const val COLOR_BACKGROUND = 0xFFFFFBFE.toInt()
        private const val COLOR_SURFACE = 0xFFFFFFFF.toInt()
        private const val COLOR_ON_BACKGROUND = 0xFF1C1B1F.toInt()
        private const val COLOR_ON_SURFACE = 0xFF1C1B1F.toInt()
        private const val COLOR_ON_SURFACE_VARIANT = 0xFF5F5B66.toInt()
        private const val COLOR_PRIMARY = 0xFF6750A4.toInt()
        private const val COLOR_PRIMARY_CONTAINER = 0xFFEADDFF.toInt()
        private const val COLOR_ROW_BG = 0xFFF1ECFA.toInt()
        private const val COLOR_ROW_PILL = 0xFFE2D6FA.toInt()
        private const val COLOR_CONNECTED_BG = 0xFFD7F8DE.toInt()
        private const val COLOR_CONNECTED_TEXT = 0xFF0B5D20.toInt()
        private const val COLOR_DISCONNECTED_BG = 0xFFFFDAD6.toInt()
        private const val COLOR_DISCONNECTED_TEXT = 0xFFBA1A1A.toInt()

        private val STR_EN = mapOf(
            "tabMain" to "Main",
            "tabTest" to "Test band",
            "connection" to "Connection",
            "settingsTitle" to "Synced settings",
            "groupSpeedo" to "WAZE MOD · SPEEDO",
            "groupHaptic" to "HAPTIC",
            "groupSync" to "SYNC",
            "groupLang" to "LANGUAGE",
            "rowSpeedSource" to "Speed source",
            "rowSpeedo" to "Show speedo",
            "rowStyle" to "Speedo style",
            "rowLimit" to "Show limit",
            "rowCamLayout" to "Alert layout",
            "rowCamera" to "Road alerts",
            "rowStrength" to "Strength",
            "rowPattern" to "Pattern",
            "rowRefresh" to "Refresh",
            "rowSpeedMode" to "Speed",
            "rowGpsFilter" to "GPS filter",
            "rowGpsProvider" to "GPS provider",
            "rowAutoExit" to "Auto exit",
            "rowLang" to "Language",
            "on" to "ON",
            "off" to "off",
            "navSourceTitle" to "Navigation source",
            "navSourceDesc" to "Switch instantly between Waze Mod, Google Maps, or automatic priority.",
            "navAuto" to "Auto",
            "navWaze" to "Waze Mod",
            "navGmaps" to "Google Maps",
            "navStatusGmapsNoPerm" to "Google Maps: notification access is off. Tap the button below to enable.",
            "navStatusGmapsUnbound" to "Google Maps: notification listener is not bound yet after app update. Tap below to toggle VietNav off and back on.",
            "notifRebindBtn" to "Toggle notification access",
            "navStatusGmapsReady" to "Google Maps: ready, waiting for turn-by-turn navigation (GPS speed active).",
            "navGpsSpeedForced" to "GPS speed",
            "navStatusWazeConsent" to "Waze Mod: access permission needed in Waze Mod.",
            "navStatusWazeReady" to "Waze Mod: ready for live nav and free-roam road alerts.",
            "navAutoWazeMissing" to "Waze Mod: not installed",
            "navStatusAutoWazeWait" to "Waze Mod: ready",
            "navStatusAutoGmapsWait" to "Google Maps: waiting for navigation",
            "wazeConsent" to "Allow access in Waze Mod",
            "wazeMissing" to "Waze (com.waze) not found, install Waze Mod first.",
            "wazeConsentFail" to "Could not open the Waze Mod consent screen.",
            "wazeConsentOk" to "Granted, reconnecting to Waze Mod…",
            "btDenied" to "Nearby-devices permission is needed for stable background relay.",
            "diagnostics" to "Diagnostics",
            "openMiFitness" to "Open Mi Fitness",
            "diagnose" to "Diagnose Xiaomi SDK",
            "refreshNodes" to "Refresh wearable nodes",
            "launchBand" to "Launch VietNav on band",
            "checkRpk" to "Check RPK install state",
            "notifAccess" to "Open notification access",
            "authorize" to "Authorize wearable",
            "notifDisabled" to "notification access disabled",
            "connected" to "CONNECTED",
            "disconnected" to "DISCONNECTED",
            "testTitle" to "Test connection",
            "testDesc" to "Send sample navigation payload to the band.",
            "testSend" to "Send test",
            "testLaunchSend" to "Launch app + send"
        )

        private val STR_VI = mapOf(
            "tabMain" to "Điều khiển",
            "tabTest" to "Test band",
            "connection" to "Kết nối",
            "settingsTitle" to "Cài đặt đồng bộ",
            "groupSpeedo" to "WAZE MOD · TỐC ĐỘ",
            "groupHaptic" to "RUNG",
            "groupSync" to "ĐỒNG BỘ",
            "groupLang" to "NGÔN NGỮ",
            "rowSpeedSource" to "Nguồn tốc độ",
            "rowSpeedo" to "Hiện tốc độ kế",
            "rowStyle" to "Kiểu tốc độ kế",
            "rowLimit" to "Hiện giới hạn",
            "rowCamLayout" to "Bố cục cảnh báo",
            "rowCamera" to "Cảnh báo đường",
            "rowStrength" to "Cường độ",
            "rowPattern" to "Kiểu rung",
            "rowRefresh" to "Làm mới",
            "rowSpeedMode" to "Tốc độ",
            "rowGpsFilter" to "Lọc GPS",
            "rowGpsProvider" to "Nguồn GPS",
            "rowAutoExit" to "Tự thoát",
            "rowLang" to "Ngôn ngữ",
            "on" to "BẬT",
            "off" to "tắt",
            "navSourceTitle" to "Nguồn dẫn đường",
            "navSourceDesc" to "Chuyển nhanh giữa Waze Mod, Google Maps hoặc tự động ưu tiên theo app đang dẫn đường.",
            "navAuto" to "Tự động",
            "navWaze" to "Waze Mod",
            "navGmaps" to "Google Maps",
            "navStatusGmapsNoPerm" to "Google Maps: chưa bật quyền đọc thông báo. Bấm nút bên dưới để cấp quyền.",
            "navStatusGmapsUnbound" to "Google Maps: dịch vụ đọc thông báo chưa gắn lại sau khi cập nhật app. Bấm nút bên dưới để Tắt rồi Bật lại VietNav.",
            "notifRebindBtn" to "Tắt rồi bật lại quyền thông báo",
            "navStatusGmapsReady" to "Google Maps: sẵn sàng, đang chờ chỉ đường (tự dùng tốc độ GPS).",
            "navGpsSpeedForced" to "tốc độ GPS",
            "navStatusWazeConsent" to "Waze Mod: cần cấp quyền chia sẻ dữ liệu trong Waze Mod.",
            "navStatusWazeReady" to "Waze Mod: sẵn sàng dẫn đường và cảnh báo lái tự do.",
            "navAutoWazeMissing" to "Waze Mod: chưa cài đặt",
            "navStatusAutoWazeWait" to "Waze Mod: sẵn sàng",
            "navStatusAutoGmapsWait" to "Google Maps: đang chờ chỉ đường",
            "wazeConsent" to "Cho phép truy cập trong Waze Mod",
            "wazeMissing" to "Không thấy Waze (com.waze), cài Waze Mod trước.",
            "wazeConsentFail" to "Không mở được màn hình cấp quyền của Waze Mod.",
            "wazeConsentOk" to "Đã cấp quyền, đang kết nối lại Waze Mod…",
            "btDenied" to "Cần quyền «Thiết bị lân cận» để chạy nền ổn định.",
            "diagnostics" to "Chẩn đoán",
            "openMiFitness" to "Mở Mi Fitness",
            "diagnose" to "Chẩn đoán Xiaomi SDK",
            "refreshNodes" to "Làm mới node wearable",
            "launchBand" to "Mở VietNav trên band",
            "checkRpk" to "Kiểm tra RPK đã cài",
            "notifAccess" to "Mở quyền notification",
            "authorize" to "Cấp quyền wearable",
            "notifDisabled" to "quyền notification đang tắt",
            "connected" to "ĐÃ KẾT NỐI",
            "disconnected" to "MẤT KẾT NỐI",
            "testTitle" to "Test kết nối",
            "testDesc" to "Gửi payload dẫn đường thử lên band.",
            "testSend" to "Gửi thử",
            "testLaunchSend" to "Mở app + gửi"
        )
    }
}
