package com.kora.app.data.provider

import android.content.Context
import android.util.Log
import com.kora.app.data.network.HttpClient
import com.kora.app.data.network.WebViewStreamSniffer
import com.kora.app.domain.model.ContentOrientation
import com.kora.app.domain.model.MediaCategory
import com.kora.app.domain.model.MediaItem
import com.kora.app.domain.model.MediaSource
import com.kora.app.domain.model.SortOrder
import com.kora.app.domain.model.StreamOption
import com.kora.app.domain.provider.MediaProvider
import org.json.JSONObject
import org.jsoup.Jsoup
import java.net.URLEncoder

class SpankBangProvider(
    private val context: Context,
    override val source: MediaSource
) : MediaProvider {

    private val desktopHeaders = mapOf(
        "User-Agent" to "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36",
        "Referer" to "https://spankbang.com/",
        "Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
        "Accept-Language" to "en-US,en;q=0.9"
    )

    override suspend fun getCategories(): List<MediaCategory> {
        val parsed = runCatching {
            val html = HttpClient.fetchString("${source.baseUrl}/categories", desktopHeaders)
            val doc = Jsoup.parse(html, source.baseUrl)
            doc.select("a[href*='/category/']")
                .mapNotNull { el ->
                    val clone = el.clone()
                    clone.select("span.count, small, var").remove()
                    val title = clone.text().trim()
                        .ifBlank { el.selectFirst("span")?.text()?.trim().orEmpty() }
                        .replace(Regex("""\s+"""), " ")
                    val href = el.absUrl("href").substringBefore("?").substringBefore("#").trimEnd('/')
                    if (title.length in 2..28 && title.any { it.isLetter() } && href.contains("/category/")) {
                        MediaCategory(id = href, title = title, url = href)
                    } else null
                }
                .distinctBy { it.id }
                .distinctBy { it.title.lowercase() }
        }.onFailure {
            Log.w("SpankBang", "getCategories failed: ${it.message}")
        }.getOrDefault(emptyList())

        if (parsed.size >= 8) return parsed

        return listOf(
            "amateur" to "Amateur",
            "anal" to "Anal",
            "asian" to "Asian",
            "bbw" to "BBW",
            "big+ass" to "Big Ass",
            "big+tits" to "Big Tits",
            "blonde" to "Blonde",
            "blowjob" to "Blowjob",
            "brunette" to "Brunette",
            "creampie" to "Creampie",
            "ebony" to "Ebony",
            "gangbang" to "Gangbang",
            "hardcore" to "Hardcore",
            "hentai" to "Hentai",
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
            val url = "${source.baseUrl}/category/$slug"
            MediaCategory(id = url, title = title, url = url)
        }
    }

    override suspend fun getItems(
        category: MediaCategory?,
        sort: SortOrder,
        orientation: ContentOrientation,
        page: Int
    ): List<MediaItem> {
        val orientPrefix = when (orientation) {
            ContentOrientation.STRAIGHT -> ""
            ContentOrientation.GAY -> "/gay"
            ContentOrientation.TRANS -> "/transgender"
        }
        val url = when {
            category != null -> {
                val base = category.url.trimEnd('/')
                val sortQuery = when (sort) {
                    SortOrder.NEWEST -> "?o=new"
                    SortOrder.TOP_RATED -> "?o=top"
                    SortOrder.POPULAR -> "?o=trending"
                    SortOrder.DEFAULT -> ""
                }
                if (page <= 1) "$base/$sortQuery" else "$base/$page/$sortQuery"
            }
            sort == SortOrder.NEWEST -> "${source.baseUrl}$orientPrefix/new_videos/$page/"
            sort == SortOrder.TOP_RATED -> "${source.baseUrl}$orientPrefix/most_popular/$page/"
            else -> "${source.baseUrl}$orientPrefix/trending_videos/$page/"
        }
        val html = HttpClient.fetchString(url, desktopHeaders)
        return parseVideos(html)
    }

    override suspend fun search(
        query: String,
        orientation: ContentOrientation,
        page: Int
    ): List<MediaItem> {
        val oriented = when (orientation) {
            ContentOrientation.GAY -> "${query.trim()} gay"
            ContentOrientation.TRANS -> "${query.trim()} trans"
            ContentOrientation.STRAIGHT -> query.trim()
        }
        val encoded = URLEncoder.encode(oriented, "UTF-8")
        val url = "${source.baseUrl}/s/$encoded/$page/"
        val html = HttpClient.fetchString(url, desktopHeaders)
        return parseVideos(html)
    }

    override suspend fun resolveStreams(item: MediaItem): List<StreamOption> {
        val html = runCatching { HttpClient.fetchString(item.pageUrl, desktopHeaders) }
            .onFailure { Log.w("SpankBang", "resolveStreams fetch failed: ${it.message}") }
            .getOrNull().orEmpty()

        val streamHeaders = mapOf(
            "Referer" to item.pageUrl,
            "Origin" to source.baseUrl,
            "User-Agent" to desktopHeaders["User-Agent"]!!
        )

        val options = mutableListOf<StreamOption>()
        // Extract `var stream_data = { ... };`
        val streamDataRaw = Regex("""stream_data\s*=\s*(\{[\s\S]*?\})\s*;""").find(html)?.groupValues?.get(1)
        if (!streamDataRaw.isNullOrBlank()) {
            runCatching {
                // Convert single-quoted JS object literals to valid JSON
                val jsonLike = streamDataRaw.replace('\'', '"')
                val obj = JSONObject(jsonLike)
                val keys = listOf("4k" to "2160p", "1080p" to "1080p", "720p" to "720p", "480p" to "480p", "320p" to "360p", "240p" to "240p", "m3u8" to "HLS Auto")
                for ((key, label) in keys) {
                    val arr = obj.optJSONArray(key)
                    val url = arr?.optString(0).orEmpty().ifBlank { obj.optString(key) }.trim()
                    if (url.startsWith("http")) {
                        val isHls = key == "m3u8" || url.contains(".m3u8", ignoreCase = true)
                        options.add(
                            StreamOption(
                                quality = if (isHls) "Auto (HLS)" else "$label (MP4)",
                                url = url,
                                isHls = isHls,
                                headers = streamHeaders
                            )
                        )
                    }
                }
            }
        }

        if (options.isNotEmpty()) return options.distinctBy { it.url }

        // Fallback: direct <source src="..."> or m3u8/mp4 regex
        Regex("""(https?://[^\s"'<>]+\.(?:m3u8|mp4)(?:\?[^\s"'<>]*)?)""")
            .findAll(html)
            .map { it.groupValues[1] }
            .filter { !it.contains("preview", ignoreCase = true) && !it.contains("thumb", ignoreCase = true) }
            .distinct()
            .forEach { url ->
                val isHls = url.contains(".m3u8", ignoreCase = true)
                options.add(
                    StreamOption(
                        quality = if (isHls) "Auto (HLS)" else "MP4",
                        url = url,
                        isHls = isHls,
                        headers = streamHeaders
                    )
                )
            }

        if (options.isNotEmpty()) return options.distinctBy { it.url }
        return WebViewStreamSniffer.sniffStreams(context, item.pageUrl)
    }

    private fun parseVideos(html: String): List<MediaItem> {
        val doc = Jsoup.parse(html, source.baseUrl)
        val items = mutableListOf<MediaItem>()

        doc.select("div.video-item, div[data-testid='video-item']").forEach { card ->
            val link = card.selectFirst("a.thumb, a.n, a[href*='/video/']") ?: return@forEach
            val pageUrl = link.absUrl("href").substringBefore("#")
            if (!pageUrl.startsWith("http") || !pageUrl.contains("/video/")) return@forEach

            val img = card.selectFirst("img")
            val rawThumb = img?.attr("data-src")?.ifBlank { null }
                ?: img?.attr("src")?.ifBlank { null }
                ?: ""
            val thumb = when {
                rawThumb.startsWith("http") -> rawThumb
                rawThumb.startsWith("//") -> "https:$rawThumb"
                else -> ""
            }
            if (thumb.isBlank() || thumb.contains("blank.gif", ignoreCase = true)) return@forEach

            val rawPreview = img?.attr("data-preview")?.ifBlank { null }
                ?: card.attr("data-preview").ifBlank { null }
            val preview = when {
                rawPreview.isNullOrBlank() -> null
                rawPreview.startsWith("http") -> rawPreview
                rawPreview.startsWith("//") -> "https:$rawPreview"
                else -> null
            }

            val title = card.selectFirst("a.n")?.attr("title")?.ifBlank { null }
                ?: card.selectFirst("a.n")?.text()?.trim()?.ifBlank { null }
                ?: img?.attr("alt")?.trim()?.ifBlank { null }
                ?: link.attr("title").trim()
            if (title.isBlank()) return@forEach

            val duration = card.selectFirst("span.l, span.video-badge.l, [data-testid='video-item-length']")?.text()?.trim()
            val quality = card.selectFirst("span.h, span.video-badge.h")?.text()?.trim()?.uppercase()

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
}
