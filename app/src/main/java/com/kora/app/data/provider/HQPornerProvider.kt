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

class HQPornerProvider(
    private val context: Context,
    override val source: MediaSource
) : MediaProvider {

    // HQPorner has Straight, Bisexual (/category/bisexual) and Shemale (/category/shemale)
    override val supportedOrientations: List<ContentOrientation> = ContentOrientation.entries

    override fun orientationLabel(orientation: ContentOrientation): String = when (orientation) {
        ContentOrientation.GAY -> "Бисексуалы"
        else -> orientation.label
    }

    private val desktopHeaders = mapOf(
        "User-Agent" to "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36",
        "Referer" to "https://hqporner.com/",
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
                    clone.select("span, small, var").remove()
                    val title = clone.text().trim()
                        .ifBlank { el.attr("title").trim() }
                        .replace(Regex("""\s+"""), " ")
                    val href = el.absUrl("href").substringBefore("?").substringBefore("#").trimEnd('/')
                    if (title.length in 2..28 && title.any { it.isLetter() } && href.contains("/category/")) {
                        MediaCategory(id = href, title = title, url = href)
                    } else null
                }
                .distinctBy { it.id }
                .distinctBy { it.title.lowercase() }
        }.onFailure {
            Log.w("HQPorner", "getCategories failed: ${it.message}")
        }.getOrDefault(emptyList())

        if (parsed.size >= 8) return parsed

        return listOf(
            "1080p-porn" to "1080p Porn",
            "4k-porn" to "4K Porn",
            "60fps-porn" to "60 FPS",
            "amateur" to "Amateur",
            "anal" to "Anal",
            "asian" to "Asian",
            "big-ass" to "Big Ass",
            "big-tits" to "Big Tits",
            "blonde" to "Blonde",
            "blowjob" to "Blowjob",
            "brunette" to "Brunette",
            "creampie" to "Creampie",
            "cumshot" to "Cumshot",
            "ebony" to "Ebony",
            "gangbang" to "Gangbang",
            "hardcore" to "Hardcore",
            "interracial" to "Interracial",
            "japanese" to "Japanese",
            "latina" to "Latina",
            "lesbian" to "Lesbian",
            "massage" to "Massage",
            "milf" to "MILF",
            "pov" to "POV",
            "public" to "Public",
            "redhead" to "Redhead",
            "russian" to "Russian",
            "squirting" to "Squirting",
            "teen" to "Teen",
            "threesome" to "Threesome",
            "vintage" to "Vintage"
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
        if (category != null && orientation != ContentOrientation.STRAIGHT) {
            return search(category.title, orientation, page)
        }

        val url = when {
            category != null -> {
                val base = category.url.trimEnd('/')
                if (page <= 1) base else "$base/$page"
            }
            orientation == ContentOrientation.GAY -> {
                if (page <= 1) "${source.baseUrl}/category/bisexual" else "${source.baseUrl}/category/bisexual/$page"
            }
            orientation == ContentOrientation.TRANS -> {
                if (page <= 1) "${source.baseUrl}/category/shemale" else "${source.baseUrl}/category/shemale/$page"
            }
            sort == SortOrder.TOP_RATED -> if (page <= 1) "${source.baseUrl}/top" else "${source.baseUrl}/top/$page"
            sort == SortOrder.POPULAR -> if (page <= 1) "${source.baseUrl}/top/month" else "${source.baseUrl}/top/month/$page"
            else -> "${source.baseUrl}/hdporn/$page"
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
        val hasTransHint = Regex("""\b(trans|shemale|tranny|ladyboy|tgirl|sissy|femboy|crossdress|ts)\b""", RegexOption.IGNORE_CASE)
            .containsMatchIn(raw)
        val hasBiHint = Regex("""\b(bisexual|bi|mmf)\b""", RegexOption.IGNORE_CASE)
            .containsMatchIn(raw)

        val oriented = when (orientation) {
            ContentOrientation.GAY -> if (hasBiHint) raw else "$raw bisexual"
            ContentOrientation.TRANS -> if (hasTransHint) raw else "$raw shemale"
            ContentOrientation.STRAIGHT -> raw
        }

        suspend fun fetch(term: String): List<MediaItem> {
            val encoded = URLEncoder.encode(term, "UTF-8")
            val url = if (page <= 1) {
                "${source.baseUrl}/?q=$encoded"
            } else {
                "${source.baseUrl}/?q=$encoded&p=$page"
            }
            val html = HttpClient.fetchString(url, desktopHeaders)
            return parseVideos(html, searchQuery = term)
        }

        val primary = fetch(oriented)
        if (primary.isNotEmpty() || oriented == raw) return primary
        return fetch(raw)
    }

    override suspend fun resolveStreams(item: MediaItem): List<StreamOption> {
        val pageHtml = runCatching { HttpClient.fetchString(item.pageUrl, desktopHeaders) }
            .onFailure { Log.w("HQPorner", "page fetch failed: ${it.message}") }
            .getOrNull().orEmpty()

        val doc = Jsoup.parse(pageHtml, source.baseUrl)
        // Find embedded player iframe (mydaddy.cc / baltazar / etc.)
        val iframeSrcRaw = doc.select("iframe[src]")
            .map { it.attr("src").trim() }
            .firstOrNull { src ->
                src.contains("mydaddy", true) ||
                    src.contains("/video/", true) ||
                    src.contains("embed", true)
            }
            ?: Regex("""((?:https?:)?//[^\s"'<>]*mydaddy\.cc[^\s"'<>]+)""").find(pageHtml)?.groupValues?.get(1)
            ?: doc.selectFirst("div.videoWrapper iframe[src]")?.attr("src")?.trim()

        val iframeUrl = when {
            iframeSrcRaw.isNullOrBlank() -> null
            iframeSrcRaw.startsWith("http") -> iframeSrcRaw
            iframeSrcRaw.startsWith("//") -> "https:$iframeSrcRaw"
            else -> "${source.baseUrl}/${iframeSrcRaw.trimStart('/')}"
        }

        if (iframeUrl != null) {
            val iframeHeaders = desktopHeaders + mapOf("Referer" to item.pageUrl)
            val iframeHtml = runCatching { HttpClient.fetchString(iframeUrl, iframeHeaders) }
                .onFailure { Log.w("HQPorner", "iframe fetch failed: ${it.message}") }
                .getOrNull().orEmpty()

            val streamHeaders = mapOf(
                "Referer" to iframeUrl,
                "User-Agent" to desktopHeaders["User-Agent"]!!
            )
            val extracted = extractMp4Streams(iframeHtml, streamHeaders)
            if (extracted.isNotEmpty()) return extracted
        }

        val direct = extractMp4Streams(
            pageHtml,
            mapOf("Referer" to item.pageUrl, "User-Agent" to desktopHeaders["User-Agent"]!!)
        )
        if (direct.isNotEmpty()) return direct

        return WebViewStreamSniffer.sniffStreams(context, iframeUrl ?: item.pageUrl)
    }

    private fun extractMp4Streams(html: String, headers: Map<String, String>): List<StreamOption> {
        val unescaped = html.replace("\\/", "/")
        val result = mutableListOf<StreamOption>()

        // Match `<source src="//..." title="1080p">` or `src="https://...1080.mp4"`
        val sourceTagRegex = Regex("""<source[^>]+src=['"]((?:https?:)?//[^'"]+\.(?:mp4|m3u8)[^'"]*)['"][^>]*>""", RegexOption.IGNORE_CASE)
        sourceTagRegex.findAll(unescaped).forEach { match ->
            val tag = match.value
            val rawUrl = match.groupValues[1]
            val fullUrl = if (rawUrl.startsWith("//")) "https:$rawUrl" else rawUrl
            val labelFromAttr = Regex("""(?:title|label|res)=['"]([^'"]+)['"]""", RegexOption.IGNORE_CASE)
                .find(tag)?.groupValues?.get(1)
            val quality = labelFromAttr ?: inferQualityFromUrl(fullUrl)
            val isHls = fullUrl.contains(".m3u8", true)
            result.add(
                StreamOption(
                    quality = if (isHls) "Auto (HLS)" else "$quality (MP4)",
                    url = fullUrl,
                    isHls = isHls,
                    headers = headers
                )
            )
        }

        if (result.isEmpty()) {
            Regex("""((?:https?:)?//[^\s"'<>\\]+\.(?:mp4|m3u8)(?:\?[^\s"'<>\\]*)?)""")
                .findAll(unescaped)
                .map { it.groupValues[1] }
                .filter { !it.contains("thumb", true) && !it.contains("preview", true) }
                .distinct()
                .forEach { rawUrl ->
                    val fullUrl = if (rawUrl.startsWith("//")) "https:$rawUrl" else rawUrl
                    val isHls = fullUrl.contains(".m3u8", true)
                    val quality = inferQualityFromUrl(fullUrl)
                    result.add(
                        StreamOption(
                            quality = if (isHls) "Auto (HLS)" else "$quality (MP4)",
                            url = fullUrl,
                            isHls = isHls,
                            headers = headers
                        )
                    )
                }
        }

        return result.distinctBy { it.url }
    }

    private fun inferQualityFromUrl(url: String): String {
        val match = Regex("""(?:_|/|\.)(2160|1440|1080|720|480|360)p?(?:\.mp4|/|$)""", RegexOption.IGNORE_CASE).find(url)
        return match?.groupValues?.get(1)?.let { "${it}p" } ?: "HD"
    }

    private fun parseVideos(html: String, searchQuery: String? = null): List<MediaItem> {
        if (html.isBlank()) return emptyList()
        val doc = Jsoup.parse(html, source.baseUrl)
        if (!searchQuery.isNullOrBlank()) {
            val noticeText = doc.select("h1, h2, p, .alert, .message, .w-100").text()
            if (noticeText.contains("nothing found", ignoreCase = true) ||
                noticeText.contains("no videos found", ignoreCase = true) ||
                noticeText.contains("no results", ignoreCase = true) ||
                noticeText.contains("0 results", ignoreCase = true) ||
                noticeText.contains("didn't find", ignoreCase = true) ||
                noticeText.contains("sorry", ignoreCase = true)
            ) {
                return emptyList()
            }
        }
        val items = mutableListOf<MediaItem>()

        doc.select("section.box.feature").forEach { card ->
            val link = card.selectFirst("h3 a[href*='/hdporn/'], a.image[href*='/hdporn/'], a[href*='/hdporn/']")
                ?: return@forEach
            val pageUrl = link.absUrl("href").substringBefore("#")
            if (!pageUrl.startsWith("http")) return@forEach

            val img = card.selectFirst("img")
            val rawThumb = img?.attr("data-src")?.ifBlank { null }
                ?: img?.attr("src")?.ifBlank { null }
                ?: ""
            val thumb = when {
                rawThumb.startsWith("http") -> rawThumb
                rawThumb.startsWith("//") -> "https:$rawThumb"
                rawThumb.startsWith("/") -> "${source.baseUrl}$rawThumb"
                else -> ""
            }
            if (thumb.isBlank()) return@forEach

            val title = card.selectFirst("h3 a")?.text()?.trim()?.ifBlank { null }
                ?: img?.attr("alt")?.trim()?.ifBlank { null }
                ?: link.attr("title").trim()
            if (title.isBlank()) return@forEach

            val duration = card.selectFirst("span.icon.fa-clock-o, span.meta-data")?.text()?.trim()

            items.add(
                MediaItem(
                    id = "${source.id}_${pageUrl.hashCode()}",
                    sourceId = source.id,
                    title = title,
                    thumbnailUrl = thumb,
                    pageUrl = pageUrl,
                    durationLabel = duration,
                    qualityLabel = "1080p"
                )
            )
        }
        val distinct = items.distinctBy { it.id }
        // HQPorner often appends a "Popular/Recommended" grid on search pages (or replaces empty results with popular videos).
        // Keep ONLY items that genuinely contain the full search word(s) in title or video slug (never truncate to 5 chars!).
        if (!searchQuery.isNullOrBlank() && distinct.isNotEmpty()) {
            val tokens = searchQuery.lowercase()
                .split(Regex("""\s+"""))
                .filter { it.length >= 3 }
                .map { tok -> if (tok.length > 5 && tok.endsWith("s")) tok.dropLast(1) else tok }
            if (tokens.isNotEmpty()) {
                val relevant = distinct.filter { item ->
                    val slug = item.pageUrl.substringAfterLast("/").replace("-", " ").replace("_", " ")
                    val hay = "${item.title} $slug".lowercase()
                    tokens.any { tok -> Regex("""\b${Regex.escape(tok)}""").containsMatchIn(hay) }
                }
                Log.d("HQPornerSearch", "query='$searchQuery' total=${distinct.size} relevant=${relevant.size}")
                return relevant
            }
        }
        return distinct
    }
}
