package com.yvii.vietnav.notification

import org.json.JSONObject
import java.nio.charset.StandardCharsets
import java.text.Normalizer
import java.util.Calendar
import java.util.Locale

object NavigationFormatter {
    private const val MAX_STREET = 28
    private const val MAX_JSON_BYTES = 180

    private val DISTANCE_REGEX = Regex(
        "(\\d+[\\.,]?\\d*)\\s?(km|m|ft|mi)(?![a-zA-Z0-9])",
        RegexOption.IGNORE_CASE
    )
    private val AMPM_TIME_REGEX = Regex(
        "(?:^|\\s|[^\\p{L}\\d])(1[0-2]|0?[1-9]):([0-5]\\d)\\s*(am|pm|sa|ch)(?![\\p{L}\\d])",
        RegexOption.IGNORE_CASE
    )
    private val H24_TIME_REGEX = Regex(
        "(?:^|\\s|[^\\d:])([01]?\\d|2[0-3]):([0-5]\\d)(?![\\d:])"
    )
    private val DURATION_REGEX = Regex(
        "(?:(\\d{1,2})\\s*(?:gio|h|hr|hrs|hour|hours)\\s*)?(\\d{1,3})\\s*(?:phut|min|mins|minute|minutes)(?![\\p{L}\\d])",
        RegexOption.IGNORE_CASE
    )
    private val PURE_DISTANCE_REGEX = Regex(
        "^\\s*(?:in\\s+|trong\\s+|sau\\s+)?\\d+[\\.,]?\\d*\\s*(?:km|m|ft|mi)(?:\\s+(?:nua))?\\s*$",
        RegexOption.IGNORE_CASE
    )

    data class ParsedNotification(
        val direction: String,
        val distance: String,
        val street: String,
        val eta: String,
        val hasNavSignal: Boolean,
        val directionFromText: Boolean = true
    )

    fun parseNotificationFields(
        title: String,
        text: String,
        bigText: String,
        subText: String,
        lines: List<String>,
        fallbackTexts: List<String> = emptyList(),
        nowMs: Long = System.currentTimeMillis()
    ): ParsedNotification? {
        val rawPrimary = listOf(title, bigText, text) + lines
        val cleanedPrimary = rawPrimary
            .map { normalizeText(it) }
            .filter { it.isNotBlank() && !isUiJunk(it) }
            .distinct()
        val cleanedFallback = fallbackTexts
            .map { normalizeText(it) }
            .filter { it.isNotBlank() && !isUiJunk(it) }
            .distinct()
        val cleanedMeta = (listOf(subText) + fallbackTexts)
            .map { normalizeText(it) }
            .filter { it.isNotBlank() && !isUiJunk(it) }
            .distinct()

        val normTitle = normalizeText(title)
        val primaryNeedsMore = cleanedPrimary.isNotEmpty() && cleanedFallback.isNotEmpty() && (
            cleanedPrimary.none { looksLikeInstruction(it) } ||
                extractTurnDistance(normTitle, cleanedPrimary, emptyList()) == "--" ||
                extractStreetFromCandidates(cleanedPrimary, pickInstruction(cleanedPrimary)).isBlank()
            )
        val primary = when {
            cleanedPrimary.isEmpty() -> if (cleanedFallback.isNotEmpty()) cleanedFallback else cleanedMeta
            primaryNeedsMore -> (cleanedPrimary + cleanedFallback).distinct()
            else -> cleanedPrimary
        }
        if (primary.isEmpty()) return null

        val allItems = (primary + cleanedMeta).distinct()
        if (allItems.any { isNonNavigationStatus(it) }) return null

        val primaryJoined = primary.joinToString(" ")
        val metaJoined = cleanedMeta.joinToString(" ")
        val allJoined = allItems.joinToString(" ")

        val instruction = pickInstruction(primary)
        var direction = extractDirection(instruction, primaryJoined)
        if (direction == "UNKNOWN" && metaJoined.isNotBlank()) {
            direction = extractDirection(instruction, allJoined)
        }

        val distance = extractTurnDistance(normTitle, primary, fallbackTexts)
        val eta = extractEtaFromCandidates(cleanedMeta + primary, nowMs)
        val street = extractStreetFromCandidates(primary, instruction)

        val hasNavSignal = (direction != "UNKNOWN") || (distance != "--") || (eta != "--:--")
        if (!hasNavSignal) return null

        val finalDirection = if (direction == "UNKNOWN") "STRAIGHT" else direction
        return ParsedNotification(
            direction = finalDirection,
            distance = distance,
            street = street,
            eta = eta,
            hasNavSignal = true,
            directionFromText = (direction != "UNKNOWN")
        )
    }

