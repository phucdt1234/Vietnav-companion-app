package com.yvii.vietnav

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlin.math.abs
import kotlin.math.max

object SpeedProvider {
    private const val MAX_SPEED_KMH = 180f
    private const val LAST_KNOWN_MAX_AGE_MS = 30_000L

    private val profiles = mapOf(
        CompanionSettings.GPS_SMOOTH to GpsProfile(3000, 1500, 2f, 25000, 55f, 6.0f, 3f, 25f, 7, 100f, 4.0f, 4.5f, 0.22f, 0.12f),
        CompanionSettings.GPS_BALANCED to GpsProfile(2000, 1000, 1f, 25000, 75f, 8.0f, 1.5f, 25f, 5, 115f, 7.0f, 7.0f, 0.35f, 0.20f),
        CompanionSettings.GPS_RESPONSIVE to GpsProfile(1000, 500, 0.5f, 20000, 100f, 10.0f, 1f, 20f, 3, 140f, 12.0f, 10.0f, 0.50f, 0.28f)
        ,
        CompanionSettings.GPS_REALTIME to GpsProfile(500, 250, 0f, 12000, 120f, 12.0f, 0.5f, 12f, 1, 160f, 18.0f, 14.0f, 0.75f, 0.45f)
    )

    fun speedUpdateIntervalMs(context: Context): Long {
        return if (CompanionSettings.gpsProfile(context) == CompanionSettings.GPS_REALTIME) 500L else 1000L
    }

    private fun speedSourceAllowed(context: Context): Boolean {
        return CompanionSettings.effectiveSpeedSource(context) == CompanionSettings.SPEED_SOURCE_GPS &&
            CompanionSettings.speedoEnabled(context)
    }

    fun syncSpeedSource(context: Context) {
        if (speedSourceAllowed(context)) {
            if (!registered) start(context)
        } else if (registered) {
            stop()
        }
    }

    private var fusedClient: FusedLocationProviderClient? = null
    private var locationManager: LocationManager? = null
    private var registered = false
    private var activeProfileName = ""
    private var activeProviderName = ""
    private var lastLocation: Location? = null
    private var lastAcceptedAtNanos = 0L
    private var smoothedSpeedKmh = -1f
    private var lastRawSpeedKmh = -1f
    private var lastSource = "idle"
    private val speedSamples = ArrayDeque<Float>()

