package com.yvii.vietnav

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import com.yvii.vietnav.notification.NavigationNotificationListener
import com.yvii.vietnav.wazemod.WazeModClient
import com.yvii.vietnav.wazemod.WazeModRelayService

object NavSourceController {
    fun isWazeInstalled(context: Context): Boolean {
        return try {
            context.packageManager.getPackageInfo(WazeModClient.WAZE_PACKAGE, 0)
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
    }

    fun applyNavSource(context: Context, source: String, startWazeIfInstalled: Boolean = true): String {
        val next = CompanionSettings.setNavSource(context, source)
        syncServices(context, startWazeIfInstalled)
        return next
    }

    fun syncServices(context: Context, startWazeIfInstalled: Boolean = true) {
        val mode = CompanionSettings.navSource(context)
        if (mode == CompanionSettings.NAV_SOURCE_GMAPS) {
            try {
                context.stopService(Intent(context, WazeModRelayService::class.java))
            } catch (_: RuntimeException) {
            }
            SpeedProvider.syncSpeedSource(context)
            NavigationNotificationListener.prepareForActiveMode(mode)
            return
        }

        if (mode == CompanionSettings.NAV_SOURCE_WAZE) {
            NavigationNotificationListener.clearActiveState()
        }

        if (startWazeIfInstalled && isWazeInstalled(context)) {
            val intent = Intent(context, WazeModRelayService::class.java)
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            } catch (_: RuntimeException) {
            }
        }

        SpeedProvider.syncSpeedSource(context)
        if (mode == CompanionSettings.NAV_SOURCE_AUTO) {
            if (!WazeModRelayService.isWazeNavigatingActive()) {
                NavigationNotificationListener.prepareForActiveMode(mode)
            } else {
                NavigationNotificationListener.setYieldToWazeStatus()
            }
        }
    }
}