    fun buildJson(
        parsed: ParsedNotification,
        sourceApp: String,
        speedKmh: Int?,
        hideDistance: Boolean = false
    ): String {
        val dir = parsed.direction.ifBlank { "STRAIGHT" }
        val dist = if (hideDistance) "--" else parsed.distance.ifBlank { "--" }
        val app = sourceApp.ifBlank { "Google Maps" }
        val eta = parsed.eta.ifBlank { "--:--" }
        var streetTrimmed = parsed.street.take(MAX_STREET)

        while (true) {
            val obj = JSONObject()
                .put("dir", dir)
                .put("dist", dist)
                .put("app", app)
                .put("eta", eta)
            if (speedKmh != null && speedKmh >= 0) {
                obj.put("speed", speedKmh.toString())
            }
            obj.put("street", streetTrimmed)
            val encoded = obj.toString()
            if (encoded.toByteArray(StandardCharsets.UTF_8).size <= MAX_JSON_BYTES || streetTrimmed.isEmpty()) {
                return encoded
            }
            streetTrimmed = if (streetTrimmed.length > 2) streetTrimmed.dropLast(2) else ""
        }
    }

    fun fromNotificationParts(parts: List<String>): String? {
        val cleaned = parts
            .map { normalizeText(it) }
            .filter { it.isNotBlank() && !isUiJunk(it) }
            .distinct()
        if (cleaned.isEmpty()) return null
        if (cleaned.any { isNonNavigationStatus(it) }) return null

        val all = cleaned.joinToString(" ")
        val instruction = pickInstruction(cleaned)
        val direction = extractDirection(instruction, all)
        val distance = extractDistance(cleaned.firstOrNull { !looksLikeTripSummary(it) } ?: all)
            .let { if (it == "--") extractDistance(all) else it }
        val street = extractStreetFromCandidates(cleaned, instruction)
        val eta = extractEtaFromCandidates(cleaned, System.currentTimeMillis())

        return listOf(direction, distance, street, eta).joinToString("|")
    }

    fun fromNotificationText(raw: String): String? {
        return fromNotificationParts(listOf(raw))
    }

    fun routeKey(payload: String): String {
        val parts = payload.split("|")
        val direction = parts.getOrNull(0).orEmpty()
        val street = parts.getOrNull(2).orEmpty()
        return "$direction|$street"
    }

    fun withoutDistance(payload: String): String {
        val parts = payload.split("|").toMutableList()
        while (parts.size < 5) {
            parts.add("")
        }
        parts[1] = "--"
        return parts.take(5).joinToString("|")
    }

    fun withSpeed(payload: String, speedKmh: Int?): String {
        val parts = payload.split("|").toMutableList()
        while (parts.size < 5) {
            parts.add("")
        }
        parts[4] = speedKmh?.toString() ?: "--"
        return parts.take(5).joinToString("|")
    }

    fun distanceMeters(payload: String): Int {
        val distance = payload.split("|").getOrNull(1).orEmpty()
        return parseDistanceMatch(DISTANCE_REGEX.find(distance))?.meters ?: -1
    }

    fun parseDistanceMeters(distanceLabel: String): Int {
        return parseDistanceMatch(DISTANCE_REGEX.find(distanceLabel))?.meters ?: -1
    }

    private fun extractTurnDistance(
        normTitle: String,
        primary: List<String>,
        fallbackTexts: List<String>
    ): String {
        if (normTitle.isNotBlank() && !looksLikeTripSummary(normTitle)) {
            val fromTitle = extractDistance(normTitle)
            if (fromTitle != "--") return fromTitle
        }
        for (item in primary) {
            if (!looksLikeTripSummary(item)) {
                val found = extractDistance(item)
                if (found != "--") return found
            }
        }
        for (item in fallbackTexts) {
            val norm = normalizeText(item)
            if (norm.isNotBlank() && !looksLikeTripSummary(norm)) {
                val found = extractDistance(norm)
                if (found != "--") return found
            }
        }
        return "--"
    }

