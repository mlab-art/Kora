package com.kora.app.data.provider

import android.content.Context
import android.util.Log
import com.kora.app.data.network.HttpClient
import com.kora.app.data.network.JsonUtils
import com.kora.app.data.network.WebViewStreamSniffer
import com.kora.app.domain.model.ContentOrientation
import com.kora.app.domain.model.MediaCategory
import com.kora.app.domain.model.MediaItem
import com.kora.app.domain.model.MediaSource
import com.kora.app.domain.model.SortOrder
import com.kora.app.domain.model.StreamOption
import com.kora.app.domain.provider.MediaProvider
import org.jsoup.Jsoup
import java.net.URLEncoder

class PorntrexProvider(
    private val context: Context,
    override val source: MediaSource
) : MediaProvider {

    private val desktopHeaders = mapOf(
        "User-Agent" to "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36",
        "Referer" to "https://www.porntrex.com/",
        "Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
        "Accept-Language" to "en-US,en;q=0.9"
    )

    override suspend fun getCategories(): List<MediaCategory> {
        val parsed = runCatching {
            val html = HttpClient.fetchString("${source.baseUrl}/categories/", desktopHeaders)
            val doc = Jsoup.parse(html, source.baseUrl)
            doc.select("a.item[href*='/categories/'], div.list-categories a[href*='/categories/'], a[href*='/categories/']")
                .mapNotNull { el ->
                    val href = el.absUrl("href").substringBefore("?").substringBefore("#").trimEnd('/') + "/"
                    if (!href.contains("/categories/") || href.endsWith("/categories/")) return@mapNotNull null
                    val slug = href.substringAfter("/categories/").trimEnd('/')
                    if (slug.isBlank() || slug.contains("/")) return@mapNotNull null

                    val rawTitle = el.selectFirst(".title")?.text()?.trim()?.ifBlank { null }
                        ?: el.attr("title").trim().ifBlank { null }
                        ?: el.selectFirst("img")?.attr("alt")?.trim()?.ifBlank { null }
                        ?: el.ownText().trim()
                    val clean = rawTitle
                        .replace(Regex("""\s*\(\d[\d,\.]*\)\s*$"""), "")
                        .replace(Regex("""\s+\d[\d,\.]*\s*videos?$""", RegexOption.IGNORE_CASE), "")
                        .replace(Regex("""\s+"""), " ")
                        .trim()
                    if (clean.length in 2..32 &&
                        clean.any { it.isLetter() } &&
                        !clean.contains("all categories", true)
                    ) {
                        MediaCategory(id = slug, title = clean, url = href)
                    } else null
                }
                .distinctBy { it.id }
                .distinctBy { it.title.lowercase() }
        }.onFailure {
            Log.w("Porntrex", "getCategories failed: ${it.message}")
        }.getOrDefault(emptyList())

        if (parsed.size >= 10) return parsed

        return fallbackCategories()
    }

    override suspend fun getItems(
        category: MediaCategory?,
        sort: SortOrder,
        orientation: ContentOrientation,
        page: Int
    ): List<MediaItem> {
        val safePage = page.coerceAtLeast(1)
        if (category != null && orientation != ContentOrientation.STRAIGHT) {
            return search(category.title, orientation, safePage)
        }

        val base = when {
            category != null -> category.url.trimEnd('/')
            orientation == ContentOrientation.GAY -> "${source.baseUrl}/categories/gay"
            orientation == ContentOrientation.TRANS -> "${source.baseUrl}/categories/shemale"
            sort == SortOrder.NEWEST -> "${source.baseUrl}/latest-updates"
            sort == SortOrder.TOP_RATED -> "${source.baseUrl}/top-rated"
            sort == SortOrder.POPULAR -> "${source.baseUrl}/most-popular"
            else -> "${source.baseUrl}/most-popular"
        }

        val url = if (category != null) {
            val sortSegment = when (sort) {
                SortOrder.NEWEST -> "latest-updates"
                SortOrder.TOP_RATED -> "top-rated"
                SortOrder.POPULAR -> "most-popular"
                SortOrder.DEFAULT -> ""
            }
            when {
                sortSegment.isNotEmpty() && safePage > 1 -> "$base/$sortSegment/$safePage/"
                sortSegment.isNotEmpty() -> "$base/$sortSegment/"
                safePage > 1 -> "$base/$safePage/"
                else -> "$base/"
            }
        } else {
            if (safePage <= 1) "$base/" else "$base/$safePage/"
        }

        val html = HttpClient.fetchString(url, desktopHeaders)
        val items = parseVideos(html)
        if (items.isEmpty() && category != null && sort != SortOrder.DEFAULT) {
            val fallbackUrl = if (safePage <= 1) "$base/" else "$base/$safePage/"
            return parseVideos(runCatching { HttpClient.fetchString(fallbackUrl, desktopHeaders) }.getOrNull().orEmpty())
        }
        return items
    }

    override suspend fun search(
        query: String,
        orientation: ContentOrientation,
        page: Int
    ): List<MediaItem> {
        val safePage = page.coerceAtLeast(1)
        val raw = query.trim()
        val oriented = when (orientation) {
            ContentOrientation.GAY -> if (raw.contains("gay", true)) raw else "$raw gay"
            ContentOrientation.TRANS -> if (raw.contains("trans", true) || raw.contains("shemale", true)) raw else "$raw shemale"
            ContentOrientation.STRAIGHT -> raw
        }
        val slugQuery = URLEncoder.encode(oriented.replace(Regex("""\s+"""), "-"), "UTF-8")
        val url = if (safePage <= 1) {
            "${source.baseUrl}/search/$slugQuery/"
        } else {
            "${source.baseUrl}/search/$slugQuery/$safePage/"
        }
        val html = runCatching { HttpClient.fetchString(url, desktopHeaders) }.getOrNull().orEmpty()
        return parseVideos(html)
    }

    override suspend fun resolveStreams(item: MediaItem): List<StreamOption> {
        val html = runCatching { HttpClient.fetchString(item.pageUrl, desktopHeaders) }
            .onFailure { Log.w("Porntrex", "page fetch failed: ${it.message}") }
            .getOrNull().orEmpty()

        val streamHeaders = mapOf(
            "Referer" to item.pageUrl,
            "Origin" to source.baseUrl,
            "User-Agent" to desktopHeaders["User-Agent"]!!
        )

        val streams = mutableListOf<StreamOption>()
        if (html.isNotBlank()) {
            val licenseCode = Regex("""license_code\s*:\s*'([^']+)'""")
                .find(html)?.groupValues?.get(1).orEmpty()

            val keys = listOf(
                "video_url" to "video_url_text",
                "video_alt_url" to "video_alt_url_text",
                "video_alt_url2" to "video_alt_url2_text",
                "video_alt_url3" to "video_alt_url3_text",
                "video_alt_url4" to "video_alt_url4_text",
                "video_alt_url5" to "video_alt_url5_text"
            )

            for ((urlKey, labelKey) in keys) {
                val rawVal = Regex("""\b$urlKey\s*:\s*'([^']+)'""").find(html)?.groupValues?.get(1) ?: continue
                val rawLabel = Regex("""\b$labelKey\s*:\s*'([^']+)'""").find(html)?.groupValues?.get(1).orEmpty()
                val decoded = decodeKvsUrl(rawVal, licenseCode)
                if (decoded.startsWith("http") && !decoded.contains("trailer", true)) {
                    val isHls = decoded.contains(".m3u8", true)
                    val q = rawLabel.ifBlank { inferQuality(decoded) }
                    val label = JsonUtils.normalizeQualityLabel(q, isHls = isHls)
                    streams.add(StreamOption(label, decoded, isHls = isHls, headers = streamHeaders))
                }
            }

            if (streams.isEmpty()) {
                val unescaped = html.replace("\\/", "/")
                Regex("""(https?://[^\s"'<>]+/get_file/[^\s"'<>]+\.(?:mp4|m3u8)(?:/?\?[^\s"'<>]*)?/?)""")
                    .findAll(unescaped)
                    .map { it.groupValues[1] }
                    .filter { !it.contains("trailer", true) && !it.contains("preview", true) }
                    .distinct()
                    .forEach { url ->
                        val isHls = url.contains(".m3u8", true)
                        val label = JsonUtils.normalizeQualityLabel(inferQuality(url), isHls = isHls)
                        streams.add(StreamOption(label, url, isHls = isHls, headers = streamHeaders))
                    }
            }
        }

        val cleaned = streams
            .filter { it.url.startsWith("http") }
            .distinctBy { it.url }
            .sortedByDescending { JsonUtils.qualityRank(it.quality, it.isHls) }
        if (cleaned.isNotEmpty()) return cleaned

        return WebViewStreamSniffer.sniffStreams(context, item.pageUrl)
    }

    /**
     * Standard KVS kt_player URL de-obfuscation for `function/0/https://...` video URLs.
     */
    private fun decodeKvsUrl(rawUrl: String, licenseCode: String): String {
        val trimmed = rawUrl.trim()
        if (!trimmed.startsWith("function/0/")) return trimmed
        val stripped = trimmed.removePrefix("function/0/")
        if (licenseCode.isBlank()) return stripped

        return runCatching {
            val parts = stripped.split("/").toMutableList()
            if (parts.size < 7) return stripped
            val hash = parts[5]
            if (hash.length < 32) return stripped

            val digits = licenseCode.filter { it.isDigit() && it != '0' }
            if (digits.isEmpty()) return stripped

            val half = digits.length / 2
            val firstHalf = digits.substring(0, half).toLongOrNull() ?: return stripped
            val secondHalf = digits.substring(half).toLongOrNull() ?: return stripped
            val diffStr = kotlin.math.abs(firstHalf - secondHalf).toString()
            val doubled = (diffStr.toLongOrNull()?.times(4) ?: return stripped).toString()

            val seed = buildString {
                for (i in 0 until half.coerceAtMost(doubled.length)) {
                    for (j in 0 until 4) {
                        val a = digits[(i + j) % digits.length].digitToInt()
                        val b = doubled[i].digitToInt()
                        append((a + b) % 10)
                    }
                }
            }
            if (seed.length < 32) return stripped

            val chars = hash.substring(0, 32).toCharArray()
            for (i in 31 downTo 0) {
                var sum = i
                for (j in i until 32) {
                    sum += seed[j].digitToInt()
                }
                val swapIdx = sum % 32
                val tmp = chars[i]
                chars[i] = chars[swapIdx]
                chars[swapIdx] = tmp
            }

            parts[5] = String(chars) + hash.substring(32)
            parts.joinToString("/")
        }.getOrDefault(stripped)
    }

    private fun inferQuality(url: String): String {
        val m = Regex("""_(2160|1440|1080|720|480|360)p""", RegexOption.IGNORE_CASE).find(url)
        return m?.groupValues?.get(1) ?: "HD"
    }

    private fun parseVideos(html: String): List<MediaItem> {
        if (html.isBlank()) return emptyList()
        val doc = Jsoup.parse(html, source.baseUrl)
        val items = mutableListOf<MediaItem>()

        val cards = doc.select("div.video-item, article.video-item, div.item, div.video-preview-screen")
        cards.forEach { card ->
            val link = card.selectFirst("a[href*='/video/']") ?: return@forEach
            val pageUrl = link.absUrl("href").substringBefore("#")
            if (!pageUrl.startsWith("http")) return@forEach

            val img = card.selectFirst("img")
            val thumb = listOf(
                img?.attr("data-src"),
                img?.attr("data-original"),
                img?.attr("data-webp"),
                img?.attr("src")
            ).mapNotNull { it?.trim() }
                .map { if (it.startsWith("//")) "https:$it" else it }
                .firstOrNull { url ->
                    url.startsWith("http") &&
                        !url.startsWith("data:") &&
                        !url.contains("blank", true) &&
                        !url.endsWith(".gif", true)
                }
                .orEmpty()

            val title = card.selectFirst("p.inf a, .title a, .title, a.title")?.text()?.trim()?.ifBlank { null }
                ?: link.attr("title").trim().ifBlank { null }
                ?: img?.attr("alt")?.trim().orEmpty()

            if (title.isBlank() || thumb.isBlank()) return@forEach

            val preview = listOf(
                img?.attr("data-preview"),
                link.attr("data-preview"),
                card.selectFirst("video")?.attr("src")
            ).mapNotNull { it?.trim() }
                .map { if (it.startsWith("//")) "https:$it" else it }
                .firstOrNull { it.startsWith("http") }

            val duration = card.selectFirst("div.durations, .duration, .ico-fav-0 + span")?.text()?.trim()?.ifBlank { null }
            val quality = card.selectFirst(".quality, .hd-text-icon, .label-hd")?.text()?.trim()?.ifBlank { null } ?: "HD"

            items.add(
                MediaItem(
                    id = "${source.id}_${pageUrl.hashCode()}",
                    sourceId = source.id,
                    title = title,
                    thumbnailUrl = thumb,
                    previewVideoUrl = preview,
                    pageUrl = pageUrl,
                    durationLabel = duration,
                    qualityLabel = quality
                )
            )
        }

        return items.distinctBy { it.id }
    }

    private fun fallbackCategories(): List<MediaCategory> = listOf(
        "4k-porn" to "4K Ultra HD",
        "amateur" to "Amateur",
        "anal" to "Anal",
        "asian" to "Asian",
        "bbw" to "BBW",
        "big-ass" to "Big Ass",
        "big-dick" to "Big Dick",
        "big-tits" to "Big Tits",
        "blonde" to "Blonde",
        "blowjob" to "Blowjob",
        "brunette" to "Brunette",
        "creampie" to "Creampie",
        "cumshot" to "Cumshot",
        "ebony" to "Ebony",
        "fetish" to "Fetish",
        "gangbang" to "Gangbang",
        "hardcore" to "Hardcore",
        "interracial" to "Interracial",
        "japanese" to "Japanese",
        "latina" to "Latina",
        "lesbian" to "Lesbian",
        "massage" to "Massage",
        "mature" to "Mature",
        "milf" to "MILF",
        "pov" to "POV",
        "public" to "Public",
        "redhead" to "Redhead",
        "russian" to "Russian",
        "solo" to "Solo",
        "squirt" to "Squirt",
        "teen" to "Teen",
        "threesome" to "Threesome"
    ).map { (slug, title) ->
        MediaCategory(id = slug, title = title, url = "${source.baseUrl}/categories/$slug/")
    }
}
