package com.kora.app.data.provider

import android.content.Context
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
import org.json.JSONArray
import org.jsoup.Jsoup
import java.net.URLEncoder

class PornHubProvider(
    private val context: Context,
    override val source: MediaSource
) : MediaProvider {

    private val desktopHeaders = mapOf(
        "User-Agent" to "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36",
        "Referer" to "https://www.pornhub.com/",
        "Cookie" to "accessAgeDisclaimerPH=1; platform=pc"
    )

    override suspend fun getCategories(): List<MediaCategory> {
        val html = HttpClient.fetchString("${source.baseUrl}/categories", desktopHeaders)
        val doc = Jsoup.parse(html, source.baseUrl)
        return doc.select("a[href*='/video?c='], .category-wrapper a")
            .mapNotNull { el ->
                val cloned = el.clone()
                cloned.select("var, span, .count, .videoCount").remove()
                val rawTitle = el.attr("data-mxptext").trim()
                    .ifBlank { cloned.selectFirst("strong, h5, .categoryTitle")?.text()?.trim().orEmpty() }
                    .ifBlank { el.attr("title").trim() }
                    .ifBlank { el.selectFirst("img")?.attr("alt")?.trim().orEmpty() }
                    .ifBlank { el.attr("alt").trim() }
                    .ifBlank { cloned.ownText().trim() }
                    .ifBlank { cloned.text().trim() }
                val title = rawTitle
                    .replace(Regex("""\bporn\s+categor(?:y|ies)\b""", RegexOption.IGNORE_CASE), "")
                    .replace(Regex("""\s+"""), " ")
                    .trim()
                val href = el.absUrl("href")
                if (title.length in 2..32 &&
                    title.any { it.isLetter() } &&
                    href.contains("/video")
                ) {
                    MediaCategory(id = href, title = title, url = href)
                } else null
            }
            .distinctBy { it.id }
            .distinctBy { it.title.lowercase() }
    }

    override suspend fun getItems(
        category: MediaCategory?,
        sort: SortOrder,
        orientation: ContentOrientation,
        page: Int
    ): List<MediaItem> {
        val orderParam = when (sort) {
            SortOrder.DEFAULT -> null
            SortOrder.POPULAR -> "mv"
            SortOrder.NEWEST -> "cm"
            SortOrder.TOP_RATED -> "tr"
        }
        val orderQuery = orderParam?.let { "o=$it&" }.orEmpty()
        val url = when {
            category != null -> {
                val sep = if (category.url.contains("?")) "&" else "?"
                "${category.url}${sep}${orderQuery}page=$page"
            }
            orientation == ContentOrientation.GAY -> "${source.baseUrl}/gay/video?${orderQuery}page=$page"
            orientation == ContentOrientation.TRANS -> "${source.baseUrl}/transgender?${orderQuery}page=$page"
            else -> "${source.baseUrl}/video?${orderQuery}page=$page"
        }
        return parseVideos(HttpClient.fetchString(url, desktopHeaders))
    }

    override suspend fun search(
        query: String,
        orientation: ContentOrientation,
        page: Int
    ): List<MediaItem> {
        val encoded = URLEncoder.encode(query.trim(), "UTF-8")
        val url = when (orientation) {
            ContentOrientation.GAY -> "${source.baseUrl}/gay/video/search?search=$encoded&page=$page"
            ContentOrientation.TRANS -> "${source.baseUrl}/video/search?search=$encoded&filter_category=83&page=$page"
            ContentOrientation.STRAIGHT -> "${source.baseUrl}/video/search?search=$encoded&page=$page"
        }
        return parseVideos(HttpClient.fetchString(url, desktopHeaders))
    }

    override suspend fun resolveStreams(item: MediaItem): List<StreamOption> {
        var html = runCatching { HttpClient.fetchString(item.pageUrl, desktopHeaders) }.getOrNull().orEmpty()
        if (!html.contains("mediaDefinitions")) {
            kotlinx.coroutines.delay(450)
            html = runCatching { HttpClient.fetchString(item.pageUrl, desktopHeaders) }.getOrNull().orEmpty()
        }
        val streams = mutableListOf<StreamOption>()
        val streamHeaders = mapOf(
            "Referer" to item.pageUrl,
            "Origin" to "https://www.pornhub.com",
            "User-Agent" to desktopHeaders["User-Agent"]!!
        )
        val apiHeaders = desktopHeaders + mapOf(
            "Referer" to item.pageUrl,
            "Origin" to "https://www.pornhub.com",
            "Accept" to "application/json, text/plain, */*",
            "X-Requested-With" to "XMLHttpRequest"
        )

        val arrStr = JsonUtils.extractBalancedJsonArray(html, "mediaDefinitions")
        if (arrStr != null) {
            runCatching {
                val arr = JSONArray(arrStr)
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val videoUrl = obj.optString("videoUrl").replace("\\/", "/")
                    val format = obj.optString("format")
                    val rawQuality = obj.opt("quality")?.toString().orEmpty()

                    if (!videoUrl.startsWith("http") || WebViewStreamSniffer.isAdOrJunkUrl(videoUrl)) continue

                    // PornHub /media/mp4 or get_media returns a JSON array of direct MP4 qualities
                    if (format.equals("mp4", true) && (videoUrl.contains("/media/mp4") || videoUrl.contains("get_media"))) {
                        runCatching {
                            val mp4Json = HttpClient.fetchString(videoUrl, apiHeaders)
                            val mp4Arr = JSONArray(mp4Json)
                            for (j in 0 until mp4Arr.length()) {
                                val m = mp4Arr.optJSONObject(j) ?: continue
                                val directUrl = m.optString("videoUrl").replace("\\/", "/")
                                val q = m.opt("quality")?.toString().orEmpty()
                                if (directUrl.startsWith("http") &&
                                    !directUrl.contains("get_media") &&
                                    !WebViewStreamSniffer.isAdOrJunkUrl(directUrl)
                                ) {
                                    val label = JsonUtils.normalizeQualityLabel(q, isHls = false)
                                    streams.add(StreamOption(label, directUrl, isHls = false, headers = streamHeaders))
                                }
                            }
                        }
                    } else if (format.equals("hls", true) && videoUrl.contains("get_media")) {
                        runCatching {
                            val hlsJson = HttpClient.fetchString(videoUrl, apiHeaders)
                            val hlsArr = JSONArray(hlsJson)
                            for (j in 0 until hlsArr.length()) {
                                val m = hlsArr.optJSONObject(j) ?: continue
                                val directUrl = m.optString("videoUrl").replace("\\/", "/")
                                val q = m.opt("quality")?.toString().orEmpty()
                                if (directUrl.startsWith("http") && !WebViewStreamSniffer.isAdOrJunkUrl(directUrl)) {
                                    val label = JsonUtils.normalizeQualityLabel(q, isHls = true)
                                    streams.add(StreamOption(label, directUrl, isHls = true, headers = streamHeaders))
                                }
                            }
                        }
                    } else if (videoUrl.contains(".m3u8", ignoreCase = true)) {
                        val label = JsonUtils.normalizeQualityLabel(rawQuality, isHls = true)
                        streams.add(StreamOption(label, videoUrl, isHls = true, headers = streamHeaders))
                    } else if (videoUrl.contains(".mp4", ignoreCase = true)) {
                        val label = JsonUtils.normalizeQualityLabel(rawQuality, isHls = false)
                        streams.add(StreamOption(label, videoUrl, isHls = false, headers = streamHeaders))
                    }
                }
            }
        }

        val cleaned = streams
            .filter { it.url.startsWith("http") && it.quality.isNotBlank() && !WebViewStreamSniffer.isAdOrJunkUrl(it.url) }
            .distinctBy { it.url }
            .sortedByDescending { JsonUtils.qualityRank(it.quality, it.isHls) }

        if (cleaned.isNotEmpty()) return cleaned
        return WebViewStreamSniffer.sniffStreams(context, item.pageUrl)
    }

    private fun parseVideos(html: String): List<MediaItem> {
        val doc = Jsoup.parse(html, source.baseUrl)
        val items = mutableListOf<MediaItem>()

        val blocks = doc.select("li.pcVideoListItem, div.videoblock, li.videoBox, div.phimage")
        blocks.forEach { el ->
            val link = el.selectFirst("a[href*='view_video.php']") ?: return@forEach
            extractItemFromBlock(el, link)?.let { items.add(it) }
        }

        if (items.isEmpty()) {
            doc.select("a[href*='view_video.php']:has(img)").forEach { link ->
                extractItemFromBlock(link.parent() ?: link, link)?.let { items.add(it) }
            }
        }

        return items.distinctBy { it.pageUrl }
    }

    private fun extractItemFromBlock(
        container: org.jsoup.nodes.Element,
        link: org.jsoup.nodes.Element
    ): MediaItem? {
        val pageUrl = link.absUrl("href")
        if (!pageUrl.contains("view_video.php")) return null

        val title = container.selectFirst(".title a, span.title a")?.text()?.trim()
            ?.ifBlank { null }
            ?: link.attr("title").trim().ifBlank { null }
            ?: container.selectFirst("img")?.attr("alt")?.trim().orEmpty()

        val img = container.selectFirst("img") ?: link.selectFirst("img")
        val thumb = listOf(
            img?.attr("data-mediumthumb"),
            img?.attr("data-thumb_url"),
            img?.attr("data-src"),
            img?.attr("data-image"),
            img?.attr("src")
        ).firstOrNull { !it.isNullOrBlank() && it.startsWith("http") }.orEmpty()

        if (title.isBlank() || thumb.isBlank()) return null

        val preview = img?.attr("data-mediabook")?.takeIf { it.startsWith("http") }
        val duration = container.selectFirst(".duration, var.duration")?.text()?.trim()
        val quality = container.selectFirst(".hd-thumbnail")?.text()?.trim()

        return MediaItem(
            id = "${source.id}_${pageUrl.hashCode()}",
            sourceId = source.id,
            title = title,
            thumbnailUrl = thumb,
            previewVideoUrl = preview,
            pageUrl = pageUrl,
            durationLabel = duration,
            qualityLabel = quality
        )
    }
}