    private fun extractEtaFromCandidates(candidates: List<String>, nowMs: Long): String {
        for (candidate in candidates) {
            val clock = extractClockEta(candidate)
            if (clock != null) return clock
        }
        for (candidate in candidates) {
            val folded = foldVietnamese(candidate).lowercase(Locale.US)
            val match = DURATION_REGEX.find(folded) ?: continue
            val hours = match.groupValues[1].toIntOrNull() ?: 0
            val mins = match.groupValues[2].toIntOrNull() ?: continue
            val totalMinutes = hours * 60 + mins
            if (totalMinutes in 1..(24 * 60)) {
                val cal = Calendar.getInstance().apply {
                    timeInMillis = nowMs
                    add(Calendar.MINUTE, totalMinutes)
                }
                return String.format(
                    Locale.US,
                    "%02d:%02d",
                    cal.get(Calendar.HOUR_OF_DAY),
                    cal.get(Calendar.MINUTE)
                )
            }
        }
        return "--:--"
    }

    private fun extractClockEta(raw: String): String? {
        val arrive = Regex(
            "(?:Arrive|Arrival|ETA|Du kien den|Den luc)\\s+(\\d{1,2}:\\d{2})(?:\\s*(am|pm|sa|ch))?",
            RegexOption.IGNORE_CASE
        ).find(foldVietnamese(raw))
        if (arrive != null) {
            return formatClock(arrive.groupValues[1], arrive.groupValues[2])
        }

        val folded = foldVietnamese(raw).lowercase(Locale.US)
        val ampm = AMPM_TIME_REGEX.find(folded)
        if (ampm != null) {
            return formatClock("${ampm.groupValues[1]}:${ampm.groupValues[2]}", ampm.groupValues[3])
        }

        val h24 = H24_TIME_REGEX.findAll(folded).lastOrNull()
        if (h24 != null) {
            return formatClock("${h24.groupValues[1]}:${h24.groupValues[2]}", "")
        }
        return null
    }

    private fun formatClock(hhmm: String, mer: String): String? {
        val parts = hhmm.split(":")
        val rawHour = parts.getOrNull(0)?.toIntOrNull() ?: return null
        val minute = parts.getOrNull(1)?.toIntOrNull() ?: return null
        if (minute !in 0..59) return null
        val suffix = mer.lowercase(Locale.US)
        val hour = when (suffix) {
            "pm", "ch" -> if (rawHour in 1..11) rawHour + 12 else if (rawHour == 12) 12 else rawHour
            "am", "sa" -> if (rawHour == 12) 0 else rawHour
            else -> rawHour
        }
        if (hour !in 0..23) return null
        return String.format(Locale.US, "%02d:%02d", hour, minute)
    }

    private fun pickInstruction(parts: List<String>): String {
        val cleaned = parts.map { stripEta(it) }.filter { it.isNotBlank() }
        return cleaned.firstOrNull { looksLikeInstruction(it) }
            ?: cleaned.firstOrNull { !isPureDistanceOrMeta(it) }
            ?: cleaned.firstOrNull()
            ?: ""
    }

    private fun looksLikeInstruction(text: String): Boolean {
        val lower = foldVietnamese(text).lowercase(Locale.US)
        return DIRECTION_WORDS.any { lower.contains(it) }
    }

    private fun isPureDistanceOrMeta(text: String): Boolean {
        val folded = foldVietnamese(text).lowercase(Locale.US)
        if (PURE_DISTANCE_REGEX.matches(folded)) return true
        return looksLikeTripSummary(text)
    }

    private fun looksLikeTripSummary(text: String): Boolean {
        val folded = foldVietnamese(text).lowercase(Locale.US)
        val hasDuration = DURATION_REGEX.containsMatchIn(folded)
        val hasSeparator = folded.contains("·") || folded.contains("•") || folded.contains(" | ")
        return hasDuration && (hasSeparator || DISTANCE_REGEX.containsMatchIn(folded) || extractClockEta(text) != null)
    }

    private fun isUiJunk(text: String): Boolean {
        val folded = foldVietnamese(text).lowercase(Locale.US).trim()
        return folded in UI_JUNK_EXACT
    }

