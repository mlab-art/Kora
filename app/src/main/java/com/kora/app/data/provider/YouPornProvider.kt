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
import org.json.JSONArray
import org.jsoup.Jsoup
import java.net.URLEncoder

class YouPornProvider(
    private val context: Context,
    override val source: MediaSource
) : MediaProvider {

    private val desktopHeaders = mapOf(
        "User-Agent" to "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36",
        "Referer" to "https://www.youporn.com/",
        "Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
        "Accept-Language" to "en-US,en;q=0.9"
    )

    override suspend fun getCategories(): List<MediaCategory> {
        val parsed = runCatching {
            val html = HttpClient.fetchString("${source.baseUrl}/categories/", desktopHeaders)
            val doc = Jsoup.parse(html, source.baseUrl)
            doc.select("a.categoryBox[href*='/category/'], #categoryBoxWrapperAll a[href*='/category/']")
                .mapNotNull { el ->
                    val href = el.absUrl("href").substringBefore("?").substringBefore("#").trimEnd('/') + "/"
                    if (!href.contains("/category/") || href.endsWith("/category/")) return@mapNotNull null
                    val slug = href.substringAfter("/category/").trimEnd('/')
                    if (slug.isBlank() || slug.contains("/")) return@mapNotNull null

                    val ownTitle = el.selectFirst("p.tm_category_title")?.ownText()?.trim().orEmpty()
                    val candidate = ownTitle
                        .replace(Regex("""\s*\(\d[\d,\.]*\s*[KMkm]?\)\s*$"""), "")
                        .replace(Regex("""\s+\d[\d,\.]*\s*videos?\s*$""", RegexOption.IGNORE_CASE), "")
                        .replace(Regex("""\s+"""), " ")
                        .trim()
                        .takeIf { it.length in 2..32 && it.any(Char::isLetter) && !it.contains("videos", true) }

                    val title = candidate ?: formatYouPornSlug(slug)
                    MediaCategory(id = slug, title = title, url = href)
                }
                .distinctBy { it.id }
                .distinctBy { it.title.lowercase() }
        }.onFailure {
            Log.w("YouPorn", "getCategories failed: ${it.message}")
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
                    SortOrder.NEWEST -> "time/"
                    SortOrder.POPULAR -> "views/"
                    SortOrder.TOP_RATED -> "rating/"
                    SortOrder.DEFAULT -> ""
                }
                if (sortSuffix.isEmpty()) "$base/?page=$safePage" else "$base/$sortSuffix?page=$safePage"
            }
            orientation == ContentOrientation.GAY -> "${source.baseUrl}/gay/?page=$safePage"
            orientation == ContentOrientation.TRANS -> "${source.baseUrl}/category/transgender/?page=$safePage"
            sort == SortOrder.NEWEST -> "${source.baseUrl}/browse/time/?page=$safePage"
            sort == SortOrder.TOP_RATED -> "${source.baseUrl}/top_rated/?page=$safePage"
            sort == SortOrder.POPULAR -> "${source.baseUrl}/browse/views/?page=$safePage"
            else -> "${source.baseUrl}/browse/views/?page=$safePage"
        }

        val html = HttpClient.fetchString(url, desktopHeaders)
        return parseVideos(html)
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
            ContentOrientation.TRANS -> if (raw.contains("trans", true) || raw.contains("shemale", true)) raw else "$raw trans"
            ContentOrientation.STRAIGHT -> raw
        }
        val encoded = URLEncoder.encode(oriented, "UTF-8")
        val url = "${source.baseUrl}/search/?query=$encoded&page=$safePage"
        val html = runCatching { HttpClient.fetchString(url, desktopHeaders) }.getOrNull().orEmpty()
        return parseVideos(html)
    }

    override suspend fun resolveStreams(item: MediaItem): List<StreamOption> {
        val html = runCatching { HttpClient.fetchString(item.pageUrl, desktopHeaders) }
            .onFailure { Log.w("YouPorn", "page fetch failed: ${it.message}") }
            .getOrNull().orEmpty()

        val streams = mutableListOf<StreamOption>()
        val streamHeaders = mapOf(
            "Referer" to item.pageUrl,
            "Origin" to source.baseUrl,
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
                        rawUrl.startsWith("/") -> "${source.baseUrl}$rawUrl"
                        else -> continue
                    }

                    if (format.equals("mp4", true) && fullUrl.contains("/media/mp4")) {
                        fetchMediaEndpoint(fullUrl, isHls = false, streamHeaders, streams)
                    } else if (format.equals("hls", true) && fullUrl.contains("/media/hls")) {
                        fetchMediaEndpoint(fullUrl, isHls = true, streamHeaders, streams)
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

        // Direct fallback regex for /media/mp4 and /media/hls URLs if mediaDefinition wasn't extracted cleanly
        if (streams.isEmpty()) {
            val unescaped = html.replace("\\/", "/")
            Regex(""""videoUrl"\s*:\s*"(https://www\.youporn\.com/media/(?:mp4|hls)/\?s=[^"]+)"""")
                .findAll(unescaped)
                .map { it.groupValues[1] }
                .distinct()
                .forEach { apiUrl ->
                    val isHls = apiUrl.contains("/media/hls/")
                    fetchMediaEndpoint(apiUrl, isHls = isHls, streamHeaders, streams)
                }
        }

        val cleaned = streams
            .filter { it.url.startsWith("http") && it.quality.isNotBlank() }
            .distinctBy { it.url }
            .sortedByDescending { JsonUtils.qualityRank(it.quality, it.isHls) }
        if (cleaned.isNotEmpty()) return cleaned

        return WebViewStreamSniffer.sniffStreams(context, item.pageUrl)
    }

    private suspend fun fetchMediaEndpoint(
        apiUrl: String,
        isHls: Boolean,
        streamHeaders: Map<String, String>,
        out: MutableList<StreamOption>
    ) {
        runCatching {
            val jsonStr = HttpClient.fetchString(apiUrl, streamHeaders)
            val arr = JSONArray(jsonStr)
            for (j in 0 until arr.length()) {
                val m = arr.optJSONObject(j) ?: continue
                val directUrl = m.optString("videoUrl").replace("\\/", "/")
                val q = m.opt("quality")?.toString().orEmpty()
                if (directUrl.startsWith("http")) {
                    val label = JsonUtils.normalizeQualityLabel(q, isHls = isHls)
                    out.add(StreamOption(label, directUrl, isHls = isHls, headers = streamHeaders))
                }
            }
        }
    }

    private fun parseVideos(html: String): List<MediaItem> {
        if (html.isBlank()) return emptyList()
        val doc = Jsoup.parse(html, source.baseUrl)
        val items = mutableListOf<MediaItem>()

        doc.select(".video-box[data-video-id], article[data-video-id], div[data-video-id]").forEach { block ->
            val vidId = block.attr("data-video-id").trim()
            val link = block.selectFirst("a[href*='/watch/']") ?: return@forEach
            val pageUrl = link.absUrl("href").substringBefore("#")
            if (!pageUrl.startsWith("http")) return@forEach

            val img = block.selectFirst("img")
            val thumb = listOf(
                img?.attr("data-src"),
                img?.attr("data-poster"),
                img?.attr("data-original"),
                img?.attr("src")
            ).mapNotNull { it?.trim() }
                .map { if (it.startsWith("//")) "https:$it" else it }
                .firstOrNull { url ->
                    url.startsWith("http") &&
                        !url.startsWith("data:") &&
                        !url.contains("blank", true) &&
                        !url.contains("placeholder", true) &&
                        !url.endsWith(".gif", true)
                }
                .orEmpty()

            val title = block.selectFirst(".video-title, .video-box-title, a[data-testid='plw_video_title_link']")
                ?.text()?.trim()?.ifBlank { null }
                ?: block.attr("aria-label").trim().ifBlank { null }
                ?: img?.attr("alt")?.trim()?.ifBlank { null }
                ?: link.attr("title").trim()

            if (title.isBlank() || thumb.isBlank()) return@forEach

            val preview = img?.attr("data-mediabook")?.trim()?.takeIf { it.startsWith("http") }
            val duration = block.selectFirst("div.video-duration span, .tm_video_duration span, .video-duration")
                ?.text()?.trim()?.ifBlank { null }
            val isHd = block.selectFirst(".hd-icon, .icon-hd, .video-hd-icon") != null

            items.add(
                MediaItem(
                    id = "${source.id}_${vidId.ifBlank { pageUrl.hashCode().toString() }}",
                    sourceId = source.id,
                    title = title,
                    thumbnailUrl = thumb,
                    previewVideoUrl = preview,
                    pageUrl = pageUrl,
                    durationLabel = duration,
                    qualityLabel = if (isHd) "HD" else "HD"
                )
            )
        }

        return items.distinctBy { it.id }
    }

    private fun formatYouPornSlug(slug: String): String {
        val known = mapOf(
            "bbw" to "BBW",
            "bdsm" to "BDSM",
            "milf" to "MILF",
            "pov" to "POV",
            "dp" to "DP",
            "hd" to "HD",
            "vr" to "VR",
            "bigass" to "Big Ass",
            "bigdick" to "Big Dick",
            "bigtits" to "Big Tits",
            "smalltits" to "Small Tits",
            "oldyoung" to "Old & Young",
            "publicnudity" to "Public Nudity",
            "redhead" to "Redhead",
            "doublepenetration" to "Double Penetration",
            "handjob" to "Handjob",
            "footjob" to "Footjob",
            "blowjob" to "Blowjob",
            "deepthroat" to "Deepthroat",
            "gangbang" to "Gangbang",
            "cumshot" to "Cumshot",
            "creampie" to "Creampie",
            "hardcore" to "Hardcore",
            "interracial" to "Interracial",
            "roughsex" to "Rough Sex",
            "solomale" to "Solo Male",
            "solofemale" to "Solo Female",
            "roleplay" to "Roleplay",
            "stepfantasy" to "Step Fantasy",
            "college" to "College",
            "hentai" to "Hentai"
        )
        known[slug.lowercase()]?.let { return it }
        return slug.replace('-', ' ').replace('_', ' ')
            .split(' ')
            .filter { it.isNotBlank() }
            .joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }
    }

    private fun fallbackCategories(): List<MediaCategory> = listOf(
        "amateur" to "Amateur",
        "anal" to "Anal",
        "asian" to "Asian",
        "bbw" to "BBW",
        "bigass" to "Big Ass",
        "bigdick" to "Big Dick",
        "bigtits" to "Big Tits",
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
        MediaCategory(id = slug, title = title, url = "${source.baseUrl}/category/$slug/")
    }
}
