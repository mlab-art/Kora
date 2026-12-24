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

class XGroovyProvider(
    private val context: Context,
    override val source: MediaSource
) : MediaProvider {

    private val desktopHeaders = mapOf(
        "User-Agent" to "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36",
        "Referer" to "https://xgroovy.com/",
        "Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
        "Accept-Language" to "en-US,en;q=0.9"
    )

    override suspend fun getCategories(): List<MediaCategory> {
        val parsed = runCatching {
            val html = HttpClient.fetchString("${source.baseUrl}/", desktopHeaders)
            val doc = Jsoup.parse(html, source.baseUrl)
            doc.select("a[href*='/categories/']")
                .mapNotNull { el ->
                    val href = el.absUrl("href").substringBefore("?").substringBefore("#").trimEnd('/') + "/"
                    if (!href.startsWith("${source.baseUrl}/categories/")) return@mapNotNull null
                    val slug = href.removePrefix("${source.baseUrl}/categories/").trim('/')
                    if (slug.isBlank() || slug.contains("/")) return@mapNotNull null
                    val title = el.ownText().trim().ifBlank { el.text().trim() }
                        .replace(Regex("""\s+"""), " ")
                    if (title.length in 2..32 && title.any { it.isLetter() } && !title.contains("all categories", true)) {
                        MediaCategory(id = slug, title = title, url = href)
                    } else null
                }
                .distinctBy { it.id }
                .distinctBy { it.title.lowercase() }
        }.onFailure {
            Log.w("XGroovy", "getCategories failed: ${it.message}")
        }.getOrDefault(emptyList())

        if (parsed.size >= 10) return parsed

        return fallbackCategories()
    }

    private fun orientationPrefix(orientation: ContentOrientation): String = when (orientation) {
        ContentOrientation.STRAIGHT -> source.baseUrl
        ContentOrientation.GAY -> "${source.baseUrl}/gay"
        ContentOrientation.TRANS -> "${source.baseUrl}/shemale"
    }

    override suspend fun getItems(
        category: MediaCategory?,
        sort: SortOrder,
        orientation: ContentOrientation,
        page: Int
    ): List<MediaItem> {
        val safePage = page.coerceAtLeast(1)
        HttpClient.clearCookiesForHost("xgroovy")
        val prefix = orientationPrefix(orientation)

        val url = when {
            category != null -> {
                val slug = category.id.trim('/')
                val base = "$prefix/categories/$slug"
                val sortQuery = when (sort) {
                    SortOrder.NEWEST -> "?sort=new"
                    SortOrder.POPULAR -> "?sort=views"
                    SortOrder.TOP_RATED -> "?sort=top"
                    SortOrder.DEFAULT -> ""
                }
                if (safePage <= 1) "$base/$sortQuery" else "$base/$safePage/$sortQuery"
            }
            sort == SortOrder.NEWEST -> {
                if (safePage <= 1) "$prefix/new/" else "$prefix/new/$safePage/"
            }
            sort == SortOrder.TOP_RATED -> {
                if (safePage <= 1) "$prefix/best/" else "$prefix/best/$safePage/"
            }
            sort == SortOrder.POPULAR -> {
                if (safePage <= 1) "$prefix/best/" else "$prefix/best/$safePage/"
            }
            else -> {
                if (safePage <= 1) "$prefix/" else "$prefix/new/$safePage/"
            }
        }

        val html = runCatching { HttpClient.fetchString(url, desktopHeaders) }.getOrNull().orEmpty()
        val items = parseVideos(html)
        if (items.isEmpty() && category != null && orientation != ContentOrientation.STRAIGHT) {
            return search(category.title, orientation, safePage)
        }
        return items
    }

    override suspend fun search(
        query: String,
        orientation: ContentOrientation,
        page: Int
    ): List<MediaItem> {
        val safePage = page.coerceAtLeast(1)
        HttpClient.clearCookiesForHost("xgroovy")
        val prefix = orientationPrefix(orientation)
        val slugQuery = URLEncoder.encode(query.trim().replace(Regex("""\s+"""), "-"), "UTF-8")
        val url = if (safePage <= 1) {
            "$prefix/search/$slugQuery/"
        } else {
            "$prefix/search/$slugQuery/$safePage/"
        }
        val html = runCatching { HttpClient.fetchString(url, desktopHeaders) }.getOrNull().orEmpty()
        return parseVideos(html)
    }

    override suspend fun resolveStreams(item: MediaItem): List<StreamOption> {
        val html = runCatching { HttpClient.fetchString(item.pageUrl, desktopHeaders) }
            .onFailure { Log.w("XGroovy", "page fetch failed: ${it.message}") }
            .getOrNull().orEmpty()

        val streamHeaders = mapOf(
            "Referer" to item.pageUrl,
            "Origin" to source.baseUrl,
            "User-Agent" to desktopHeaders["User-Agent"]!!
        )

        val streams = mutableListOf<StreamOption>()
        if (html.isNotBlank()) {
            val doc = Jsoup.parse(html, source.baseUrl)
            doc.select("video source[src], source[id^='video_source'], source[type*='video'], source[type*='mpegurl']").forEach { src ->
                val rawUrl = src.attr("src").trim()
                val fullUrl = when {
                    rawUrl.startsWith("http") -> rawUrl
                    rawUrl.startsWith("//") -> "https:$rawUrl"
                    else -> return@forEach
                }
                if (fullUrl.contains("preview", true) || fullUrl.contains("trailer", true)) return@forEach
                val isHls = fullUrl.contains(".m3u8", true) || src.attr("type").contains("mpegurl", true)
                val qAttr = src.attr("title").ifBlank { src.attr("label") }.ifBlank { inferQuality(fullUrl) }
                val label = JsonUtils.normalizeQualityLabel(qAttr, isHls = isHls)
                streams.add(StreamOption(label, fullUrl, isHls = isHls, headers = streamHeaders))
            }

            if (streams.isEmpty()) {
                val unescaped = html.replace("\\/", "/")
                Regex("""(https?://[^\s"'<>]+/get_file/[^\s"'<>]+\.(?:mp4|m3u8)(?:/?\?[^\s"'<>]*)?/?)""")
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
        val m = Regex("""_(2160|1440|1080|720|480|360|240)p""", RegexOption.IGNORE_CASE).find(url)
        return m?.groupValues?.get(1) ?: "480"
    }

    private fun normalizeDuration(raw: String?): String? {
        val text = raw?.trim()?.ifBlank { null } ?: return null
        if (text.contains(":")) return text
        val minMatch = Regex("""(\d+)\s*min""", RegexOption.IGNORE_CASE).find(text)
        if (minMatch != null) {
            return "${minMatch.groupValues[1]}:00"
        }
        val secMatch = Regex("""(\d+)\s*sec""", RegexOption.IGNORE_CASE).find(text)
        if (secMatch != null) {
            val s = secMatch.groupValues[1].toIntOrNull() ?: 0
            return "0:${s.toString().padStart(2, '0')}"
        }
        return text
    }

    private fun parseVideos(html: String): List<MediaItem> {
        if (html.isBlank()) return emptyList()
        val doc = Jsoup.parse(html, source.baseUrl)
        val items = mutableListOf<MediaItem>()

        doc.select("div.item[data-video-id], div.list-videos div.item").forEach { card ->
            val link = card.selectFirst("a[href*='/videos/']") ?: return@forEach
            val pageUrl = link.absUrl("href").substringBefore("#")
            if (!pageUrl.startsWith("http")) return@forEach

            val vidId = card.attr("data-video-id").trim()
            val img = card.selectFirst("img.thumb, img")
            val thumb = listOf(
                img?.attr("data-jpg"),
                img?.attr("data-src"),
                img?.attr("data-original"),
                img?.attr("src")
            ).mapNotNull { it?.trim() }
                .map { if (it.startsWith("//")) "https:$it" else it }
                .firstOrNull { url ->
                    url.startsWith("http") &&
                        !url.startsWith("data:") &&
                        !url.endsWith(".gif", true) &&
                        !url.endsWith(".svg", true)
                }
                .orEmpty()

            val title = card.selectFirst("strong.title, .title")?.text()?.trim()?.ifBlank { null }
                ?: img?.attr("alt")?.trim()?.ifBlank { null }
                ?: link.attr("title").trim()

            if (title.isBlank() || thumb.isBlank()) return@forEach

            val preview = img?.attr("data-preview")?.trim()?.takeIf { it.startsWith("http") }
            val duration = normalizeDuration(card.selectFirst("div.duration, .duration")?.text())
            val quality = card.selectFirst("span.item-quality span, .item-quality")?.text()?.trim()?.ifBlank { null } ?: "HD"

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
        "amateur" to "Amateur",
        "anal" to "Anal",
        "asian" to "Asian",
        "bbw" to "BBW",
        "big-ass" to "Big Ass",
        "big-cock" to "Big Cock",
        "big-tits" to "Big Tits",
        "blonde" to "Blonde",
        "blowjob" to "Blowjob",
        "brunette" to "Brunette",
        "creampie" to "Creampie",
        "cuckold" to "Cuckold",
        "cumshot" to "Cumshot",
        "ebony" to "Ebony",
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
        "rough" to "Rough",
        "russian" to "Russian",
        "solo" to "Solo",
        "squirt" to "Squirt",
        "teens" to "Teens",
        "threesome" to "Threesome"
    ).map { (slug, title) ->
        MediaCategory(id = slug, title = title, url = "${source.baseUrl}/categories/$slug/")
    }
}