    private fun isNonNavigationStatus(text: String): Boolean {
        val folded = foldVietnamese(text).lowercase(Locale.US)
        return NON_NAV_PATTERNS.any { folded.contains(it) }
    }

    private fun extractDirection(instruction: String, all: String): String {
        val text = foldVietnamese("${stripEta(instruction)} ${stripEta(all)}").lowercase(Locale.US)
        return when {
            text.contains("take the 1st exit") || text.contains("take exit 1") ||
                text.contains("first exit") || text.contains("loi ra thu 1") ||
                text.contains("loi ra so 1") -> "ROUNDABOUT_EXIT_1"
            text.contains("take the 2nd exit") || text.contains("take exit 2") ||
                text.contains("second exit") || text.contains("loi ra thu 2") ||
                text.contains("loi ra so 2") -> "ROUNDABOUT_EXIT_2"
            text.contains("take the 3rd exit") || text.contains("take exit 3") ||
                text.contains("third exit") || text.contains("loi ra thu 3") ||
                text.contains("loi ra so 3") -> "ROUNDABOUT_EXIT_3"
            (text.contains("roundabout") || text.contains("rotary") ||
                text.contains("vong xoay") || text.contains("vong xuyen") ||
                text.contains("bung binh")) && (text.contains("left") || text.contains("trai")) -> "ROUNDABOUT_LEFT"
            (text.contains("roundabout") || text.contains("rotary") ||
                text.contains("vong xoay") || text.contains("vong xuyen") ||
                text.contains("bung binh")) && (text.contains("right") || text.contains("phai")) -> "ROUNDABOUT_RIGHT"
            text.contains("roundabout") || text.contains("rotary") ||
                text.contains("vong xoay") || text.contains("vong xuyen") ||
                text.contains("bung binh") -> "ROUNDABOUT"
            (text.contains("u-turn") || text.contains("make a u") ||
                text.contains("quay dau") || text.contains("quay vong")) &&
                (text.contains("right") || text.contains("phai")) -> "UTURN_RIGHT"
            text.contains("u-turn") || text.contains("make a u") ||
                text.contains("quay dau") || text.contains("quay vong") -> "UTURN_LEFT"
            text.contains("fork left") || text.contains("nga re trai") ||
                text.contains("nhanh trai") -> "FORK_LEFT"
            text.contains("fork right") || text.contains("nga re phai") ||
                text.contains("nhanh phai") -> "FORK_RIGHT"
            text.contains("ramp left") || text.contains("take the ramp on the left") ||
                text.contains("len nhanh trai") || text.contains("ra nhanh trai") ||
                text.contains("loi ra ben trai") -> "RAMP_LEFT"
            text.contains("ramp right") || text.contains("take the ramp on the right") ||
                text.contains("len nhanh phai") || text.contains("ra nhanh phai") ||
                text.contains("loi ra ben phai") -> "RAMP_RIGHT"
            text.contains("merge left") || text.contains("nhap lan trai") -> "MERGE_LEFT"
            text.contains("merge right") || text.contains("nhap lan phai") -> "MERGE_RIGHT"
            text.contains("merge") || text.contains("nhap lan") || text.contains("nhap vao") -> "MERGE"
            text.contains("sharp left") || text.contains("hard left") ||
                text.contains("re gat trai") || text.contains("re gap trai") ||
                text.contains("re ngoat trai") || text.contains("re ngoat sang trai") -> "SHARP_LEFT"
            text.contains("sharp right") || text.contains("hard right") ||
                text.contains("re gat phai") || text.contains("re gap phai") ||
                text.contains("re ngoat phai") || text.contains("re ngoat sang phai") -> "SHARP_RIGHT"
            text.contains("slight left") || text.contains("bear left") ||
                text.contains("chech sang trai") || text.contains("chech trai") ||
                text.contains("nga sang trai") || text.contains("nga trai") -> "SLIGHT_LEFT"
            text.contains("slight right") || text.contains("bear right") ||
                text.contains("chech sang phai") || text.contains("chech phai") ||
                text.contains("nga sang phai") || text.contains("nga phai") -> "SLIGHT_RIGHT"
            text.contains("keep left") || text.contains("giu ben trai") ||
                text.contains("giu lan trai") || text.contains("bam ben trai") ||
                text.contains("bam trai") || text.contains("di ve ben trai") ||
                text.contains("di lan trai") -> "KEEP_LEFT"
            text.contains("keep right") || text.contains("giu ben phai") ||
                text.contains("giu lan phai") || text.contains("bam ben phai") ||
                text.contains("bam phai") || text.contains("di ve ben phai") ||
                text.contains("di lan phai") -> "KEEP_RIGHT"
            text.contains("turn left") || text.contains("re trai") ||
                text.contains("queo trai") || text.contains("sang trai") -> "LEFT"
            text.contains("turn right") || text.contains("re phai") ||
                text.contains("queo phai") || text.contains("sang phai") -> "RIGHT"
            text.contains("arrive") || text.contains("arrived") ||
                text.contains("destination") || text.contains("den noi") ||
                text.contains("da den") || text.contains("diem den") -> "ARRIVE"
            text.contains("head north") || text.contains("head south") ||
                text.contains("head east") || text.contains("head west") ||
                text.contains("continue") || text.contains("go straight") ||
                text.contains("straight") || text.contains("di thang") ||
                text.contains("di tiep") || text.contains("tiep tuc") ||
                text.contains("di ve huong") || text.contains("huong ve") ||
                text.contains("thang tien") -> "STRAIGHT"
            else -> "UNKNOWN"
        }
    }

