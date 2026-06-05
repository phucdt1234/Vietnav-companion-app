package com.yvii.vietnav.notification

object NavigationFormatter {
    private val DISTANCE_REGEX = Regex("(\\d+[\\.,]?\\d*)\\s?(km|m|ft|mi)", RegexOption.IGNORE_CASE)

    fun fromNotificationParts(parts: List<String>): String? {
        val cleaned = parts
            .map { normalizeText(it) }
            .filter { it.isNotBlank() }
            .distinct()
        if (cleaned.isEmpty()) return null

        val all = cleaned.joinToString(" ")
        val instruction = pickInstruction(cleaned)
        val direction = extractDirection(instruction, all)
        val distance = extractDistance(all)
        val street = extractStreet(instruction, all)
        val eta = extractEta(all)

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
        while (parts.size < 4) {
            parts.add("")
        }
        parts[1] = "--"
        return parts.take(4).joinToString("|")
    }

    fun distanceMeters(payload: String): Int {
        val distance = payload.split("|").getOrNull(1).orEmpty()
        return parseDistanceMatch(DISTANCE_REGEX.find(distance))?.meters ?: -1
    }

    private fun pickInstruction(parts: List<String>): String {
        val withoutEta = parts.map { stripEta(it) }.filter { it.isNotBlank() }
        return withoutEta.firstOrNull { looksLikeInstruction(it) }
            ?: withoutEta.firstOrNull()
            ?: ""
    }

    private fun looksLikeInstruction(text: String): Boolean {
        val lower = foldVietnamese(text).lowercase()
        return DIRECTION_WORDS.any { lower.contains(it) }
    }

