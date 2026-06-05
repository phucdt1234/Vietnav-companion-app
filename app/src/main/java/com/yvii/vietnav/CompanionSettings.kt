package com.yvii.vietnav

import android.content.Context

object CompanionSettings {
    private const val PREFS = "vietnav_settings"
    private const val KEY_REFRESH_MODE = "refresh_mode"
    const val REFRESH_REALTIME = "realtime"
    const val REFRESH_CHANGES = "changes"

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
}