    private fun extractDistance(text: String): String {
        return DISTANCE_REGEX.findAll(text)
            .mapNotNull { parseDistanceMatch(it) }
            .minByOrNull { it.meters }
            ?.label
            ?: "--"
    }

    private fun parseDistanceMatch(match: MatchResult?): ParsedDistance? {
        if (match == null) return null
        val value = match.groupValues[1].replace(",", ".").toDoubleOrNull() ?: return null
        val unit = match.groupValues[2].lowercase(Locale.US)
        val meters = when (unit) {
            "km" -> (value * 1000).toInt()
            "m" -> value.toInt()
            "ft" -> (value * 0.3048).toInt()
            "mi" -> (value * 1609.344).toInt()
            else -> return null
        }
        val label = when (unit) {
            "km" -> "${trimNumber(value)}km"
            "m" -> "${value.toInt()}m"
            "ft" -> "${value.toInt()}ft"
            "mi" -> "${trimNumber(value)}mi"
            else -> match.value.replace(" ", "")
        }
        return ParsedDistance(meters, label)
    }

    private fun trimNumber(value: Double): String {
        val intValue = value.toInt()
        return if (value == intValue.toDouble()) {
            intValue.toString()
        } else {
            value.toString().trimEnd('0').trimEnd('.')
        }
    }

    private fun extractStreetFromCandidates(primary: List<String>, instruction: String): String {
        val bestCandidate = primary
            .map { stripEta(it) }
            .firstOrNull { it.isNotBlank() && !isPureDistanceOrMeta(it) && !isUiJunk(it) }
            ?: stripEta(instruction)
        if (bestCandidate.isBlank()) return ""

        val headMatch = Regex("\\bhead\\s+(north|south|east|west)\\b", RegexOption.IGNORE_CASE)
            .find(bestCandidate)
            ?.value
        if (!headMatch.isNullOrBlank() && !bestCandidate.contains(" onto ", ignoreCase = true)) {
            return headMatch.replaceFirstChar { it.uppercase() }
        }

        val patterns = listOf(
            Regex("\\b(?:onto|toward|towards|via|on|to)\\s+(.+)$", RegexOption.IGNORE_CASE),
            Regex("(?:^|\\s)(?:rẽ|re|chếch|chech|giữ|giu|đi|di|bám|bam|nhập|nhap|quay|lên|len|xuống|xuong|vào|vao|tới|toi|đến|den)\\s+[^·]+?\\s+(?:vào|vao|lên|len|qua|trên|tren|tới|toi|đến|den|theo)\\s+(.+)$", RegexOption.IGNORE_CASE),
            Regex("(?:^|\\s)(?:vào|vao|lên|len|theo|qua|trên|tren|hướng về|huong ve)\\s+(.+)$", RegexOption.IGNORE_CASE),
            Regex("(?:^|\\s)(?:đến|den)\\s+(.+)$", RegexOption.IGNORE_CASE)
        )

        val matched = patterns.firstNotNullOfOrNull { pattern ->
            pattern.find(bestCandidate)?.groupValues?.getOrNull(1)
        }

        val fallback = bestCandidate
            .replace(Regex("^(?:in|trong|sau)\\s+\\d+[\\.,]?\\d*\\s*(?:m|km|ft|mi)(?:\\s+nữa)?,?\\s*", RegexOption.IGNORE_CASE), "")
            .replace(Regex("^(?:turn|keep|bear|head|continue|go|rẽ|re|chếch|chech|giữ|giu|đi|di|bám|bam|quay|quẹo|queo)\\s+", RegexOption.IGNORE_CASE), "")
            .replace(Regex("^(?:sang|bên|ben|về|ve|làn|lan|đầu|dau|tiếp|tiep|tục|tuc|thẳng|thang)\\s+", RegexOption.IGNORE_CASE), "")
            .replace(Regex("^(?:left|right|straight|north|south|east|west|trái|trai|phải|phai)\\s*,?\\s*", RegexOption.IGNORE_CASE), "")

        return cleanStreet(matched ?: fallback)
    }

