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

class PornOneProvider(
    private val context: Context,
    override val source: MediaSource
) : MediaProvider {

    private val desktopHeaders = mapOf(
        "User-Agent" to "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36",
        "Referer" to "https://pornone.com/",
        "Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
        "Accept-Language" to "en-US,en;q=0.9"
    )

    override suspend fun getCategories(): List<MediaCategory> {
        val parsed = runCatching {
            val html = HttpClient.fetchString("${source.baseUrl}/categories/", desktopHeaders)
            val doc = Jsoup.parse(html, source.baseUrl)
            doc.select("a.popbop[href]")
                .mapNotNull { el ->
                    val href = el.absUrl("href").substringBefore("?").substringBefore("#").trimEnd('/') + "/"
                    if (!href.startsWith(source.baseUrl)) return@mapNotNull null
                    val path = href.removePrefix(source.baseUrl).trim('/')
                    if (path.isBlank() || path.contains("/") || path in setOf("categories", "newest", "views", "rating", "search", "pornstars", "channels")) {
                        return@mapNotNull null
                    }
                    val title = el.selectFirst("p")?.text()?.trim()?.ifBlank { null }
                        ?: el.selectFirst(".catNameDrop")?.text()?.trim()?.ifBlank { null }
                        ?: el.selectFirst("img")?.attr("alt")?.removePrefix("Video category ")?.trim()
                        ?: ""
                    val clean = title.replace(Regex("""\s+"""), " ").trim()
                    if (clean.length in 2..36 && clean.any { it.isLetter() }) {
                        MediaCategory(id = path, title = clean, url = href)
                    } else null
                }
                .distinctBy { it.id }
                .distinctBy { it.title.lowercase() }
        }.onFailure {
            Log.w("PornOne", "getCategories failed: ${it.message}")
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
        // Prevent PornOne's `pref` cookie from leaking Gay/Shemale orientation into Straight feed
        HttpClient.clearCookiesForHost("pornone")
        if (category != null && orientation != ContentOrientation.STRAIGHT) {
            return search(category.title, orientation, safePage)
        }

        val sortSeg = when (sort) {
            SortOrder.NEWEST -> "newest"
            SortOrder.POPULAR -> "views"
            SortOrder.TOP_RATED -> "rating"
            SortOrder.DEFAULT -> ""
        }

        val url = when {
            category != null -> {
                val base = category.url.trimEnd('/')
                when {
                    sortSeg.isNotEmpty() && safePage > 1 -> "$base/$sortSeg/$safePage/"
                    sortSeg.isNotEmpty() -> "$base/$sortSeg/"
                    safePage > 1 -> "$base/$safePage/"
                    else -> "$base/"
                }
            }
            orientation == ContentOrientation.GAY -> {
                val base = "${source.baseUrl}/gay"
                when {
                    sortSeg.isNotEmpty() && safePage > 1 -> "$base/$sortSeg/$safePage/"
                    sortSeg.isNotEmpty() -> "$base/$sortSeg/"
                    safePage > 1 -> "$base/$safePage/"
                    else -> "$base/"
                }
            }
            orientation == ContentOrientation.TRANS -> {
                val base = "${source.baseUrl}/shemale"
                when {
                    sortSeg.isNotEmpty() && safePage > 1 -> "$base/$sortSeg/$safePage/"
                    sortSeg.isNotEmpty() -> "$base/$sortSeg/"
                    safePage > 1 -> "$base/$safePage/"
                    else -> "$base/"
                }
            }
            sort == SortOrder.NEWEST -> {
                if (safePage <= 1) "${source.baseUrl}/newest/" else "${source.baseUrl}/newest/$safePage/"
            }
            sort == SortOrder.TOP_RATED -> {
                if (safePage <= 1) "${source.baseUrl}/rating/" else "${source.baseUrl}/rating/$safePage/"
            }
            sort == SortOrder.POPULAR -> {
                if (safePage <= 1) "${source.baseUrl}/views/" else "${source.baseUrl}/views/$safePage/"
            }
            else -> {
                if (safePage <= 1) "${source.baseUrl}/" else "${source.baseUrl}/views/$safePage/"
            }
        }

        val html = HttpClient.fetchString(url, desktopHeaders)
        return parseVideos(html)
    }

    override suspend fun search(
        query: String,
        orientation: ContentOrientation,
        page: Int
    ): List<MediaItem> {
        HttpClient.clearCookiesForHost("pornone")
        val safePage = page.coerceAtLeast(1)
        val raw = query.trim()
        val oriented = when (orientation) {
            ContentOrientation.GAY -> if (raw.contains("gay", true)) raw else "$raw gay"
            ContentOrientation.TRANS -> if (raw.contains("trans", true) || raw.contains("shemale", true)) raw else "$raw shemale"
            ContentOrientation.STRAIGHT -> raw
        }
        val encoded = URLEncoder.encode(oriented, "UTF-8")
        val url = "${source.baseUrl}/search?q=$encoded&page=$safePage"
        val html = runCatching { HttpClient.fetchString(url, desktopHeaders) }.getOrNull().orEmpty()
        return parseVideos(html)
    }

    override suspend fun resolveStreams(item: MediaItem): List<StreamOption> {
        val html = runCatching { HttpClient.fetchString(item.pageUrl, desktopHeaders) }
            .onFailure { Log.w("PornOne", "page fetch failed: ${it.message}") }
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
                if (fullUrl.contains("preview", true) || fullUrl.contains("trailer", true) || fullUrl.contains("vcmdiawe.com", true)) {
                    return@forEach
                }
                val isHls = fullUrl.contains(".m3u8", true) || src.attr("type").contains("mpegurl", true)
                val qAttr = src.attr("label").ifBlank { src.attr("size") }.ifBlank { inferQuality(fullUrl) }
                val label = JsonUtils.normalizeQualityLabel(qAttr, isHls = isHls)
                streams.add(StreamOption(label, fullUrl, isHls = isHls, headers = streamHeaders))
            }

            if (streams.isEmpty()) {
                val unescaped = html.replace("\\/", "/")
                Regex("""(https?://[^\s"'<>]*pornone\.com[^\s"'<>]+\.(?:m3u8|mp4)(?:\?[^\s"'<>]*)?)""")
                    .findAll(unescaped)
                    .map { it.groupValues[1] }
                    .filter { !it.contains("preview", true) && !it.contains("trailer", true) }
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
        val wh = Regex("""_(\d{3,4})x(\d{3,4})_""").find(url)
        if (wh != null) {
            val h = wh.groupValues[2].toIntOrNull() ?: 0
            return when {
                h >= 2000 -> "2160"
                h >= 1400 -> "1440"
                h >= 1000 -> "1080"
                h >= 700 -> "720"
                h >= 400 -> "480"
                h >= 300 -> "360"
                else -> "240"
            }
        }
        val m = Regex("""[-_](2160|1440|1080|720|480|360|240)p""", RegexOption.IGNORE_CASE).find(url)
        return m?.groupValues?.get(1) ?: "HD"
    }

    private fun parseVideos(html: String): List<MediaItem> {
        if (html.isBlank()) return emptyList()
        val doc = Jsoup.parse(html, source.baseUrl)
        val items = mutableListOf<MediaItem>()

        doc.select("a.videocard[href]").forEach { card ->
            val pageUrl = card.absUrl("href").substringBefore("#")
            if (!pageUrl.startsWith("http")) return@forEach

            val img = card.selectFirst("img.thumbimg, img.imgvideo") ?: return@forEach
            val thumb = listOf(
                img.attr("data-src"),
                img.attr("data-original"),
                img.attr("src")
            ).map { it.trim() }
                .map { if (it.startsWith("//")) "https:$it" else it }
                .firstOrNull { url ->
                    url.startsWith("http") &&
                        !url.endsWith(".svg", true) &&
                        !url.endsWith(".gif", true) &&
                        !url.contains("spinner", true)
                }
                .orEmpty()

            val title = card.selectFirst("div.videotitle, .videotitle")?.text()?.trim()?.ifBlank { null }
                ?: img.attr("alt").trim().ifBlank { null }
                ?: card.attr("title").trim()

            if (title.isBlank() || thumb.isBlank()) return@forEach

            val vidId = img.attr("id").trim().ifBlank {
                Regex("""/(\d+)/?$""").find(pageUrl)?.groupValues?.get(1).orEmpty()
            }
            val duration = card.selectFirst("span.durlabel")?.text()?.trim()?.ifBlank { null }
            val isHd = card.selectFirst("img[alt*='HD'], img[src*='hd.svg']") != null

            items.add(
                MediaItem(
                    id = "${source.id}_${vidId.ifBlank { pageUrl.hashCode().toString() }}",
                    sourceId = source.id,
                    title = title,
                    thumbnailUrl = thumb,
                    previewVideoUrl = null,
                    pageUrl = pageUrl,
                    durationLabel = duration,
                    qualityLabel = if (isHd) "HD" else null
                )
            )
        }

        return items.distinctBy { it.id }
    }

    private fun fallbackCategories(): List<MediaCategory> = listOf(
        "amateur" to "Amateur",
        "anal" to "Anal",
        "asian" to "Asian",
        "bbw" to "BBW",
        "bdsm" to "BDSM",
        "big-ass" to "Big Ass",
        "big-cock" to "Big Cock",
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
        MediaCategory(id = slug, title = title, url = "${source.baseUrl}/$slug/")
    }
}
