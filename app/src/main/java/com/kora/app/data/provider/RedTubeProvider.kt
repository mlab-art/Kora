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
import org.json.JSONObject
import org.jsoup.Jsoup
import java.net.URLEncoder

class RedTubeProvider(
    private val context: Context,
    override val source: MediaSource
) : MediaProvider {

    private val desktopHeaders = mapOf(
        "User-Agent" to "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36",
        "Referer" to "https://www.redtube.com/"
    )

    override suspend fun getCategories(): List<MediaCategory> {
        val raw = runCatching {
            HttpClient.fetchString("https://api.redtube.com/?data=redtube.Categories.getCategoriesList&output=json")
        }.getOrNull().orEmpty()
        if (raw.isNotBlank()) {
            val json = JSONObject(raw)
            val arr = json.optJSONArray("categories")
            if (arr != null && arr.length() > 0) {
                val result = mutableListOf<MediaCategory>()
                for (i in 0 until arr.length()) {
                    val catName = arr.optJSONObject(i)?.optString("category").orEmpty()
                    if (catName.isNotBlank()) {
                        val slug = catName.lowercase().replace(" ", "")
                        result.add(
                            MediaCategory(
                                id = slug,
                                title = catName.replaceFirstChar { it.uppercase() },
                                url = "${source.baseUrl}/redtube/$slug"
                            )
                        )
                    }
                }
                return result.distinctBy { it.id }
            }
        }
        return emptyList()
    }

    override suspend fun getItems(
        category: MediaCategory?,
        sort: SortOrder,
        orientation: ContentOrientation,
        page: Int
    ): List<MediaItem> {
        val sortParam = when (sort) {
            SortOrder.DEFAULT -> ""
            SortOrder.POPULAR -> "mostviewed"
            SortOrder.NEWEST -> "newest"
            SortOrder.TOP_RATED -> "rating"
        }
        val sortQuery = if (sortParam.isNotEmpty()) "sorting=$sortParam&" else ""
        val htmlUrl = when {
            category != null -> "${category.url}?${sortQuery}page=$page"
            orientation == ContentOrientation.GAY -> "${source.baseUrl}/redtube/gay?${sortQuery}page=$page"
            orientation == ContentOrientation.TRANS -> "${source.baseUrl}/redtube/transgender?${sortQuery}page=$page"
            sort == SortOrder.POPULAR -> "${source.baseUrl}/mostviewed?page=$page"
            sort == SortOrder.NEWEST -> "${source.baseUrl}/newest?page=$page"
            sort == SortOrder.TOP_RATED -> "${source.baseUrl}/top?page=$page"
            else -> "${source.baseUrl}/?page=$page"
        }

        val htmlItems = runCatching {
            parseHtmlVideos(HttpClient.fetchString(htmlUrl, desktopHeaders))
        }.getOrDefault(emptyList())

        if (htmlItems.isNotEmpty()) return htmlItems

        // Fallback to RedTube public API
        val ordering = when (sort) {
            SortOrder.DEFAULT, SortOrder.POPULAR -> "mostviewed"
            SortOrder.NEWEST -> "newest"
            SortOrder.TOP_RATED -> "rating"
        }
        val catParam = category?.title?.let { "&category=${URLEncoder.encode(it.lowercase(), "UTF-8")}" }.orEmpty()
        val apiUrl = "https://api.redtube.com/?data=redtube.Videos.searchVideos&output=json&thumbsize=big&ordering=$ordering&page=$page$catParam"
        return parseApiVideos(HttpClient.fetchString(apiUrl))
    }

    override suspend fun search(
        query: String,
        orientation: ContentOrientation,
        page: Int
    ): List<MediaItem> {
        val encoded = URLEncoder.encode(query.trim(), "UTF-8")
        val htmlUrl = when (orientation) {
            ContentOrientation.GAY -> "${source.baseUrl}/redtube/gay?search=$encoded&page=$page"
            ContentOrientation.TRANS -> "${source.baseUrl}/redtube/transgender?search=$encoded&page=$page"
            ContentOrientation.STRAIGHT -> "${source.baseUrl}/?search=$encoded&page=$page"
        }
        val htmlItems = runCatching {
            parseHtmlVideos(HttpClient.fetchString(htmlUrl, desktopHeaders))
        }.getOrDefault(emptyList())

        if (htmlItems.isNotEmpty()) return htmlItems

        val catParam = when (orientation) {
            ContentOrientation.GAY -> "&category=gay"
            ContentOrientation.TRANS -> "&category=transgender"
            ContentOrientation.STRAIGHT -> ""
        }
        val apiUrl = "https://api.redtube.com/?data=redtube.Videos.searchVideos&output=json&thumbsize=big&search=$encoded$catParam&page=$page"
        return parseApiVideos(HttpClient.fetchString(apiUrl))
    }

    override suspend fun resolveStreams(item: MediaItem): List<StreamOption> {
        val html = runCatching { HttpClient.fetchString(item.pageUrl, desktopHeaders) }.getOrNull().orEmpty()
        val streams = mutableListOf<StreamOption>()
        val streamHeaders = mapOf(
            "Referer" to item.pageUrl,
            "User-Agent" to desktopHeaders["User-Agent"]!!
        )

        val arrStr = JsonUtils.extractBalancedJsonArray(html, "mediaDefinition")
        if (arrStr != null) {
            runCatching {
                val arr = JSONArray(arrStr)
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val rawUrl = obj.optString("videoUrl").replace("\\/", "/")
                    val format = obj.optString("format")
                    val rawQuality = obj.opt("quality")?.toString().orEmpty()
                    if (rawUrl.isBlank()) continue

                    val fullUrl = when {
                        rawUrl.startsWith("http") -> rawUrl
                        rawUrl.startsWith("//") -> "https:$rawUrl"
                        rawUrl.startsWith("/") -> "https://www.redtube.com$rawUrl"
                        else -> continue
                    }

                    if (format.equals("mp4", true) && fullUrl.contains("/media/mp4")) {
                        runCatching {
                            val mp4Json = HttpClient.fetchString(fullUrl, desktopHeaders)
                            val mp4Arr = JSONArray(mp4Json)
                            for (j in 0 until mp4Arr.length()) {
                                val m = mp4Arr.optJSONObject(j) ?: continue
                                val directUrl = m.optString("videoUrl").replace("\\/", "/")
                                val q = m.opt("quality")?.toString().orEmpty()
                                if (directUrl.startsWith("http")) {
                                    val label = JsonUtils.normalizeQualityLabel(q, isHls = false)
                                    streams.add(StreamOption(label, directUrl, isHls = false, headers = streamHeaders))
                                }
                            }
                        }
                    } else if (format.equals("hls", true) && fullUrl.contains("/media/hls")) {
                        runCatching {
                            val hlsJson = HttpClient.fetchString(fullUrl, desktopHeaders)
                            val hlsArr = JSONArray(hlsJson)
                            for (j in 0 until hlsArr.length()) {
                                val m = hlsArr.optJSONObject(j) ?: continue
                                val directUrl = m.optString("videoUrl").replace("\\/", "/")
                                val q = m.opt("quality")?.toString().orEmpty()
                                if (directUrl.startsWith("http")) {
                                    val label = JsonUtils.normalizeQualityLabel(q, isHls = true)
                                    streams.add(StreamOption(label, directUrl, isHls = true, headers = streamHeaders))
                                }
                            }
                        }
                    } else if (fullUrl.contains(".m3u8")) {
                        val label = JsonUtils.normalizeQualityLabel(rawQuality, isHls = true)
                        streams.add(StreamOption(label, fullUrl, isHls = true, headers = streamHeaders))
                    } else if (fullUrl.contains(".mp4") && !fullUrl.contains("preview", true)) {
                        val label = JsonUtils.normalizeQualityLabel(rawQuality, isHls = false)
                        streams.add(StreamOption(label, fullUrl, isHls = false, headers = streamHeaders))
                    }
                }
            }
        }

        val cleaned = streams
            .filter { it.url.startsWith("http") && it.quality.isNotBlank() }
            .distinctBy { it.url }
            .sortedByDescending { JsonUtils.qualityRank(it.quality, it.isHls) }
        if (cleaned.isNotEmpty()) return cleaned
        return WebViewStreamSniffer.sniffStreams(context, item.pageUrl)
    }

    private fun parseHtmlVideos(html: String): List<MediaItem> {
        val doc = Jsoup.parse(html, source.baseUrl)
        val items = mutableListOf<MediaItem>()

        doc.select("li.videoblock_list, li.video_block, div.video_block_wrapper").forEach { block ->
            val link = block.selectFirst("a.video_link, a.video_title_text, a[href~='^/\\d+$']") ?: return@forEach
            val pageUrl = link.absUrl("href")
            if (!pageUrl.startsWith("http")) return@forEach

            val title = block.selectFirst("a.video_title_text, .video_title a")?.text()?.trim()
                ?.ifBlank { null }
                ?: link.attr("title").trim().ifBlank { null }
                ?: block.selectFirst("img")?.attr("alt")?.trim().orEmpty()

            val img = block.selectFirst("img")
            val thumb = listOf(
                img?.attr("data-thumb_url"),
                img?.attr("data-mediumthumb"),
                img?.attr("data-original"),
                img?.attr("data-src"),
                img?.attr("src")
            ).mapNotNull { it?.trim() }
                .map { if (it.startsWith("//")) "https:$it" else it }
                .firstOrNull { url ->
                    url.startsWith("http") &&
                        !url.contains("blank", true) &&
                        !url.contains("placeholder", true) &&
                        !url.contains("loader", true) &&
                        !url.contains("spacer", true) &&
                        !url.endsWith(".gif", true)
                }
                .orEmpty()

            if (title.isBlank() || thumb.isBlank()) return@forEach

            val preview = img?.attr("data-mediabook")?.takeIf { it.startsWith("http") }
            val duration = block.selectFirst("span.duration, .duration")?.text()?.trim()
            val quality = block.selectFirst(".hd-video-text, .hd_video")?.text()?.trim() ?: "HD"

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

    private fun parseApiVideos(raw: String): List<MediaItem> {
        val json = JSONObject(raw)
        val arr = json.optJSONArray("videos") ?: return emptyList()
        val list = mutableListOf<MediaItem>()
        for (i in 0 until arr.length()) {
            val video = arr.optJSONObject(i)?.optJSONObject("video") ?: continue
            val id = video.optString("video_id")
            val title = video.optString("title")
            val pageUrl = video.optString("url")
            val duration = video.optString("duration").takeIf { it.isNotBlank() }

            val thumbCandidate = video.optString("default_thumb").ifBlank {
                video.optString("thumb").ifBlank {
                    video.optJSONArray("thumbs")?.optJSONObject(0)?.optString("src").orEmpty()
                }
            }
            val thumb = when {
                thumbCandidate.startsWith("//") -> "https:$thumbCandidate"
                else -> thumbCandidate
            }

            if (id.isNotBlank() && pageUrl.isNotBlank()) {
                list.add(
                    MediaItem(
                        id = "${source.id}_$id",
                        sourceId = source.id,
                        title = title,
                        thumbnailUrl = thumb,
                        pageUrl = pageUrl,
                        durationLabel = duration,
                        qualityLabel = "HD"
                    )
                )
            }
        }
        return list
    }

    private fun qualityRank(label: String): Int = when {
        label.contains("2160") || label.contains("4K", true) -> 2160
        label.contains("1440") -> 1440
        label.contains("1080") -> 1080
        label.contains("720") -> 720
        label.contains("Auto", true) -> 600
        label.contains("480") -> 480
        label.contains("360") -> 360
        label.contains("240") -> 240
        else -> 500
    }
}
