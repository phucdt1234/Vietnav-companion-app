package com.yvii.vietnav.wazemod

import android.os.Bundle
import java.util.Calendar
import java.util.Locale

object WazePayload {
    const val SOURCE = "Waze"
    private const val MAX_STREET = 24
    private const val MAX_JSON_BYTES = 180

    data class CameraAlert(
        val cls: Int,
        val type: String,
        val meters: Int,
        val priority: Int = 3
    )

    fun fromSnapshot(snapshot: Bundle, nowMs: Long = System.currentTimeMillis(), includeSpeed: Boolean = true): String? {
        if (!snapshot.getBoolean("navigating", false)) return null
        var turn = snapshot.getInt("turn", 0)
        val turnDist = snapshot.getInt("turn_distance_m", -1)
        if (turn > 0 && turnDist < 0) {
            turn = 1
        }
        val direction = direction(
            turn,
            snapshot.getInt("roundabout_exit", 0)
        )
        val distance = distanceLabel(turnDist)
        val street = (snapshot.getString("next_street").orEmpty()
            .ifBlank { snapshot.getString("current_street").orEmpty() })
            .take(MAX_STREET)
        val eta = etaLabel(
            snapshot.getString("eta_clock"),
            snapshot.getInt("eta_minutes", -1),
            nowMs
        )
        val limit = snapshot.getInt("speed_limit", -1)
        val over = limit > 0 && snapshot.getBoolean("overspeed", false)
        val cam = firstCamera(snapshot)
        return build(direction, distance, street, eta, if (includeSpeed) snapshot.getInt("speed", -1) else -1, limit, over, cam)
    }

    fun endOfRoute(
        currentStreet: String?,
        speedKmh: Int = -1,
        limitKmh: Int = -1,
        cam: String? = null
    ): String {
        return build(
            "STRAIGHT",
            "--",
            currentStreet.orEmpty().take(MAX_STREET),
            "--:--",
            speedKmh,
            limitKmh,
            false,
            cam
        )
    }

    fun freeRoam(snapshot: Bundle, includeSpeed: Boolean = true): String {
        val street = snapshot.getString("current_street").orEmpty().take(MAX_STREET)
        val speed = if (includeSpeed) snapshot.getInt("speed", -1) else -1
        val limit = snapshot.getInt("speed_limit", -1)
        val over = limit > 0 && snapshot.getBoolean("overspeed", false)
        val cam = firstCamera(snapshot)
        return build("STRAIGHT", "--", street, "--:--", speed, limit, over, cam)
    }

    fun idleSpeed(snapshot: Bundle): String {
        val limit = snapshot.getInt("speed_limit", -1)
        val over = limit > 0 && snapshot.getBoolean("overspeed", false)
        return build("UNKNOWN", "--", "", "--:--", snapshot.getInt("speed", -1), limit, over, null)
    }

    fun firstAlert(snapshot: Bundle): CameraAlert? {
        val alerts = snapshot.getParcelableArray("alerts") ?: return null
        var best: CameraAlert? = null
        for (element in alerts) {
            if (element !is Bundle) continue
            val cls = if (element.containsKey("type")) element.getInt("type", 0) else element.getInt("class", 0)
            val mapped = mapAlertClass(cls) ?: continue
            val meters = element.getInt("distance_m", -1)
            if (meters < 0) continue
            val basePriority = mapped.second
            val effectivePriority = if (basePriority == 2 && meters <= 150) 1 else basePriority
            val candidate = CameraAlert(cls, mapped.first, meters, effectivePriority)
            if (best == null ||
                candidate.priority < best.priority ||
                (candidate.priority == best.priority && candidate.meters < best.meters)
            ) {
                best = candidate
            }
        }
        return best
    }

    fun firstCameraAlert(snapshot: Bundle): CameraAlert? = firstAlert(snapshot)

    fun firstCamera(snapshot: Bundle): String? {
        return firstAlert(snapshot)?.let { "${it.type}:${it.meters}" }
    }

