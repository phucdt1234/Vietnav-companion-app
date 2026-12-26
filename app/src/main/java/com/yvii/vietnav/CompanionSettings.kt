package com.yvii.vietnav

import android.content.Context
import com.yvii.vietnav.notification.NavigationNotificationListener
import com.yvii.vietnav.state.NavHub
import com.yvii.vietnav.wazemod.WazeModRelayService

object CompanionSettings {
    private const val PREFS = "vietnav_settings"
    private const val KEY_REFRESH_MODE = "refresh_mode"
    private const val KEY_GPS_PROFILE = "gps_profile"
    private const val KEY_SPEED_PROVIDER = "speed_provider"
    private const val KEY_NAV_SOURCE = "nav_source"
    private const val KEY_WAZE_SOURCE = "waze_source_enabled"
    private const val KEY_SELECTED_NODE_ID = "selected_node_id"
    private const val KEY_SPEEDO = "speedo_enabled"
    private const val KEY_SPEEDO_STYLE = "speedo_style"
    private const val KEY_SHOW_LIMIT = "show_limit"
    private const val KEY_CAM_LAYOUT = "cam_layout"
    private const val KEY_CAM_ALERT = "cam_alert"
    private const val KEY_CAM_VIB = "cam_vib_enabled"
    private const val KEY_OVER_VIB = "over_vib_enabled"
    private const val KEY_LANG = "lang"
    const val NAV_SOURCE_AUTO = "auto"
    const val NAV_SOURCE_WAZE = "waze"
    const val NAV_SOURCE_GMAPS = "gmaps"
    const val SPEEDO_SMOOTH = "smooth"
    const val SPEEDO_TICK = "tick"
    const val CAM_SIDE = "side"
    const val CAM_TOP = "top"
    const val CAM_HINT = "hint"
    const val SPEED_SOURCE_WAZE = "waze"
    const val SPEED_SOURCE_GPS = "gps"
    const val LANG_EN = "en"
    const val LANG_VI = "vi"
    private const val KEY_VIB_INTENSITY = "vibration_intensity"
    private const val KEY_VIB_PATTERN = "vibration_pattern"
    private const val KEY_AUTO_EXIT = "auto_exit_minutes"
    private const val KEY_SPEED_MODE = "speed_mode"
    private const val KEY_SPEED_SOURCE = "speed_source"
    const val REFRESH_REALTIME = "realtime"
    const val REFRESH_CHANGES = "changes"
    const val GPS_BALANCED = "balanced"
    const val GPS_SMOOTH = "smooth"
    const val GPS_RESPONSIVE = "responsive"
    const val GPS_REALTIME = "realtime"
    const val SPEED_PROVIDER_FUSED = "fused"
    const val SPEED_PROVIDER_LOCATION_MANAGER = "location_manager"

