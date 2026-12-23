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

class TnaFlixProvider(
    private val context: Context,
    override val source: MediaSource
) : MediaProvider {

    private val desktopHeaders = mapOf(
        "User-Agent" to "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36",
        "Referer" to "https://www.tnaflix.com/",
        "Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
        "Accept-Language" to "en-US,en;q=0.9"
    )

    override suspend fun getCategories(): List<MediaCategory> {
        val parsed = runCatching {
            val html = HttpClient.fetchString("${source.baseUrl}/categories", desktopHeaders)
            val doc = Jsoup.parse(html, source.baseUrl)
            doc.select("div.category-item a[href]")
                .mapNotNull { el ->
                    val href = el.absUrl("href").substringBefore("?").substringBefore("#").trimEnd('/')
                    if (!href.startsWith(source.baseUrl) || href.contains("/video")) return@mapNotNull null
                    val rawTitle = el.ownText().trim().ifBlank {
                        el.text().replace(Regex("""\s+\d[\d.,]*[KMkm]?\s*$"""), "").trim()
                    }
                    val clean = rawTitle
                        .replace(Regex("""\s+Porn$""", RegexOption.IGNORE_CASE), "")
                        .replace(Regex("""\s+"""), " ")
                        .trim()
                    if (clean.length in 2..36 && clean.any { it.isLetter() }) {
                        val slug = href.substringAfterLast('/')
                        MediaCategory(id = slug, title = clean, url = href)
                    } else null
                }
                .distinctBy { it.id }
                .distinctBy { it.title.lowercase() }
        }.onFailure {
            Log.w("TNAFlix", "getCategories failed: ${it.message}")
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

        val url = when {
            category != null -> {
                val base = category.url.trimEnd('/')
                val sortSuffix = when (sort) {
                    SortOrder.NEWEST -> "most-recent"
                    SortOrder.TOP_RATED -> "top-rated"
                    SortOrder.POPULAR -> "most-viewed"
                    SortOrder.DEFAULT -> ""
                }
                when {
                    sortSuffix.isNotEmpty() -> "$base/$sortSuffix/$safePage"
                    safePage <= 1 -> base
                    else -> "$base/$safePage"
                }
            }
            orientation == ContentOrientation.GAY -> "${source.baseUrl}/gay-porn/$safePage"
            orientation == ContentOrientation.TRANS -> "${source.baseUrl}/shemale-porn/$safePage"
            sort == SortOrder.NEWEST -> "${source.baseUrl}/new/$safePage"
            sort == SortOrder.TOP_RATED -> "${source.baseUrl}/toprated/$safePage"
            sort == SortOrder.POPULAR -> "${source.baseUrl}/featured/$safePage"
            else -> "${source.baseUrl}/featured/$safePage"
        }

        val html = HttpClient.fetchString(url, desktopHeaders)
        val items = parseVideos(html)
        if (items.isEmpty() && category != null && sort != SortOrder.DEFAULT) {
            // Fallback to base category pagination if sort subpath isn't supported for this category
            val fallbackUrl = if (safePage <= 1) category.url.trimEnd('/') else "${category.url.trimEnd('/')}/$safePage"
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
        val encoded = URLEncoder.encode(oriented, "UTF-8")
        val url = "${source.baseUrl}/search.php?what=$encoded&page=$safePage"
        val html = runCatching { HttpClient.fetchString(url, desktopHeaders) }.getOrNull().orEmpty()
        return parseVideos(html)
    }

    override suspend fun resolveStreams(item: MediaItem): List<StreamOption> {
        val html = runCatching { HttpClient.fetchString(item.pageUrl, desktopHeaders) }
            .onFailure { Log.w("TNAFlix", "page fetch failed: ${it.message}") }
            .getOrNull().orEmpty()

        val streamHeaders = mapOf(
            "Referer" to item.pageUrl,
            "Origin" to source.baseUrl,
            "User-Agent" to desktopHeaders["User-Agent"]!!
        )

        val streams = mutableListOf<StreamOption>()
        if (html.isNotBlank()) {
            val doc = Jsoup.parse(html, source.baseUrl)
            doc.select("video source[src], source[type*='video'], source[type*='mpegurl']").forEach { src ->
                val rawUrl = src.attr("src").trim()
                val fullUrl = when {
                    rawUrl.startsWith("http") -> rawUrl
                    rawUrl.startsWith("//") -> "https:$rawUrl"
                    else -> return@forEach
                }
                if (fullUrl.contains("trailer.mp4", true) || fullUrl.contains("preview", true)) return@forEach
                val isHls = fullUrl.contains(".m3u8", true) || src.attr("type").contains("mpegurl", true)
                val sizeAttr = src.attr("size").ifBlank { src.attr("label") }.ifBlank { inferQuality(fullUrl) }
                val label = JsonUtils.normalizeQualityLabel(sizeAttr, isHls = isHls)
                streams.add(StreamOption(label, fullUrl, isHls = isHls, headers = streamHeaders))
            }

            if (streams.isEmpty()) {
                val unescaped = html.replace("\\/", "/")
                Regex("""(https?://[^\s"'<>]+\.(?:m3u8|mp4)(?:\?[^\s"'<>]*)?)""")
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

    private fun inferQuality(url: String): String {
        val m = Regex("""[-_](2160|1440|1080|720|480|360|240|144)p""", RegexOption.IGNORE_CASE).find(url)
        return m?.groupValues?.get(1) ?: "HD"
    }

    private fun parseVideos(html: String): List<MediaItem> {
        if (html.isBlank()) return emptyList()
        val doc = Jsoup.parse(html, source.baseUrl)
        val items = mutableListOf<MediaItem>()

        doc.select("div[data-vid]").forEach { card ->
            val vidId = card.attr("data-vid").trim()
            val link = card.selectFirst("a.video-thumb[href*='/video'], a[href*='/video']") ?: return@forEach
            val pageUrl = link.absUrl("href").substringBefore("#")
            if (!pageUrl.startsWith("http")) return@forEach

            val img = card.selectFirst("img")
            val thumb = listOf(
                img?.attr("data-src"),
                img?.attr("data-original"),
                img?.attr("src")
            ).mapNotNull { it?.trim() }
                .map { if (it.startsWith("//")) "https:$it" else it }
                .firstOrNull { url ->
                    url.startsWith("http") &&
                        !url.contains("placeholder", true) &&
                        !url.endsWith(".gif", true)
                }
                .orEmpty()

            val title = card.selectFirst("a.video-title")?.text()?.trim()?.ifBlank { null }
                ?: img?.attr("alt")?.trim()?.ifBlank { null }
                ?: link.attr("title").trim()

            if (title.isBlank() || thumb.isBlank()) return@forEach

            val preview = link.attr("data-trailer").trim().takeIf { it.startsWith("http") }
            val duration = card.selectFirst("div.video-duration, .video-duration")?.text()?.trim()?.ifBlank { null }
            val quality = card.selectFirst("div.max-quality, .max-quality")?.text()?.trim()?.ifBlank { null } ?: "HD"

            items.add(
                MediaItem(
                    id = "${source.id}_${vidId.ifBlank { pageUrl.hashCode().toString() }}",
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
        "amateur-porn" to "Amateur",
        "anal-porn" to "Anal",
        "asian-porn" to "Asian",
        "bbw-porn" to "BBW",
        "bdsm-porn" to "BDSM",
        "big-boobs-porn" to "Big Boobs",
        "big-butt-porn" to "Big Butt",
        "blonde-porn" to "Blonde",
        "blowjob-porn" to "Blowjob",
        "brunette-porn" to "Brunette",
        "creampie-porn" to "Creampie",
        "cumshot-porn" to "Cumshot",
        "ebony-porn" to "Ebony",
        "fetish-porn" to "Fetish",
        "gangbang-porn" to "Gangbang",
        "hardcore-porn" to "Hardcore",
        "interracial-porn" to "Interracial",
        "japanese-porn" to "Japanese",
        "latina-porn" to "Latina",
        "lesbian-porn" to "Lesbian",
        "massage-porn" to "Massage",
        "mature-porn" to "Mature",
        "milf-porn" to "MILF",
        "pov-porn" to "POV",
        "public-porn" to "Public",
        "redhead-porn" to "Redhead",
        "russian-porn" to "Russian",
        "solo-porn" to "Solo",
        "squirt-porn" to "Squirt",
        "teen-porn" to "Teen",
        "threesome-porn" to "Threesome"
    ).map { (slug, title) ->
        MediaCategory(id = slug, title = title, url = "${source.baseUrl}/$slug")
    }
}