    private fun cleanStreet(value: String): String {
        val cleaned = stripEta(value)
            .replace(Regex("[·•].*$"), "")
            .replace(Regex("\\d+[\\.,]?\\d*\\s?(?:m|km|ft|mi)(?![\\p{L}\\d])", RegexOption.IGNORE_CASE), "")
            .replace(Regex("(?:arrive|arrived|ETA).*$", RegexOption.IGNORE_CASE), "")
            .replace(Regex("^\\s*(?:street|road|đường|duong)\\s+", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\s+"), " ")
            .trim(' ', ',', '.', '-', ':')
            .take(MAX_STREET)
        return if (isUiJunk(cleaned) || isPureDistanceOrMeta(cleaned)) "" else cleaned
    }

    private fun stripEta(value: String): String {
        return value
            .replace(Regex("(?:Arrive|Arrival|ETA|Dự kiến đến|Du kien den|Đến lúc|Den luc)\\s+\\d{1,2}:\\d{2}(?:\\s*(?:AM|PM|SA|CH))?", RegexOption.IGNORE_CASE), "")
            .replace(AMPM_TIME_REGEX, " ")
            .replace(H24_TIME_REGEX, " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun normalizeText(value: String): String {
        return value.replace('\n', ' ')
            .replace('\u00A0', ' ')
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun foldVietnamese(value: String): String {
        val normalized = Normalizer.normalize(value, Normalizer.Form.NFD)
        return normalized
            .replace(Regex("\\p{Mn}+"), "")
            .replace('\u0111', 'd')
            .replace('\u0110', 'D')
    }

    private val UI_JUNK_EXACT = setOf(
        "google maps", "maps", "navigation", "dan duong", "dieu huong",
        "dang dan duong", "navigating", "in navigation",
        "exit", "exit navigation", "thoat", "thoat dieu huong", "thoat dan duong",
        "mute", "unmute", "tat tieng", "bat tieng", "re-center", "dinh vi lai",
        "driving", "lai xe"
    )

    private val NON_NAV_PATTERNS = listOf(
        "downloading offline", "offline map", "ban do ngoai tuyen", "dang tai ban do",
        "sharing location", "chia se vi tri", "rate this place", "danh gia dia diem",
        "your timeline", "dong thoi gian"
    )

    private val DIRECTION_WORDS = listOf(
        "turn", "keep", "bear", "head", "continue", "straight", "u-turn",
        "roundabout", "rotary", "exit", "merge", "ramp", "fork", "arrive", "arrival",
        "slight", "sharp", "hard",
        "re trai", "re phai", "queo trai", "queo phai", "sang trai", "sang phai",
        "chech", "nga sang", "giu ben", "giu lan", "bam ben", "di ve ben",
        "di thang", "di tiep", "tiep tuc", "di ve huong", "huong ve",
        "quay dau", "vong xoay", "vong xuyen", "bung binh", "loi ra",
        "nhap lan", "nhap vao", "nga re", "den noi", "diem den", "da den"
    )

    private data class ParsedDistance(
        val meters: Int,
        val label: String
    )
}
