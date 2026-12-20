package com.kora.app.domain.model

enum class SourceType {
    VIDEO,
    LIVE_CAM
}

data class MediaSource(
    val id: String,
    val name: String,
    val shortBadge: String,
    val baseUrl: String,
    val type: SourceType,
    val accentHex: Long,
    val secondaryHex: Long,
    val isCustom: Boolean = false
)

data class MediaCategory(
    val id: String,
    val title: String,
    val url: String
)

data class MediaItem(
    val id: String,
    val sourceId: String,
    val title: String,
    val thumbnailUrl: String,
    val previewVideoUrl: String? = null,
    val pageUrl: String,
    val durationLabel: String? = null,
    val qualityLabel: String? = null,
    val viewersCount: Int? = null,
    val isLive: Boolean = false
) {
    /**
     * Parses durationLabel ("12:34", "1:05:20", "8 min", "45 sec") into total seconds,
     * or returns null if unknown / live.
     */
    fun durationSeconds(): Int? {
        if (isLive) return null
        val raw = durationLabel?.trim()?.lowercase() ?: return null
        if (raw.isBlank()) return null

        // Format: H:MM:SS or MM:SS
        if (raw.contains(":")) {
            val parts = raw.split(":").mapNotNull { it.filter(Char::isDigit).toIntOrNull() }
            return when (parts.size) {
                2 -> parts[0] * 60 + parts[1]
                3 -> parts[0] * 3600 + parts[1] * 60 + parts[2]
                else -> null
            }
        }

        // Format: "12 min", "45 sec", "1h 20m"
        val hours = Regex("""(\d+)\s*(?:h|ч)""").find(raw)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        val mins = Regex("""(\d+)\s*(?:min|m|мин)""").find(raw)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        val secs = Regex("""(\d+)\s*(?:sec|s|сек)""").find(raw)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        val total = hours * 3600 + mins * 60 + secs
        return if (total > 0) total else null
    }
}

data class StreamOption(
    val quality: String,
    val url: String,
    val isHls: Boolean = false,
    val isWebEmbed: Boolean = false,
    val headers: Map<String, String> = emptyMap()
)

enum class SortOrder {
    DEFAULT,
    POPULAR,
    NEWEST,
    TOP_RATED
}

enum class ContentOrientation(val label: String) {
    STRAIGHT("Обычная"),
    GAY("Геи"),
    TRANS("Трансы")
}
