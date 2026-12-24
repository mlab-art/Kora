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
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import org.jsoup.Jsoup
import java.net.URLEncoder

class XHamsterProvider(
    private val context: Context,
    override val source: MediaSource
) : MediaProvider {

    private val desktopHeaders = mapOf(
        "User-Agent" to "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36",
        "Referer" to "https://xhamster.com/",
        "Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8"
    )

    override suspend fun getCategories(): List<MediaCategory> {
        val html = HttpClient.fetchString("${source.baseUrl}/categories", desktopHeaders)
        val doc = Jsoup.parse(html, source.baseUrl)
        // Remove "Porn in your language" promo/language-filtered blocks so they don't clutter categories
        doc.select("[class*='language'], [data-role*='language']").remove()
        doc.select("h1, h2, h3, h4, div, span").forEach { heading ->
            if (heading.ownText().contains("porn in your language", ignoreCase = true)) {
                heading.parent()?.takeIf { it.select("a[href*='/categories/']").size <= 40 }?.remove()
            }
        }
        val excludedTitles = setOf(
            "all categories",
            "porn in your language",
            "in your language",
            "see all",
            "show more"
        )
        return doc.select("a[href*='/categories/']")
            .mapNotNull { el ->
                val clone = el.clone()
                clone.select("span, var, small, i, em").remove()
                val title = clone.text().trim()
                    .ifBlank { el.ownText().trim() }
                    .ifBlank { el.text().trim() }
                    .replace(Regex("""\s+"""), " ")
                val href = el.absUrl("href").substringBefore("?").substringBefore("#").trimEnd('/')
                val lower = title.lowercase()
                if (title.length in 2..28 &&
                    title.any { it.isLetter() } &&
                    href.contains("/categories/") &&
                    !href.endsWith("/categories") &&
                    excludedTitles.none { lower.contains(it) }
                ) {
                    MediaCategory(id = href, title = title, url = href)
                } else null
            }
            .distinctBy { it.id }
            .distinctBy { it.title.lowercase() }
    }

    private fun buildItemsUrl(
        category: MediaCategory?,
        sort: SortOrder,
        orientation: ContentOrientation,
        rawPage: Int
    ): String {
        val prefix = when (orientation) {
            ContentOrientation.STRAIGHT -> source.baseUrl
            ContentOrientation.GAY -> "${source.baseUrl}/gay"
            ContentOrientation.TRANS -> "${source.baseUrl}/shemale"
        }
        return when {
            category != null -> {
                val slug = category.url.trimEnd('/').substringAfter("/categories/", "")
                val base = if (slug.isNotBlank()) "$prefix/categories/$slug" else category.url.trimEnd('/')
                when (sort) {
                    SortOrder.NEWEST -> if (rawPage <= 1) "$base/newest" else "$base/newest/$rawPage"
                    SortOrder.TOP_RATED -> if (rawPage <= 1) "$base/best" else "$base/best/$rawPage"
                    SortOrder.DEFAULT, SortOrder.POPULAR -> if (rawPage <= 1) base else "$base/$rawPage"
                }
            }
            sort == SortOrder.NEWEST -> if (rawPage <= 1) "$prefix/newest" else "$prefix/newest/$rawPage"
            sort == SortOrder.TOP_RATED -> if (rawPage <= 1) "$prefix/best" else "$prefix/best/$rawPage"
            else -> if (rawPage <= 1) prefix else "$prefix/$rawPage"
        }
    }

    override suspend fun getItems(
        category: MediaCategory?,
        sort: SortOrder,
        orientation: ContentOrientation,
        page: Int
    ): List<MediaItem> = coroutineScope {
        // Prevent xHamster's x_content_preference_index cookie from overriding orientation
        HttpClient.clearCookiesForHost("xhamster")
        // xHamster pages mix in shorts/moments so a single page yields few videos after 5+ min filtering;
        // fetch 3 raw pages in parallel per logical page for a rich feed without extra latency.
        val p1 = (page - 1) * 3 + 1
        val p2 = p1 + 1
        val p3 = p1 + 2
        val d1 = async { runCatching { parseVideos(HttpClient.fetchString(buildItemsUrl(category, sort, orientation, p1), desktopHeaders)) }.getOrDefault(emptyList()) }
        val d2 = async { runCatching { parseVideos(HttpClient.fetchString(buildItemsUrl(category, sort, orientation, p2), desktopHeaders)) }.getOrDefault(emptyList()) }
        val d3 = async { runCatching { parseVideos(HttpClient.fetchString(buildItemsUrl(category, sort, orientation, p3), desktopHeaders)) }.getOrDefault(emptyList()) }
        val combined = (d1.await() + d2.await() + d3.await()).distinctBy { it.pageUrl }
        if (combined.isEmpty() && category != null && orientation != ContentOrientation.STRAIGHT) {
            return@coroutineScope search(category.title, orientation, page)
        }
        combined
    }

    override suspend fun search(
        query: String,
        orientation: ContentOrientation,
        page: Int
    ): List<MediaItem> {
        HttpClient.clearCookiesForHost("xhamster")
        val encoded = URLEncoder.encode(query.trim(), "UTF-8")
        val url = when (orientation) {
            ContentOrientation.GAY -> "${source.baseUrl}/gay/search/$encoded?page=$page"
            ContentOrientation.TRANS -> "${source.baseUrl}/shemale/search/$encoded?page=$page"
            ContentOrientation.STRAIGHT -> "${source.baseUrl}/search/$encoded?page=$page"
        }
        return parseVideos(HttpClient.fetchString(url, desktopHeaders))
    }

    override suspend fun resolveStreams(item: MediaItem): List<StreamOption> {
        var html = runCatching { HttpClient.fetchString(item.pageUrl, desktopHeaders) }.getOrNull().orEmpty()
        if (html.length < 1500) {
            kotlinx.coroutines.delay(500)
            html = runCatching { HttpClient.fetchString(item.pageUrl, desktopHeaders) }.getOrNull().orEmpty()
        }
        val unescaped = html.replace("\\/", "/")
        val streamHeaders = mapOf(
            "Referer" to item.pageUrl,
            "Origin" to "https://xhamster.com",
            "User-Agent" to desktopHeaders["User-Agent"]!!
        )
        val streams = mutableListOf<StreamOption>()

        // 1. Match quality-keyed MP4 map: "1080p":"https://...mp4"
        Regex(""""(2160p|1440p|1080p|720p|480p|360p|240p)"\s*:\s*"(https?://[^"]+\.mp4[^"]*)"""").findAll(unescaped).forEach { m ->
            val q = m.groupValues[1]
            val u = m.groupValues[2]
            if (!WebViewStreamSniffer.isAdOrJunkUrl(u)) {
                streams.add(StreamOption(q, u, isHls = false, headers = streamHeaders))
            }
        }

        // 2. Match xplayerSettings h264/mp4 objects: {"url":"https://...mp4","quality":"1080p"}
        Regex(""""url"\s*:\s*"(https?://[^"]+\.(?:mp4|m3u8)[^"]*)"[^\}]{0,160}"quality"\s*:\s*"([^"]+)"""").findAll(unescaped).forEach { m ->
            val u = m.groupValues[1]
            val q = m.groupValues[2]
            if (!WebViewStreamSniffer.isAdOrJunkUrl(u)) {
                val isHls = u.contains(".m3u8", true)
                streams.add(StreamOption(JsonUtils.normalizeQualityLabel(q, isHls), u, isHls = isHls, headers = streamHeaders))
            }
        }

        // 3. Match reverse key order: {"quality":"1080p",...,"url":"https://...mp4"}
        Regex(""""quality"\s*:\s*"([^"]+)"[^\}]{0,160}"url"\s*:\s*"(https?://[^"]+\.(?:mp4|m3u8)[^"]*)"""").findAll(unescaped).forEach { m ->
            val q = m.groupValues[1]
            val u = m.groupValues[2]
            if (!WebViewStreamSniffer.isAdOrJunkUrl(u)) {
                val isHls = u.contains(".m3u8", true)
                streams.add(StreamOption(JsonUtils.normalizeQualityLabel(q, isHls), u, isHls = isHls, headers = streamHeaders))
            }
        }

        // 4. Match HLS playlists inside xplayerSettings / page (filtering out ads/previews/storyboards)
        Regex("""https?://[^"'\s<>\\]+\.m3u8(?:\?[^"'\s<>\\]*)?""").findAll(unescaped).forEach { m ->
            val u = m.value
            if (!WebViewStreamSniffer.isAdOrJunkUrl(u)) {
                streams.add(StreamOption("Auto (HLS)", u, isHls = true, headers = streamHeaders))
            }
        }

        val cleaned = streams
            .distinctBy { it.url }
            .sortedByDescending { JsonUtils.qualityRank(it.quality, it.isHls) }

        if (cleaned.isNotEmpty()) return cleaned
        return WebViewStreamSniffer.sniffStreams(context, item.pageUrl)
    }

    private fun parseVideos(html: String): List<MediaItem> {
        val doc = Jsoup.parse(html, source.baseUrl)
        val items = mutableListOf<MediaItem>()

        doc.select("div[data-video-id], div.thumb-list__item, div.video-thumb").forEach { block ->
            val link = block.selectFirst("a.video-thumb__image-container, a[href*='/videos/']") ?: return@forEach
            val pageUrl = link.absUrl("href")
            if (!pageUrl.contains("/videos/")) return@forEach

            val title = block.selectFirst("a.video-thumb-info__name")?.text()?.trim()
                ?.ifBlank { null }
                ?: block.selectFirst("a[data-role='thumb-link'][title]")?.attr("title")?.trim()?.ifBlank { null }
                ?: block.selectFirst("img")?.attr("alt")?.trim().orEmpty()

            val img = block.selectFirst("img.thumb-image-container__image, img")
            val rawCandidates = listOfNotNull(
                img?.attr("data-src"),
                img?.attr("data-thumb"),
                img?.attr("data-original"),
                img?.attr("srcset")?.substringBefore(" "),
                block.selectFirst("source[type='image/jpeg']")?.attr("srcset")?.substringBefore(" "),
                block.selectFirst("source[type='image/webp']")?.attr("srcset")?.substringBefore(" "),
                img?.attr("src")
            ).map { raw ->
                val trimmed = raw.trim()
                if (trimmed.startsWith("//")) "https:$trimmed" else trimmed
            }.filter { url ->
                url.startsWith("http") &&
                    !url.contains("blank", true) &&
                    !url.contains("placeholder", true) &&
                    !url.contains("loader", true) &&
                    !url.contains("spacer", true) &&
                    !url.endsWith(".gif", true)
            }.map { url ->
                if (url.endsWith(".avif", true)) url.substringBeforeLast(".") + ".jpg" else url
            }

            val thumb = rawCandidates.firstOrNull { it.endsWith(".jpg", true) || it.endsWith(".jpeg", true) }
                ?: rawCandidates.firstOrNull()
                .orEmpty()

            if (title.isBlank() || thumb.isBlank()) return@forEach

            // Prefer H.264 MP4 fallback over AV1 preview (data-previewvideo is now .av1.mp4 which fails/stalls in ExoPlayer thumbnailer)
            val preview = block.selectFirst("a[data-previewvideo-fallback]")?.attr("data-previewvideo-fallback")
                ?.takeIf { it.startsWith("http") }
                ?: block.selectFirst("a[data-previewvideo]")?.attr("data-previewvideo")
                    ?.takeIf { it.startsWith("http") }
            val duration = block.selectFirst("div.thumb-image-container__duration, span[data-role='video-duration']")?.text()?.trim()
            val quality = if (block.selectFirst(".uhd-icon, [class*='4k']") != null) "4K" else "HD"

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
        return items.distinctBy { it.pageUrl }
    }
}
