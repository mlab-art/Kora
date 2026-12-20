package com.kora.app.data.network

object JsonUtils {
    /**
     * Finds `"key"\s*:\s*[` and returns the balanced `[ ... ]` JSON array substring,
     * properly handling nested arrays and quoted strings.
     */
    fun extractBalancedJsonArray(text: String, key: String): String? {
        val pattern = Regex(""""?$key"?\s*:\s*\[""")
        val match = pattern.find(text) ?: return null
        val start = match.range.last // index of '['
        var depth = 0
        var inString = false
        var escaped = false

        for (i in start until text.length) {
            val c = text[i]
            if (inString) {
                if (escaped) {
                    escaped = false
                } else if (c == '\\') {
                    escaped = true
                } else if (c == '"') {
                    inString = false
                }
            } else {
                when (c) {
                    '"' -> inString = true
                    '[' -> depth++
                    ']' -> {
                        depth--
                        if (depth == 0) {
                            return text.substring(start, i + 1)
                        }
                    }
                }
            }
        }
        return null
    }

    fun normalizeQualityLabel(raw: String, isHls: Boolean): String {
        val cleaned = raw
            .replace("[", "")
            .replace("]", "")
            .replace("\"", "")
            .trim()

        if (cleaned.contains(",")) {
            return if (isHls) "Auto (HLS)" else "HD"
        }
        val digits = cleaned.filter { it.isDigit() }
        return when {
            cleaned.contains("4k", true) || digits == "2160" -> if (isHls) "4K (HLS)" else "4K"
            digits.isNotEmpty() && digits.toIntOrNull() in 144..2160 -> {
                if (isHls) "${digits}p (HLS)" else "${digits}p"
            }
            cleaned.isNotBlank() && !cleaned.equals("null", true) -> cleaned
            isHls -> "Auto (HLS)"
            else -> "HD"
        }
    }

    fun qualityRank(label: String, isHls: Boolean): Int {
        val base = when {
            label.contains("2160") || label.contains("4K", true) -> 2160
            label.contains("1440") -> 1440
            label.contains("1080") -> 1080
            label.contains("720") -> 720
            label.contains("Auto", true) -> 650
            label.contains("480") -> 480
            label.contains("360") -> 360
            label.contains("240") -> 240
            else -> 500
        }
        // Slightly prefer direct MP4 over HLS of the same resolution for instant ExoPlayer startup
        return if (isHls) base - 5 else base
    }
}