    private val fusedCallback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            result.locations.forEach { acceptLocation(it, "fused") }
        }
    }

    private val locationListener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            acceptLocation(location, "lm:${location.provider}")
        }

        override fun onProviderEnabled(provider: String) = Unit
        override fun onProviderDisabled(provider: String) = Unit
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
    }

    fun hasLocationPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return true
        return context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
    }

    fun configure(context: Context) {
        stop()
        resetFilter()
        start(context)
    }

    @SuppressLint("MissingPermission")
    fun start(context: Context) {
        if (!hasLocationPermission(context)) {
            lastSource = "no permission"
            return
        }
        if (!speedSourceAllowed(context)) {
            if (registered) stop()
            lastSource = "paused (waze speed or speedo off)"
            return
        }

        val profileName = CompanionSettings.gpsProfile(context)
        val providerName = CompanionSettings.speedProvider(context)
        if (registered && profileName == activeProfileName && providerName == activeProviderName) return

        if (registered) stop()

        val appContext = context.applicationContext
        activeProfileName = profileName
        activeProviderName = providerName
        lastSource = "starting $providerName"

        if (providerName == CompanionSettings.SPEED_PROVIDER_LOCATION_MANAGER) {
            startLocationManager(appContext, profile())
        } else {
            startFused(appContext, profile())
        }
        pullLastKnownLocation(appContext)
    }

    fun currentSpeedKmh(context: Context): Int? {
        start(context)
        pullLastKnownLocation(context.applicationContext)
        val location = lastLocation ?: return null
        if (locationAgeMs(location) > profile().maxAgeMs) return null
        if (smoothedSpeedKmh < 0f) return null
        return Math.round(smoothedSpeedKmh).takeIf { it in 0..MAX_SPEED_KMH.toInt() }
    }

    fun statusText(context: Context): String {
        start(context)
        val speed = currentSpeedKmh(context)
        val age = lastLocation?.let { locationAgeMs(it) } ?: -1
        val accuracy = lastLocation?.takeIf { it.hasAccuracy() }?.accuracy?.toInt()
        val speedText = speed?.let { "$it km/h" } ?: "-- km/h"
        val accText = accuracy?.let { ", acc=${it}m" } ?: ""
        val ageText = if (age >= 0) ", age=${age / 1000}s" else ""
        return "Speed: $speedText (${CompanionSettings.speedProvider(context)}, ${CompanionSettings.gpsProfile(context)}$accText$ageText, src=$lastSource)"
    }

    @SuppressLint("MissingPermission")
    private fun startFused(context: Context, profile: GpsProfile) {
        val client = LocationServices.getFusedLocationProviderClient(context)
        fusedClient = client
        client.lastLocation.addOnSuccessListener { location ->
            if (location != null) acceptLocation(location, "fused:last")
        }

        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, profile.intervalMs)
            .setMinUpdateIntervalMillis(profile.minIntervalMs)
            .setMinUpdateDistanceMeters(profile.minDistanceM)
            .setWaitForAccurateLocation(false)
            .build()

        client.requestLocationUpdates(request, fusedCallback, context.mainLooper)
            .addOnSuccessListener {
                registered = true
                lastSource = "fused:watch"
            }
            .addOnFailureListener {
                registered = false
                lastSource = "fused failed"
            }
    }

    @SuppressLint("MissingPermission")
    private fun startLocationManager(context: Context, profile: GpsProfile) {
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        locationManager = manager
        val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)
        var started = false
        providers.forEach { provider ->
            if (manager.getProviders(true).contains(provider)) {
                try {
                    manager.getLastKnownLocation(provider)?.let { acceptLocation(it, "lm:$provider:last") }
                    manager.requestLocationUpdates(provider, profile.intervalMs, profile.minDistanceM, locationListener)
                    started = true
                } catch (_: RuntimeException) {
                    lastSource = "lm:$provider failed"
                }
            }
        }
        registered = started
        if (started) lastSource = "lm:watch"
    }

    @SuppressLint("MissingPermission")
    private fun pullLastKnownLocation(context: Context) {
        if (!hasLocationPermission(context)) return
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER).forEach { provider ->
            try {
                val location = manager.getLastKnownLocation(provider)
                if (location != null && locationAgeMs(location) <= LAST_KNOWN_MAX_AGE_MS && isNewer(location)) {
                    acceptLocation(location, "last:$provider")
                }
            } catch (_: RuntimeException) {
            }
        }
    }

    private fun acceptLocation(location: Location, source: String) {
        val profile = profile()
        if (!isUsable(location, profile)) {
            lastSource = "$source filtered"
            return
        }

        val rawSpeed = speedFromLocation(location, profile)
            ?: speedFromDelta(location, lastLocation, profile)

        lastLocation = location
        lastSource = source

        val speedKmh = rawSpeed ?: return
        if (speedKmh !in 0f..MAX_SPEED_KMH) return

        lastRawSpeedKmh = speedKmh
        val median = medianSpeed(speedKmh, profile.sampleWindow)
        val stable = stabilizeSpeed(median, location, profile)
        smoothedSpeedKmh = smoothSpeed(stable, profile)
        lastAcceptedAtNanos = location.elapsedRealtimeNanos
    }

    private fun isUsable(location: Location, profile: GpsProfile): Boolean {
        if (locationAgeMs(location) > profile.maxAgeMs) return false
        if (location.hasAccuracy() && location.accuracy > profile.maxAccuracyM) return false
        return true
    }

    private fun speedFromLocation(location: Location, profile: GpsProfile): Float? {
        if (!location.hasSpeed()) return null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            location.hasSpeedAccuracy() &&
            location.speedAccuracyMetersPerSecond > profile.maxSpeedAccuracyMps
        ) {
            return null
        }
        return location.speed * 3.6f
    }

    private fun speedFromDelta(current: Location, previous: Location?, profile: GpsProfile): Float? {
        if (previous == null) return null
        val deltaSeconds = (current.elapsedRealtimeNanos - previous.elapsedRealtimeNanos) / 1_000_000_000f
        if (deltaSeconds < profile.deltaMinSeconds || deltaSeconds > profile.deltaMaxSeconds) return null
        val meters = previous.distanceTo(current)
        if (meters < 0.8f) return 0f
        return meters / deltaSeconds * 3.6f
    }

    private fun medianSpeed(speed: Float, window: Int): Float {
        speedSamples.addLast(speed)
        while (speedSamples.size > window) speedSamples.removeFirst()
        val sorted = speedSamples.sorted()
        return sorted[sorted.size / 2]
    }

    private fun stabilizeSpeed(speed: Float, location: Location, profile: GpsProfile): Float {
        if (smoothedSpeedKmh < 0f) return speed.coerceAtMost(profile.maxStartSpeedKmh)
        val deltaSeconds = if (lastAcceptedAtNanos > 0L) {
            max(0.5f, (location.elapsedRealtimeNanos - lastAcceptedAtNanos) / 1_000_000_000f)
        } else {
            1f
        }
        val maxRise = smoothedSpeedKmh + profile.maxRiseKmhPerSec * deltaSeconds
        val maxDrop = (smoothedSpeedKmh - profile.maxDropKmhPerSec * deltaSeconds).coerceAtLeast(0f)
        return speed.coerceIn(maxDrop, maxRise)
    }

    private fun smoothSpeed(speed: Float, profile: GpsProfile): Float {
        if (smoothedSpeedKmh < 0f) return speed
        val gap = abs(speed - smoothedSpeedKmh)
        val alpha = if (gap > 30f) profile.alphaLarge else profile.alphaSmall
        return smoothedSpeedKmh + (speed - smoothedSpeedKmh) * alpha
    }

    private fun stop() {
        fusedClient?.removeLocationUpdates(fusedCallback)
        locationManager?.removeUpdates(locationListener)
        registered = false
    }

    private fun resetFilter() {
        lastLocation = null
        lastAcceptedAtNanos = 0L
        smoothedSpeedKmh = -1f
        lastRawSpeedKmh = -1f
        speedSamples.clear()
    }

    private fun isNewer(location: Location): Boolean {
        val current = lastLocation ?: return true
        return location.elapsedRealtimeNanos > current.elapsedRealtimeNanos
    }

    private fun profile(name: String = activeProfileName): GpsProfile {
        return profiles[name] ?: profiles.getValue(CompanionSettings.GPS_BALANCED)
    }

    private fun locationAgeMs(location: Location): Long {
        return SystemClock.elapsedRealtimeNanos() / 1_000_000L -
            location.elapsedRealtimeNanos / 1_000_000L
    }

    private data class GpsProfile(
        val intervalMs: Long,
        val minIntervalMs: Long,
        val minDistanceM: Float,
        val maxAgeMs: Long,
        val maxAccuracyM: Float,
        val maxSpeedAccuracyMps: Float,
        val deltaMinSeconds: Float,
        val deltaMaxSeconds: Float,
        val sampleWindow: Int,
        val maxStartSpeedKmh: Float,
        val maxRiseKmhPerSec: Float,
        val maxDropKmhPerSec: Float,
        val alphaSmall: Float,
        val alphaLarge: Float
    )
}