    fun navSource(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.contains(KEY_NAV_SOURCE)) {
            return when (prefs.getString(KEY_NAV_SOURCE, NAV_SOURCE_AUTO)) {
                NAV_SOURCE_WAZE -> NAV_SOURCE_WAZE
                NAV_SOURCE_GMAPS -> NAV_SOURCE_GMAPS
                else -> NAV_SOURCE_AUTO
            }
        }
        if (prefs.contains(KEY_WAZE_SOURCE) && !prefs.getBoolean(KEY_WAZE_SOURCE, false)) {
            return NAV_SOURCE_GMAPS
        }
        return NAV_SOURCE_AUTO
    }

    fun setNavSource(context: Context, source: String): String {
        val next = when (source) {
            NAV_SOURCE_WAZE -> NAV_SOURCE_WAZE
            NAV_SOURCE_GMAPS -> NAV_SOURCE_GMAPS
            else -> NAV_SOURCE_AUTO
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_NAV_SOURCE, next)
            .putBoolean(KEY_WAZE_SOURCE, next != NAV_SOURCE_GMAPS)
            .apply()
        NavHub.notifySettingsChanged()
        return next
    }

    fun selectedNodeId(context: Context): String {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_SELECTED_NODE_ID, "")
            .orEmpty()
    }

    fun setSelectedNodeId(context: Context, nodeId: String): String {
        val clean = nodeId.trim()
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_SELECTED_NODE_ID, clean)
            .apply()
        NavHub.notifySettingsChanged()
        return clean
    }

    fun wazeSourceEnabled(context: Context): Boolean {
        return navSource(context) != NAV_SOURCE_GMAPS
    }

    fun setWazeSourceEnabled(context: Context, enabled: Boolean) {
        setNavSource(context, if (enabled) NAV_SOURCE_AUTO else NAV_SOURCE_GMAPS)
    }

    fun effectiveSpeedSource(context: Context): String {
        val source = navSource(context)
        if (source == NAV_SOURCE_GMAPS) {
            return SPEED_SOURCE_GPS
        }
        if (source == NAV_SOURCE_AUTO &&
            NavigationNotificationListener.isGoogleMapsActive() &&
            !WazeModRelayService.isWazeNavigatingActive()
        ) {
            return SPEED_SOURCE_GPS
        }
        return speedSource(context)
    }

    fun refreshMode(context: Context): String {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_REFRESH_MODE, REFRESH_REALTIME)
            ?: REFRESH_REALTIME
    }

    fun toggleRefreshMode(context: Context): String {
        val next = if (refreshMode(context) == REFRESH_REALTIME) REFRESH_CHANGES else REFRESH_REALTIME
        setRefreshMode(context, next)
        return next
    }

    fun setRefreshMode(context: Context, mode: String): String {
        val next = if (mode == REFRESH_CHANGES) REFRESH_CHANGES else REFRESH_REALTIME
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_REFRESH_MODE, next)
            .apply()
        return next
    }

    fun gpsProfile(context: Context): String {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_GPS_PROFILE, GPS_BALANCED)
            ?.takeIf { it == GPS_SMOOTH || it == GPS_RESPONSIVE || it == GPS_REALTIME || it == GPS_BALANCED }
            ?: GPS_BALANCED
    }

    fun setGpsProfile(context: Context, profile: String): String {
        val next = when (profile) {
            GPS_SMOOTH -> GPS_SMOOTH
            GPS_RESPONSIVE -> GPS_RESPONSIVE
            GPS_REALTIME -> GPS_REALTIME
            else -> GPS_BALANCED
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_GPS_PROFILE, next)
            .apply()
        return next
    }

    fun speedProvider(context: Context): String {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_SPEED_PROVIDER, SPEED_PROVIDER_FUSED)
            ?.takeIf { it == SPEED_PROVIDER_LOCATION_MANAGER || it == SPEED_PROVIDER_FUSED }
            ?: SPEED_PROVIDER_FUSED
    }

    fun toggleSpeedProvider(context: Context): String {
        val next = if (speedProvider(context) == SPEED_PROVIDER_FUSED) {
            SPEED_PROVIDER_LOCATION_MANAGER
        } else {
            SPEED_PROVIDER_FUSED
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_SPEED_PROVIDER, next)
            .apply()
        return next
    }

    fun setSpeedProvider(context: Context, provider: String): String {
        val next = if (provider == SPEED_PROVIDER_LOCATION_MANAGER || provider == "location") {
            SPEED_PROVIDER_LOCATION_MANAGER
        } else {
            SPEED_PROVIDER_FUSED
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_SPEED_PROVIDER, next)
            .apply()
        return next
    }

    fun speedSource(context: Context): String {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_SPEED_SOURCE, SPEED_SOURCE_WAZE)
            ?.takeIf { it == SPEED_SOURCE_GPS } ?: SPEED_SOURCE_WAZE
    }

    fun setSpeedSource(context: Context, source: String): String {
        val next = if (source == SPEED_SOURCE_GPS) SPEED_SOURCE_GPS else SPEED_SOURCE_WAZE
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_SPEED_SOURCE, next).apply()
        return next
    }

    fun toggleSpeedSource(context: Context): String {
        return setSpeedSource(context, if (speedSource(context) == SPEED_SOURCE_WAZE) SPEED_SOURCE_GPS else SPEED_SOURCE_WAZE)
    }

    fun speedoEnabled(context: Context): Boolean {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_SPEEDO, true)
    }

    fun setSpeedoEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_SPEEDO, enabled)
            .apply()
    }

    fun speedoStyle(context: Context): String {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_SPEEDO_STYLE, SPEEDO_SMOOTH)
            ?.takeIf { it == SPEEDO_TICK } ?: SPEEDO_SMOOTH
    }

    fun setSpeedoStyle(context: Context, style: String): String {
        val next = if (style == SPEEDO_TICK) SPEEDO_TICK else SPEEDO_SMOOTH
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_SPEEDO_STYLE, next)
            .apply()
        return next
    }

    fun showLimit(context: Context): Boolean {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_SHOW_LIMIT, true)
    }

    fun setShowLimit(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_SHOW_LIMIT, enabled)
            .apply()
    }

    fun camLayout(context: Context): String {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_CAM_LAYOUT, CAM_SIDE)
            ?.takeIf { it == CAM_TOP || it == CAM_HINT } ?: CAM_SIDE
    }

    fun setCamLayout(context: Context, layout: String): String {
        val next = when (layout) {
            CAM_TOP -> CAM_TOP
            CAM_HINT -> CAM_HINT
            else -> CAM_SIDE
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_CAM_LAYOUT, next)
            .apply()
        return next
    }

    fun camAlert(context: Context): Boolean {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_CAM_ALERT, true)
    }

    fun setCamAlert(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_CAM_ALERT, enabled)
            .apply()
        NavHub.notifySettingsChanged()
    }

    fun camVibEnabled(context: Context): Boolean {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_CAM_VIB, true)
    }

    fun setCamVibEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_CAM_VIB, enabled)
            .apply()
        NavHub.notifySettingsChanged()
    }

    fun overspeedVibEnabled(context: Context): Boolean {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_OVER_VIB, true)
    }

    fun setOverspeedVibEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_OVER_VIB, enabled)
            .apply()
        NavHub.notifySettingsChanged()
    }

    fun lang(context: Context): String {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_LANG, LANG_EN)
            ?.takeIf { it == LANG_VI } ?: LANG_EN
    }

    fun setLang(context: Context, lang: String): String {
        val next = if (lang == LANG_VI) LANG_VI else LANG_EN
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LANG, next)
            .apply()
        return next
    }

    fun applyConfig(context: Context, cfg: org.json.JSONObject) {
        if (cfg.has("navSource")) setNavSource(context, cfg.optString("navSource"))
        if (cfg.has("refreshMode")) setRefreshMode(context, cfg.optString("refreshMode"))
        if (cfg.has("gpsProfile")) setGpsProfile(context, cfg.optString("gpsProfile"))
        if (cfg.has("speedProvider")) setSpeedProvider(context, cfg.optString("speedProvider"))
        if (cfg.has("speedo")) setSpeedoEnabled(context, cfg.optBoolean("speedo", true))
        if (cfg.has("speedSource")) setSpeedSource(context, cfg.optString("speedSource"))
        if (cfg.has("speedoStyle")) setSpeedoStyle(context, cfg.optString("speedoStyle"))
        if (cfg.has("showLimit")) setShowLimit(context, cfg.optBoolean("showLimit", true))
        if (cfg.has("camLayout")) setCamLayout(context, cfg.optString("camLayout"))
        if (cfg.has("camAlert")) setCamAlert(context, cfg.optBoolean("camAlert", true))
        if (cfg.has("camVib")) setCamVibEnabled(context, cfg.optBoolean("camVib", true))
        if (cfg.has("overVib")) setOverspeedVibEnabled(context, cfg.optBoolean("overVib", true))
        if (cfg.has("lang")) setLang(context, cfg.optString("lang"))
        if (cfg.has("vibrationIntensity")) setVibrationIntensity(context, cfg.optString("vibrationIntensity"))
        if (cfg.has("vibrationPattern")) setVibrationPattern(context, cfg.optString("vibrationPattern"))
        if (cfg.has("autoExitMinutes")) setAutoExitMinutes(context, cfg.optInt("autoExitMinutes", 10))
        if (cfg.has("speedMode")) setSpeedMode(context, cfg.optString("speedMode"))
        NavHub.notifySettingsChanged()
    }

    fun configJson(context: Context): org.json.JSONObject {
        val cfg = org.json.JSONObject()
        cfg.put("navSource", navSource(context))
        cfg.put("refreshMode", refreshMode(context))
        cfg.put("gpsProfile", gpsProfile(context))
        cfg.put("speedProvider", speedProvider(context))
        cfg.put("speedo", speedoEnabled(context))
        cfg.put("speedSource", speedSource(context))
        cfg.put("speedoStyle", speedoStyle(context))
        cfg.put("showLimit", showLimit(context))
        cfg.put("camLayout", camLayout(context))
        cfg.put("camAlert", camAlert(context))
        cfg.put("camVib", camVibEnabled(context))
        cfg.put("overVib", overspeedVibEnabled(context))
        cfg.put("lang", lang(context))
        cfg.put("vibrationIntensity", vibrationIntensity(context))
        cfg.put("vibrationPattern", vibrationPattern(context))
        cfg.put("autoExitMinutes", autoExitMinutes(context))
        cfg.put("speedMode", speedMode(context))
        return cfg
    }

    fun vibrationIntensity(context: Context): String {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_VIB_INTENSITY, "medium")?.takeIf { listOf("strong", "medium", "light").contains(it) } ?: "medium"
    }

    fun setVibrationIntensity(context: Context, value: String): String {
        val next = if (listOf("strong", "medium", "light").contains(value)) value else "medium"
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_VIB_INTENSITY, next).apply()
        NavHub.notifySettingsChanged()
        return next
    }

    fun vibrationPattern(context: Context): String {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_VIB_PATTERN, "smart")?.takeIf { listOf("smart", "long", "double", "off").contains(it) } ?: "smart"
    }

    fun setVibrationPattern(context: Context, value: String): String {
        val next = if (listOf("smart", "long", "double", "off").contains(value)) value else "smart"
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_VIB_PATTERN, next).apply()
        return next
    }

    fun autoExitMinutes(context: Context): Int {
        val value = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY_AUTO_EXIT, 10)
        return if (listOf(0, 5, 10, 20).contains(value)) value else 10
    }

    fun setAutoExitMinutes(context: Context, minutes: Int): Int {
        val next = if (listOf(0, 5, 10, 20).contains(minutes)) minutes else 10
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt(KEY_AUTO_EXIT, next).apply()
        return next
    }

    fun speedMode(context: Context): String {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_SPEED_MODE, "distance")?.takeIf { it == "gps" } ?: "distance"
    }

    fun setSpeedMode(context: Context, mode: String): String {
        val next = if (mode == "gps") "gps" else "distance"
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_SPEED_MODE, next).apply()
        return next
    }
}