    private fun extractDirection(instruction: String, all: String): String {
        val text = foldVietnamese("${stripEta(instruction)} ${stripEta(all)}").lowercase()
        return when {
            text.contains("take the 1st exit") || text.contains("take exit 1") ||
                text.contains("first exit") -> "ROUNDABOUT_EXIT_1"
            text.contains("take the 2nd exit") || text.contains("take exit 2") ||
                text.contains("second exit") -> "ROUNDABOUT_EXIT_2"
            text.contains("take the 3rd exit") || text.contains("take exit 3") ||
                text.contains("third exit") -> "ROUNDABOUT_EXIT_3"
            text.contains("fork left") -> "FORK_LEFT"
            text.contains("fork right") -> "FORK_RIGHT"
            text.contains("ramp left") || text.contains("take the ramp on the left") -> "RAMP_LEFT"
            text.contains("ramp right") || text.contains("take the ramp on the right") -> "RAMP_RIGHT"
            text.contains("merge") -> "MERGE"
            text.contains("sharp left") || text.contains("hard left") -> "SHARP_LEFT"
            text.contains("sharp right") || text.contains("hard right") -> "SHARP_RIGHT"
            text.contains("slight left") || text.contains("bear left") -> "SLIGHT_LEFT"
            text.contains("slight right") || text.contains("bear right") -> "SLIGHT_RIGHT"
            text.contains("roundabout") && text.contains("left") -> "ROUNDABOUT_LEFT"
            text.contains("roundabout") && text.contains("right") -> "ROUNDABOUT_RIGHT"
            text.contains("turn left") || text.contains("keep left") ||
                text.contains("re trai") -> "LEFT"
            text.contains("turn right") || text.contains("keep right") ||
                text.contains("re phai") -> "RIGHT"
            (text.contains("u-turn") || text.contains("make a u") ||
                text.contains("quay dau")) && text.contains("right") -> "UTURN_RIGHT"
            text.contains("u-turn") || text.contains("make a u") ||
                text.contains("quay dau") -> "UTURN_LEFT"
            text.contains("roundabout") || text.contains("vong xuyen") -> "ROUNDABOUT"
            text.contains("arrive") || text.contains("arrived") ||
                text.contains("den noi") -> "ARRIVE"
            text.contains("head north") || text.contains("head south") ||
                text.contains("head east") || text.contains("head west") ||
                text.contains("continue") || text.contains("go straight") ||
                text.contains("straight") || text.contains("di thang") -> "STRAIGHT"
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
        val unit = match.groupValues[2].lowercase()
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

    private fun extractEta(text: String): String {
        val arrive = Regex("\\b(?:Arrive|Arrival|ETA)\\s+(\\d{1,2}:\\d{2})\\b", RegexOption.IGNORE_CASE)
            .find(text)
            ?.groupValues
            ?.getOrNull(1)
        if (!arrive.isNullOrBlank()) return arrive

        return Regex("\\b(\\d{1,2}:\\d{2})\\b")
            .findAll(text)
            .map { it.groupValues[1] }
            .lastOrNull()
            ?: "--:--"
    }

    private fun extractStreet(instruction: String, all: String): String {
        val source = stripEta(instruction).ifBlank { stripEta(all) }
        val headMatch = Regex("\\bhead\\s+(north|south|east|west)\\b", RegexOption.IGNORE_CASE)
            .find(source)
            ?.value
        if (!headMatch.isNullOrBlank()) {
            return headMatch.replaceFirstChar { it.uppercase() }
        }

        val patterns = listOf(
            Regex("\\b(?:onto|on|toward|towards|to|via)\\s+(.+)$", RegexOption.IGNORE_CASE),
            Regex("\\b(?:vào|vao|đường|duong|đến|den)\\s+(.+)$", RegexOption.IGNORE_CASE)
        )

        val matched = patterns.firstNotNullOfOrNull { pattern ->
            pattern.find(source)?.groupValues?.getOrNull(1)
        }

        val fallback = source
            .replace(Regex("^in\\s+\\d+[\\.,]?\\d*\\s?(?:m|km|ft|mi),?\\s*", RegexOption.IGNORE_CASE), "")
            .replace(Regex("^(turn|keep|bear|head|continue|go|rẽ|re|đi|di|quay)\\s+", RegexOption.IGNORE_CASE), "")
            .replace(Regex("^(left|right|straight|north|south|east|west|trái|trai|phải|phai|thẳng|thang)\\s*", RegexOption.IGNORE_CASE), "")

        return cleanStreet(matched ?: fallback).ifBlank {
            if (extractDirection(instruction, all) == "STRAIGHT") "Straight" else "Continue"
        }
    }

    private fun cleanStreet(value: String): String {
        return stripEta(value)
            .replace(Regex("\\b\\d+[\\.,]?\\d*\\s?(?:m|km|ft|mi)\\b", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\b(?:arrive|arrived)\\b.*$", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\bETA\\b.*$", RegexOption.IGNORE_CASE), "")
            .replace(Regex("^\\s*(?:street|road|đường|duong)\\s+", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\s+"), " ")
            .trim(' ', ',', '.', '-')
            .take(42)
    }

    private fun stripEta(value: String): String {
        return value
            .replace(Regex("\\b(?:Arrive|Arrival|ETA)\\s+\\d{1,2}:\\d{2}\\b", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\b\\d{1,2}:\\d{2}\\b"), "")
            .trim()
    }

    private fun normalizeText(value: String): String {
        return value.replace('\n', ' ')
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun foldVietnamese(value: String): String {
        val normalized = java.text.Normalizer.normalize(value, java.text.Normalizer.Form.NFD)
        return normalized
            .replace(Regex("\\p{Mn}+"), "")
            .replace('\u0111', 'd')
            .replace('\u0110', 'D')
    }

    private val DIRECTION_WORDS = listOf(
        "turn", "keep", "bear", "head", "continue", "straight", "u-turn",
        "roundabout", "exit", "merge", "ramp", "fork", "arrive", "arrival", "eta",
        "slight", "sharp", "hard",
        "re trai", "re phai", "di thang", "quay dau"
    )

    private data class ParsedDistance(
        val meters: Int,
        val label: String
    )
}

