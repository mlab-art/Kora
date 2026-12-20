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
import org.jsoup.Jsoup
import java.net.URLEncoder

class CrocoTubeProvider(
    private val context: Context,
    override val source: MediaSource
) : MediaProvider {

    private val desktopHeaders = mapOf(
        "User-Agent" to "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36",
        "Referer" to "https://crocotube.com/",
        "Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
        "Accept-Language" to "en-US,en;q=0.9"
    )

    override suspend fun getCategories(): List<MediaCategory> {
        val parsed = runCatching {
            val html = HttpClient.fetchString("${source.baseUrl}/categories/", desktopHeaders)
            val doc = Jsoup.parse(html, source.baseUrl)
            doc.select("a.ct-category-thumb, a[href*='/categories/']")
                .mapNotNull { el ->
                    val href = el.absUrl("href").substringBefore("?").substringBefore("#").trimEnd('/') + "/"
                    if (!href.contains("/categories/") || href.endsWith("/categories/")) return@mapNotNull null
                    val title = el.selectFirst("span")?.text()?.trim()?.ifBlank { null }
                        ?: el.selectFirst("img")?.attr("alt")?.trim()?.ifBlank { null }
                        ?: el.ownText().trim()
                    val clean = title.replace(Regex("""\s+"""), " ")
                    if (clean.length in 2..28 && clean.any { it.isLetter() } && !clean.contains("all categories", true)) {
                        MediaCategory(id = href, title = clean, url = href)
                    } else null
                }
                .distinctBy { it.id }
                .distinctBy { it.title.lowercase() }
        }.onFailure {
            Log.w("CrocoTube", "getCategories failed: ${it.message}")
        }.getOrDefault(emptyList())

        if (parsed.size >= 10) return parsed

        return listOf(
            "amateur" to "Amateur",
            "anal" to "Anal",
            "asian" to "Asian",
            "bbw" to "BBW",
            "big-ass" to "Big Ass",
            "big-tits" to "Big Tits",
            "blonde" to "Blonde",
            "blowjob" to "Blowjob",
            "brunette" to "Brunette",
            "creampie" to "Creampie",
            "cum" to "Cum",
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
            "russian" to "Russian",
            "solo" to "Solo",
            "squirt" to "Squirt",
            "teen" to "Teen",
            "threesome" to "Threesome"
        ).map { (slug, title) ->
            val url = "${source.baseUrl}/categories/$slug/"
            MediaCategory(id = url, title = title, url = url)
        }
    }

    override suspend fun getItems(
        category: MediaCategory?,
        sort: SortOrder,
        orientation: ContentOrientation,
        page: Int
    ): List<MediaItem> {
        // When a category is selected together with Gay/Trans orientation, combine them via search
        if (category != null && orientation != ContentOrientation.STRAIGHT) {
            return search(category.title, orientation, page)
        }

        val url = when {
            category != null -> {
                val base = category.url.trimEnd('/')
                if (page <= 1) "$base/" else "$base/$page/"
            }
            orientation == ContentOrientation.GAY -> {
                if (page <= 1) "${source.baseUrl}/tags/gay/" else "${source.baseUrl}/tags/gay/$page/"
            }
            orientation == ContentOrientation.TRANS -> {
                if (page <= 1) "${source.baseUrl}/tags/shemale/" else "${source.baseUrl}/tags/shemale/$page/"
            }
            sort == SortOrder.NEWEST -> {
                if (page <= 1) "${source.baseUrl}/latest-updates/" else "${source.baseUrl}/latest-updates/$page/"
            }
            sort == SortOrder.TOP_RATED -> {
                if (page <= 1) "${source.baseUrl}/top-rated/" else "${source.baseUrl}/top-rated/$page/"
            }
            sort == SortOrder.POPULAR -> {
                if (page <= 1) "${source.baseUrl}/most-popular/" else "${source.baseUrl}/most-popular/$page/"
            }
            else -> {
                if (page <= 1) "${source.baseUrl}/latest-updates/" else "${source.baseUrl}/latest-updates/$page/"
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
        val raw = query.trim()
        val hasTransHint = Regex("""\b(trans|shemale|tranny|ladyboy|tgirl|sissy|femboy|crossdress|cd|ts)\b""", RegexOption.IGNORE_CASE)
            .containsMatchIn(raw)
        val hasGayHint = Regex("""\b(gay|twink|yaoi|bareback)\b""", RegexOption.IGNORE_CASE)
            .containsMatchIn(raw)

        val oriented = when (orientation) {
            ContentOrientation.GAY -> if (hasGayHint) raw else "$raw gay"
            ContentOrientation.TRANS -> if (hasTransHint) raw else "$raw shemale"
            ContentOrientation.STRAIGHT -> raw
        }

        suspend fun fetchQuery(q: String): List<MediaItem> {
            val encoded = URLEncoder.encode(q, "UTF-8")
            val url = if (page <= 1) {
                "${source.baseUrl}/search/?q=$encoded"
            } else {
                "${source.baseUrl}/search/$page/?q=$encoded"
            }
            val html = runCatching { HttpClient.fetchString(url, desktopHeaders) }.getOrNull().orEmpty()
            return parseVideos(html)
        }

        val primary = fetchQuery(oriented)
        if (primary.isNotEmpty() || oriented == raw) return primary
        // Fallback: if strict multi-word "query + shemale/gay" returned 0 videos, search raw query
        return fetchQuery(raw)
    }

    override suspend fun resolveStreams(item: MediaItem): List<StreamOption> {
        val html = runCatching { HttpClient.fetchString(item.pageUrl, desktopHeaders) }
            .onFailure { Log.w("CrocoTube", "page fetch failed: ${it.message}") }
            .getOrNull().orEmpty()

        val streamHeaders = mapOf(
            "Referer" to item.pageUrl,
            "Origin" to source.baseUrl,
            "User-Agent" to desktopHeaders["User-Agent"]!!
        )

        val unescaped = html.replace("\\/", "/")
        val options = mutableListOf<StreamOption>()

        // Match signed KVS MP4 URLs: https://crocotube.com/get_file/.../325381_720p.mp4/?v-acctoken=...
        Regex("""(https?://[^\s"'<>]+/get_file/[^\s"'<>]+\.mp4(?:/\?[^\s"'<>]*)?/?)""")
            .findAll(unescaped)
            .map { it.groupValues[1] }
            .filter { !it.contains("trailer", ignoreCase = true) }
            .distinct()
            .forEach { url ->
                val quality = inferQuality(url)
                options.add(
                    StreamOption(
                        quality = "$quality (MP4)",
                        url = url,
                        isHls = false,
                        headers = streamHeaders
                    )
                )
            }

        if (options.isNotEmpty()) return options.distinctBy { it.url }

        // Fallback: any direct mp4/m3u8
        Regex("""(https?://[^\s"'<>]+\.(?:m3u8|mp4)(?:\?[^\s"'<>]*)?)""")
            .findAll(unescaped)
            .map { it.groupValues[1] }
            .filter { !it.contains("trailer", true) && !it.contains("preview", true) }
            .distinct()
            .forEach { url ->
                val isHls = url.contains(".m3u8", true)
                options.add(
                    StreamOption(
                        quality = if (isHls) "Auto (HLS)" else "${inferQuality(url)} (MP4)",
                        url = url,
                        isHls = isHls,
                        headers = streamHeaders
                    )
                )
            }

        if (options.isNotEmpty()) return options.distinctBy { it.url }
        return WebViewStreamSniffer.sniffStreams(context, item.pageUrl)
    }

    private fun inferQuality(url: String): String {
        val m = Regex("""_(2160|1440|1080|720|480|360)p""", RegexOption.IGNORE_CASE).find(url)
        return m?.groupValues?.get(1)?.let { "${it}p" } ?: "HD"
    }

    private fun parseVideos(html: String): List<MediaItem> {
        if (html.isBlank()) return emptyList()
        val doc = Jsoup.parse(html, source.baseUrl)
        // CrocoTube returns random fallback videos inside 404 ("Page is not found") pages — never mix them into search!
        val pageTitle = doc.title().trim()
        val h1Text = doc.selectFirst("h1")?.text()?.trim().orEmpty()
        if (pageTitle.contains("not found", ignoreCase = true) ||
            h1Text.contains("0 videos found", ignoreCase = true)
        ) {
            return emptyList()
        }
        val items = mutableListOf<MediaItem>()

        val cards = doc.select("div.thumb")
        if (cards.isNotEmpty()) {
            cards.forEach { card ->
                val link = card.selectFirst("a.ct-video-thumb[href*='/videos/'], a[href*='/videos/']")
                    ?: return@forEach
                val pageUrl = link.absUrl("href").substringBefore("#")
                if (!pageUrl.startsWith("http")) return@forEach

                val img = card.selectFirst("img")
                val rawThumb = img?.attr("data-src")?.ifBlank { null }
                    ?: img?.attr("data-original")?.ifBlank { null }
                    ?: img?.attr("src")?.ifBlank { null }
                    ?: ""
                val thumb = if (rawThumb.startsWith("//")) "https:$rawThumb" else rawThumb
                if (!thumb.startsWith("http")) return@forEach

                val preview = link.attr("data-preview").takeIf { it.startsWith("http") }
                    ?: card.selectFirst("video.ct-video-thumb-trailer")?.attr("src")?.takeIf { it.startsWith("http") }

                val title = card.selectFirst("div.ct-video-thumb-title")?.text()?.trim()?.ifBlank { null }
                    ?: img?.attr("alt")?.trim()?.ifBlank { null }
                    ?: link.attr("title").trim()
                if (title.isBlank()) return@forEach

                val duration = card.selectFirst("div.ct-video-thumb-duration")?.text()?.trim()?.ifBlank { null }
                val isHd = card.selectFirst("div.ct-video-thumb-hd-icon") != null

                items.add(
                    MediaItem(
                        id = "${source.id}_${pageUrl.hashCode()}",
                        sourceId = source.id,
                        title = title,
                        thumbnailUrl = thumb,
                        previewVideoUrl = preview,
                        pageUrl = pageUrl,
                        durationLabel = duration,
                        qualityLabel = if (isHd) "HD" else null
                    )
                )
            }
        } else {
            doc.select("a.ct-video-thumb[href*='/videos/']").forEach { link ->
                val pageUrl = link.absUrl("href").substringBefore("#")
                val img = link.selectFirst("img")
                val thumb = img?.attr("data-src")?.ifBlank { null } ?: img?.attr("src").orEmpty()
                val title = img?.attr("alt")?.trim().orEmpty()
                val preview = link.attr("data-preview").takeIf { it.startsWith("http") }
                    ?: link.selectFirst("video")?.attr("src")?.takeIf { it.startsWith("http") }
                if (pageUrl.startsWith("http") && thumb.startsWith("http") && title.isNotBlank()) {
                    items.add(
                        MediaItem(
                            id = "${source.id}_${pageUrl.hashCode()}",
                            sourceId = source.id,
                            title = title,
                            thumbnailUrl = thumb,
                            previewVideoUrl = preview,
                            pageUrl = pageUrl,
                            qualityLabel = "HD"
                        )
                    )
                }
            }
        }
        return items.distinctBy { it.id }
    }
}