    private fun mapAlertClass(cls: Int): Pair<String, Int>? {
        return when (cls) {
            1 -> "police" to 1
            2, 40, 41, 42, 44, 45, 46 -> "speed" to 1
            3 -> "red" to 1
            43 -> "dist" to 1
            5 -> "crash" to 2
            7 -> "close" to 2
            14 -> "work" to 2
            15 -> "hole" to 2
            11 -> "rail" to 2
            50 -> "flood" to 2
            48 -> "obj" to 2
            13 -> "stop" to 2
            17 -> "lane" to 2
            55, 54 -> "slip" to 3
            16, 51, 52, 53 -> "rain" to 3
            56 -> "bump" to 3
            57 -> "school" to 3
            59 -> "curve" to 3
            12 -> "toll" to 3
            47, 49 -> "anim" to 3
            4, 18, 58, 60, 61, 62, 63, 64 -> "haz" to 3
            6 -> "jam" to 4
            else -> null
        }
    }

    fun direction(turn: Int, exit: Int): String {
        val base = when (turn) {
            1 -> "STRAIGHT"
            2 -> "LEFT"
            3 -> "RIGHT"
            4 -> "FORK_LEFT"
            5 -> "FORK_RIGHT"
            6 -> "SLIGHT_LEFT"
            7 -> "SLIGHT_RIGHT"
            8 -> "UTURN_LEFT"
            10 -> "ROUNDABOUT"
            11 -> "ROUNDABOUT_LEFT"
            12 -> "ROUNDABOUT_RIGHT"
            13 -> "RAMP_LEFT"
            14 -> "RAMP_RIGHT"
            15 -> "RAMP_LEFT"
            16 -> "RAMP_RIGHT"
            17 -> "ARRIVE"
            19 -> "ROUNDABOUT"
            20 -> "ROUNDABOUT"
            else -> "UNKNOWN"
        }
        if (base.startsWith("ROUNDABOUT") && exit in 1..3) return "ROUNDABOUT_EXIT_$exit"
        return base
    }

    fun distanceLabel(meters: Int): String {
        if (meters < 0) return "--"
        if (meters < 1000) return "${meters}m"
        val km = meters / 1000.0
        val text = if (km >= 10.0 || km == Math.floor(km)) {
            km.toInt().toString()
        } else {
            String.format(Locale.US, "%.1f", km)
        }
        return "${text}km"
    }

    fun etaLabel(clock: String?, minutes: Int, nowMs: Long): String {
        if (!clock.isNullOrBlank()) return clock
        if (minutes in 0..(24 * 60)) {
            val calendar = Calendar.getInstance().apply {
                timeInMillis = nowMs
                add(Calendar.MINUTE, minutes)
            }
            return String.format(
                Locale.US,
                "%02d:%02d",
                calendar.get(Calendar.HOUR_OF_DAY),
                calendar.get(Calendar.MINUTE)
            )
        }
        return "--:--"
    }

    fun build(
        direction: String,
        distance: String,
        street: String,
        eta: String,
        speedKmh: Int = -1,
        limitKmh: Int = -1,
        @Suppress("UNUSED_PARAMETER") over: Boolean = false,
        cam: String? = null
    ): String {
        val speed = if (speedKmh >= 0) ",\"speed\":\"$speedKmh\"" else ""
        val limit = if (limitKmh > 0) ",\"limit\":\"$limitKmh\"" else ""
        val camField = if (!cam.isNullOrEmpty()) ",\"cam\":\"$cam\"" else ""
        var streetTrimmed = street
        while (true) {
            val json = "{\"dir\":\"${escape(direction)}\",\"dist\":\"${escape(distance)}\"" +
                ",\"app\":\"$SOURCE\",\"eta\":\"${escape(eta)}\"$speed$limit$camField,\"street\":\"${escape(streetTrimmed)}\"}"
            if (json.toByteArray(Charsets.UTF_8).size <= MAX_JSON_BYTES || streetTrimmed.isEmpty()) {
                return json
            }
            streetTrimmed = if (streetTrimmed.length > 2) streetTrimmed.dropLast(2) else ""
        }
    }

    private fun escape(value: String): String {
        val out = StringBuilder(value.length + 8)
        for (chr in value) {
            when {
                chr == '\\' -> out.append("\\\\")
                chr == '"' -> out.append("\\\"")
                chr < ' ' -> out.append(' ')
                else -> out.append(chr)
            }
        }
        return out.toString()
    }
}
