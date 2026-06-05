package com.yvii.vietnav

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import com.yvii.vietnav.xms.XmsWearableMessenger

class MainActivity : Activity() {
    private lateinit var messenger: XmsWearableMessenger
    private lateinit var statusChip: TextView
    private lateinit var statusDetail: TextView
    private lateinit var refreshButton: Button
    private lateinit var moreSettings: LinearLayout
    private lateinit var moreButton: Button
    private var moreVisible = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 100)
        }

        messenger = XmsWearableMessenger(this) { message ->
            runOnUiThread {
                updateConnectionState(message)
            }
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(18), dp(20), dp(24))
            setBackgroundColor(COLOR_BACKGROUND)
        }
        val scroll = ScrollView(this).apply {
            setBackgroundColor(COLOR_BACKGROUND)
            addView(root)
        }

        root.addView(title("VietNav Companion"))
        root.addView(body("Turn-by-turn navigation bridge for Xiaomi Smart Band 10."))
        root.addView(statusCard())
        root.addView(testConnectionCard())
        root.addView(moreSettingsToggle())
        root.addView(moreSettingsCard())

        setContentView(scroll)
        updateConnectionState("starting")
        messenger.refreshNodes()
    }

    private fun statusCard(): View {
        return card().apply {
            addView(sectionLabel("Connection"))
            statusChip = TextView(this@MainActivity).apply {
                textSize = 13f
                typeface = Typeface.DEFAULT_BOLD
                setPadding(dp(12), dp(6), dp(12), dp(6))
            }
            addView(statusChip, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(8)
            })
            statusDetail = TextView(this@MainActivity).apply {
                textSize = 14f
                setTextColor(COLOR_ON_SURFACE_VARIANT)
                setPadding(0, dp(10), 0, 0)
            }
            addView(statusDetail)
        }
    }

    private fun testConnectionCard(): View {
        val testPayloads = listOf(
            "Left" to "LEFT|100m|Left road|10:18",
            "Right" to "RIGHT|100m|Right road|10:18",
            "Straight" to "STRAIGHT|300m|Continue|10:18",
            "Slight left" to "SLIGHT_LEFT|80m|Slight left|10:18",
            "Slight right" to "SLIGHT_RIGHT|80m|Slight right|10:18",
            "Sharp left" to "SHARP_LEFT|50m|Sharp left|10:18",
            "Sharp right" to "SHARP_RIGHT|50m|Sharp right|10:18",
            "U-turn left" to "UTURN_LEFT|40m|U-turn left|10:18",
            "U-turn right" to "UTURN_RIGHT|40m|U-turn right|10:18",
            "Merge" to "MERGE|500m|Merge lane|10:18",
            "Ramp left" to "RAMP_LEFT|300m|Ramp left|10:18",
            "Ramp right" to "RAMP_RIGHT|300m|Ramp right|10:18",
            "Fork left" to "FORK_LEFT|250m|Fork left|10:18",
            "Fork right" to "FORK_RIGHT|250m|Fork right|10:18",
            "Roundabout" to "ROUNDABOUT|120m|Roundabout|10:18",
            "Arrive" to "ARRIVE|--|Destination|10:18"
        )
        var selectedPayload = testPayloads.first().second

        return card().apply {
            addView(sectionLabel("Test connection"))
            addView(body("Send sample navigation payload to the band."))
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
            }, matchWrap().apply {
                topMargin = dp(12)
            })
            addView(primaryButton("Send test") {
                messenger.sendNavigation(selectedPayload)
            }, matchWrap().apply {
                topMargin = dp(12)
            })
            addView(tonalButton("Launch app + send") {
                messenger.launchWearApp()
                messenger.sendNavigation(selectedPayload)
            }, matchWrap().apply {
                topMargin = dp(8)
            })
        }
    }

    private fun moreSettingsToggle(): View {
        moreButton = tonalButton("More settings") {
            moreVisible = !moreVisible
            moreSettings.visibility = if (moreVisible) View.VISIBLE else View.GONE
            moreButton.text = if (moreVisible) "Hide settings" else "More settings"
        }
        return moreButton
    }

    private fun moreSettingsCard(): View {
        moreSettings = card().apply {
            visibility = View.GONE
            addView(sectionLabel("More settings"))
            addView(tonalButton("Open Mi Fitness") { messenger.openMiFitness() })
            addView(tonalButton("Diagnose Xiaomi SDK") { messenger.diagnose() }, spaced())
            addView(tonalButton("Refresh wearable nodes") { messenger.refreshNodes() }, spaced())
            addView(tonalButton("Launch VietNav on band") { messenger.launchWearApp() }, spaced())
            addView(tonalButton("Check RPK install state") { messenger.checkInstallState() }, spaced())
            addView(tonalButton("Open notification access") {
                startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            }, spaced())
            addView(tonalButton("Authorize wearable") { messenger.requestWearablePermission() }, spaced())
            refreshButton = tonalButton("Phone refresh: ${CompanionSettings.refreshMode(this@MainActivity)}") {
                CompanionSettings.toggleRefreshMode(this@MainActivity)
                updateRefreshText()
            }
            addView(refreshButton, spaced())
        }
        return moreSettings
    }

    private fun updateConnectionState(message: String) {
        val connected = isConnectedMessage(message)
        statusChip.text = if (connected) "CONNECTED" else "DISCONNECTED"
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
            text.startsWith("permission result")
    }

    private fun updateRefreshText() {
        refreshButton.text = "Phone refresh: ${CompanionSettings.refreshMode(this)}"
    }

    private fun title(text: String): TextView {
        return TextView(this).apply {
            this.text = text
            textSize = 30f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(COLOR_ON_BACKGROUND)
            setPadding(0, dp(8), 0, dp(4))
        }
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

    private fun primaryButton(text: String, onClick: () -> Unit): Button {
        return Button(this).apply {
            this.text = text
            textSize = 14f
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

    companion object {
        private const val COLOR_BACKGROUND = 0xFFFFFBFE.toInt()
        private const val COLOR_SURFACE = 0xFFFFFFFF.toInt()
        private const val COLOR_ON_BACKGROUND = 0xFF1C1B1F.toInt()
        private const val COLOR_ON_SURFACE = 0xFF1C1B1F.toInt()
        private const val COLOR_ON_SURFACE_VARIANT = 0xFF5F5B66.toInt()
        private const val COLOR_PRIMARY = 0xFF6750A4.toInt()
        private const val COLOR_PRIMARY_CONTAINER = 0xFFEADDFF.toInt()
        private const val COLOR_CONNECTED_BG = 0xFFD7F8DE.toInt()
        private const val COLOR_CONNECTED_TEXT = 0xFF0B5D20.toInt()
        private const val COLOR_DISCONNECTED_BG = 0xFFFFDAD6.toInt()
        private const val COLOR_DISCONNECTED_TEXT = 0xFFBA1A1A.toInt()
    }
}
