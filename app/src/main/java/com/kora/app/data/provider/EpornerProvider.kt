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
import java.net.URLEncoder

class EpornerProvider(
    private val context: Context,
    override val source: MediaSource
) : MediaProvider {

    private val desktopHeaders = mapOf(
        "User-Agent" to "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36",
        "Referer" to "https://www.eporner.com/",
        "Accept" to "application/json, text/html, */*;q=0.8",
        "Accept-Language" to "en-US,en;q=0.9"
    )

    override suspend fun getCategories(): List<MediaCategory> = listOf(
        "4k-porn" to "4K Ultra HD",
        "60fps" to "60 FPS",
        "amateur" to "Amateur",
        "anal" to "Anal",
        "asian" to "Asian",
        "ass" to "Ass",
        "bbw" to "BBW",
        "bdsm" to "BDSM",
        "big-ass" to "Big Ass",
        "big-dick" to "Big Dick",
        "big-tits" to "Big Tits",
        "blonde" to "Blonde",
        "blowjob" to "Blowjob",
        "brunette" to "Brunette",
        "creampie" to "Creampie",
        "cumshot" to "Cumshot",
        "ebony" to "Ebony",
        "gangbang" to "Gangbang",
        "hardcore" to "Hardcore",
        "hentai" to "Hentai",
        "homemade" to "Homemade",
        "hq-porn" to "HQ Porn",
        "indian" to "Indian",
        "interracial" to "Interracial",
        "japanese" to "Japanese",
        "latina" to "Latina",
        "lesbian" to "Lesbian",
        "massage" to "Massage",
        "mature" to "Mature",
        "milf" to "MILF",
        "orgasm" to "Orgasm",
        "pov" to "POV",
        "public" to "Public",
        "redhead" to "Redhead",
        "russian" to "Russian",
        "solo" to "Solo",
        "squirt" to "Squirt",
        "teen" to "Teen",
        "threesome" to "Threesome",
        "vintage" to "Vintage"
    ).map { (slug, title) ->
        MediaCategory(id = slug, title = title, url = slug)
    }

    override suspend fun getItems(
        category: MediaCategory?,
        sort: SortOrder,
        orientation: ContentOrientation,
        page: Int
    ): List<MediaItem> {
        val order = when (sort) {
            SortOrder.NEWEST -> "latest"
            SortOrder.TOP_RATED -> "top-rated"
            SortOrder.POPULAR -> "most-popular"
            SortOrder.DEFAULT -> "top-weekly"
        }
        val gayFlag = when (orientation) {
            ContentOrientation.STRAIGHT -> 0
            ContentOrientation.GAY -> 2
            ContentOrientation.TRANS -> 1
        }
        val queryParts = buildList {
            category?.id?.takeIf { it.isNotBlank() }?.let { add(it.replace('-', ' ')) }
            if (orientation == ContentOrientation.TRANS) add("shemale")
        }
        val queryStr = if (queryParts.isEmpty()) "all" else queryParts.joinToString(" ")
        val encoded = URLEncoder.encode(queryStr, "UTF-8")
        val url = "${source.baseUrl}/api/v2/video/search/?query=$encoded&per_page=36&page=$page&thumbsize=big&order=$order&gay=$gayFlag&lq=1&format=json"
        val raw = HttpClient.fetchString(url, desktopHeaders)
        return parseApiVideos(raw)
    }

    override suspend fun search(
        query: String,
        orientation: ContentOrientation,
        page: Int
    ): List<MediaItem> {
        val gayFlag = when (orientation) {
            ContentOrientation.STRAIGHT -> 0
            ContentOrientation.GAY -> 2
            ContentOrientation.TRANS -> 1
        }
        val raw = query.trim()
        val hasTransHint = Regex("""\b(trans|shemale|tranny|ladyboy|tgirl|sissy|femboy|crossdress|ts)\b""", RegexOption.IGNORE_CASE)
            .containsMatchIn(raw)
        val q = if (orientation == ContentOrientation.TRANS && !hasTransHint) {
            "$raw shemale"
        } else {
            raw
        }
        suspend fun fetch(term: String): List<MediaItem> {
            val encoded = URLEncoder.encode(term, "UTF-8")
            val url = "${source.baseUrl}/api/v2/video/search/?query=$encoded&per_page=36&page=$page&thumbsize=big&order=most-popular&gay=$gayFlag&lq=1&format=json"
            return parseApiVideos(HttpClient.fetchString(url, desktopHeaders))
        }
        val primary = fetch(q)
        if (primary.isNotEmpty() || q == raw) return primary
        return fetch(raw)
    }

    override suspend fun resolveStreams(item: MediaItem): List<StreamOption> {
        val html = runCatching { HttpClient.fetchString(item.pageUrl, desktopHeaders) }
            .onFailure { Log.w("Eporner", "page fetch failed: ${it.message}") }
            .getOrNull().orEmpty()

        val streamHeaders = mapOf(
            "Referer" to item.pageUrl,
            "Origin" to source.baseUrl,
            "User-Agent" to desktopHeaders["User-Agent"]!!
        )

        val vid = Regex("""vid\s*[:=]\s*['"]([A-Za-z0-9]+)['"]""").find(html)?.groupValues?.get(1)
            ?: Regex("""/video-([A-Za-z0-9]+)/""").find(item.pageUrl)?.groupValues?.get(1)
            ?: item.id.removePrefix("${source.id}_").takeIf { it.isNotBlank() }

        val hexHash = Regex("""EP\.video\.player\.hash\s*=\s*['"]([0-9a-fA-F]{32})['"]""").find(html)?.groupValues?.get(1)
            ?: Regex("""hash\s*[:=]\s*['"]([0-9a-fA-F]{32})['"]""").find(html)?.groupValues?.get(1)

        if (!vid.isNullOrBlank() && !hexHash.isNullOrBlank()) {
            val base36Hash = calcBase36Hash(hexHash)
            val xhrUrl = "${source.baseUrl}/xhr/video/$vid?hash=$base36Hash&domain=www.eporner.com&fallback=false&embed=true&supportedFormats=hls,mp4"
            val xhrHeaders = desktopHeaders + mapOf(
                "Referer" to item.pageUrl,
                "X-Requested-With" to "XMLHttpRequest",
                "Accept" to "application/json, text/javascript, */*; q=0.01"
            )
            val xhrOptions = runCatching {
                val rawJson = HttpClient.fetchString(xhrUrl, xhrHeaders)
                parseXhrSources(rawJson, streamHeaders)
            }.onFailure {
                Log.w("Eporner", "xhr failed: ${it.message}")
            }.getOrDefault(emptyList())

            if (xhrOptions.isNotEmpty()) return xhrOptions
        }

        // Fallback: direct mp4/m3u8 links in HTML or WebView sniffer
        val direct = Regex("""(https?://[^\s"'<>]+\.(?:m3u8|mp4)(?:\?[^\s"'<>]*)?)""")
            .findAll(html)
            .map { it.groupValues[1] }
            .filter { !it.contains("thumb", true) && !it.contains("preview", true) }
            .distinct()
            .map { url ->
                val isHls = url.contains(".m3u8", true)
                StreamOption(
                    quality = if (isHls) "Auto (HLS)" else "MP4",
                    url = url,
                    isHls = isHls,
                    headers = streamHeaders
                )
            }
            .toList()
        if (direct.isNotEmpty()) return direct

        return WebViewStreamSniffer.sniffStreams(context, item.pageUrl)
    }

    private fun calcBase36Hash(hex32: String): String {
        val sb = StringBuilder()
        for (i in 0 until 32 step 8) {
            val chunk = hex32.substring(i, (i + 8).coerceAtMost(hex32.length))
            val value = chunk.toLong(16)
            sb.append(value.toString(36))
        }
        return sb.toString()
    }

    private fun parseXhrSources(rawJson: String, headers: Map<String, String>): List<StreamOption> {
        val json = JSONObject(rawJson)
        val sources = json.optJSONObject("sources") ?: return emptyList()
        val result = mutableListOf<StreamOption>()

        sources.optJSONObject("mp4")?.let { mp4Obj ->
            val keys = mp4Obj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val entry = mp4Obj.optJSONObject(key)
                val src = entry?.optString("src").orEmpty().trim()
                if (src.startsWith("http")) {
                    val label = entry?.optString("labelShort")?.ifBlank { key } ?: key
                    result.add(
                        StreamOption(
                            quality = "$label (MP4)",
                            url = src,
                            isHls = false,
                            headers = headers
                        )
                    )
                }
            }
        }

        sources.optJSONObject("hls")?.let { hlsObj ->
            val keys = hlsObj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val entry = hlsObj.optJSONObject(key)
                val src = entry?.optString("src").orEmpty().trim()
                if (src.startsWith("http")) {
                    result.add(
                        StreamOption(
                            quality = "Auto (HLS)",
                            url = src,
                            isHls = true,
                            headers = headers
                        )
                    )
                }
            }
        }

        return result.distinctBy { it.url }
    }

    private fun parseApiVideos(raw: String): List<MediaItem> {
        val json = JSONObject(raw)
        val videos = json.optJSONArray("videos") ?: return emptyList()
        val result = mutableListOf<MediaItem>()

        for (i in 0 until videos.length()) {
            val v = videos.optJSONObject(i) ?: continue
            val vid = v.optString("id").trim()
            val title = v.optString("title").trim()
            val pageUrl = v.optString("url").trim()
            if (vid.isBlank() || title.isBlank() || !pageUrl.startsWith("http")) continue

            val defaultThumb = v.optJSONObject("default_thumb")?.optString("src").orEmpty().trim()
            val fallbackThumb = v.optJSONArray("thumbs")?.optJSONObject(0)?.optString("src").orEmpty().trim()
            val thumb = defaultThumb.ifBlank { fallbackThumb }
            if (!thumb.startsWith("http")) continue

            val duration = v.optString("length_min").trim().ifBlank { null }
            val keywords = v.optString("keywords")
            val qualityBadge = when {
                title.contains("4K", true) || keywords.contains("4k", true) -> "4K"
                title.contains("1080", true) || keywords.contains("1080p", true) -> "1080p"
                else -> "HD"
            }

            result.add(
                MediaItem(
                    id = "${source.id}_$vid",
                    sourceId = source.id,
                    title = title,
                    thumbnailUrl = thumb,
                    pageUrl = pageUrl,
                    durationLabel = duration,
                    qualityLabel = qualityBadge
                )
            )
        }
        return result.distinctBy { it.id }
    }
}
