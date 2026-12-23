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
import java.time.YearMonth
import java.time.format.DateTimeFormatter

class XNXXProvider(
    private val context: Context,
    override val source: MediaSource
) : MediaProvider {

    override suspend fun getCategories(): List<MediaCategory> {
        // Parse XNXX main categories from homepage sidebar (not the huge /tags cloud)
        val parsed = runCatching {
            val html = HttpClient.fetchString("${source.baseUrl}/todays-selection")
            val doc = Jsoup.parse(html, source.baseUrl)
            doc.select("#main-cats a, div.cats a, ul.cats a, div.side-cats a, #cats-list a")
                .mapNotNull { el ->
                    val title = el.ownText().trim().ifEmpty { el.text().trim() }
                    val href = el.absUrl("href")
                    if (title.length in 2..26 && title.any { it.isLetter() } && href.startsWith("http")) {
                        MediaCategory(id = href, title = title.replaceFirstChar { it.uppercase() }, url = href)
                    } else null
                }
                .distinctBy { it.id }
                .distinctBy { it.title.lowercase() }
        }.getOrDefault(emptyList())

        if (parsed.size >= 10) return parsed

        // Curated main categories matching XNXX homepage sidebar
        val mainSlugs = listOf(
            "amateur" to "Amateur",
            "anal" to "Anal",
            "arab" to "Arab",
            "asian" to "Asian",
            "ass" to "Ass",
            "bbw" to "BBW",
            "big+ass" to "Big Ass",
            "big+cock" to "Big Cock",
            "big+tits" to "Big Tits",
            "blonde" to "Blonde",
            "blowjob" to "Blowjob",
            "brunette" to "Brunette",
            "creampie" to "Creampie",
            "cumshot" to "Cumshot",
            "ebony" to "Ebony",
            "gangbang" to "Gangbang",
            "hardcore" to "Hardcore",
            "hentai" to "Hentai",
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
            "shemale" to "Shemale",
            "solo" to "Solo",
            "squirt" to "Squirt",
            "teen" to "Teen",
            "threesome" to "Threesome",
            "vintage" to "Vintage"
        )
        return mainSlugs.map { (slug, title) ->
            val url = "${source.baseUrl}/search/$slug"
            MediaCategory(id = url, title = title, url = url)
        }
    }

    override suspend fun getItems(
        category: MediaCategory?,
        sort: SortOrder,
        orientation: ContentOrientation,
        page: Int
    ): List<MediaItem> {
        val p = (page - 1).coerceAtLeast(0)
        val bestMonth = YearMonth.now().minusMonths(1).format(DateTimeFormatter.ofPattern("yyyy-MM"))
        val url = when {
            category != null -> {
                if (p == 0) category.url else "${category.url.trimEnd('/')}/$p"
            }
            orientation == ContentOrientation.GAY -> if (p == 0) "${source.baseUrl}/search/gay" else "${source.baseUrl}/search/gay/$p"
            orientation == ContentOrientation.TRANS -> if (p == 0) "${source.baseUrl}/search/shemale" else "${source.baseUrl}/search/shemale/$p"
            sort == SortOrder.TOP_RATED -> "${source.baseUrl}/best/$bestMonth/$p"
            sort == SortOrder.NEWEST -> if (p == 0) "${source.baseUrl}/hits" else "${source.baseUrl}/hits/$p"
            else -> if (p == 0) "${source.baseUrl}/todays-selection" else "${source.baseUrl}/hits/$p"
        }
        val items = runCatching { parseBlocks(HttpClient.fetchString(url)) }.getOrDefault(emptyList())
        if (items.isNotEmpty()) return items
        return parseBlocks(HttpClient.fetchString("${source.baseUrl}/hits/$p"))
    }

    override suspend fun search(
        query: String,
        orientation: ContentOrientation,
        page: Int
    ): List<MediaItem> {
        val encoded = URLEncoder.encode(query.trim(), "UTF-8").replace("+", "%20")
        val p = (page - 1).coerceAtLeast(0)
        val prefix = when (orientation) {
            ContentOrientation.GAY -> "${source.baseUrl}/search/gay/$encoded"
            ContentOrientation.TRANS -> "${source.baseUrl}/search/shemale/$encoded"
            ContentOrientation.STRAIGHT -> "${source.baseUrl}/search/$encoded"
        }
        val url = if (p == 0) prefix else "$prefix/$p"
        return parseBlocks(HttpClient.fetchString(url))
    }

    override suspend fun resolveStreams(item: MediaItem): List<StreamOption> {
        val ua = HttpClient.DEFAULT_USER_AGENT
        val pageHeaders = mapOf(
            "User-Agent" to ua,
            "Referer" to "${source.baseUrl}/",
            "Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
            "Accept-Language" to "en-US,en;q=0.9"
        )
        val streamHeaders = mapOf(
            "Referer" to "${source.baseUrl}/",
            "Origin" to source.baseUrl,
            "User-Agent" to ua
        )
        val streams = mutableListOf<StreamOption>()

        fun extractFromHtml(html: String) {
            if (html.isBlank()) return
            val unescaped = html
                .replace("\\/", "/")
                .replace("&amp;", "&")
            Regex("""setVideoHLS\(\s*['"](https?://[^'"]+)['"]\s*\)""").find(unescaped)?.groupValues?.get(1)?.let { hls ->
                streams.add(StreamOption("1080p / Auto (HLS)", hls, isHls = true, headers = streamHeaders))
            }
            Regex("""setVideoUrl1080p\(\s*['"](https?://[^'"]+)['"]\s*\)""").find(unescaped)?.groupValues?.get(1)?.let { p1080 ->
                streams.add(StreamOption("1080p (MP4)", p1080, isHls = false, headers = streamHeaders))
            }
            Regex("""setVideoUrlHigh\(\s*['"](https?://[^'"]+)['"]\s*\)""").find(unescaped)?.groupValues?.get(1)?.let { high ->
                streams.add(StreamOption("720p (MP4)", high, isHls = false, headers = streamHeaders))
            }
            Regex("""setVideoUrlLow\(\s*['"](https?://[^'"]+)['"]\s*\)""").find(unescaped)?.groupValues?.get(1)?.let { low ->
                streams.add(StreamOption("360p (MP4)", low, isHls = false, headers = streamHeaders))
            }
            if (streams.isEmpty()) {
                Regex("""url_hls\s*[:=]\s*['"](https?://[^'"]+)['"]""").find(unescaped)?.groupValues?.get(1)?.let { hls ->
                    streams.add(StreamOption("1080p / Auto (HLS)", hls, isHls = true, headers = streamHeaders))
                }
                Regex("""url_high\s*[:=]\s*['"](https?://[^'"]+)['"]""").find(unescaped)?.groupValues?.get(1)?.let { high ->
                    streams.add(StreamOption("720p (MP4)", high, isHls = false, headers = streamHeaders))
                }
                Regex("""url_low\s*[:=]\s*['"](https?://[^'"]+)['"]""").find(unescaped)?.groupValues?.get(1)?.let { low ->
                    streams.add(StreamOption("360p (MP4)", low, isHls = false, headers = streamHeaders))
                }
            }
            if (streams.isEmpty()) {
                Regex(""""contentUrl"\s*:\s*"(https?://[^"]+)"""").find(unescaped)?.groupValues?.get(1)?.let { cu ->
                    val isHls = cu.contains(".m3u8", true)
                    streams.add(StreamOption(if (isHls) "Auto (HLS)" else "HD (MP4)", cu, isHls = isHls, headers = streamHeaders))
                }
            }
            if (streams.isEmpty()) {
                Regex("""https?://[^"'\s<>]+(?:xnxx-cdn|xvideos-cdn)[^"'\s<>]+\.m3u8[^"'\s<>]*""").find(unescaped)?.value?.let { hls ->
                    streams.add(StreamOption("Auto (HLS)", hls, isHls = true, headers = streamHeaders))
                }
                Regex("""https?://[^"'\s<>]+(?:xnxx-cdn|xvideos-cdn)[^"'\s<>]+\.mp4[^"'\s<>]*""").find(unescaped)?.value?.let { mp4 ->
                    if (!mp4.contains("videopreview", ignoreCase = true)) {
                        streams.add(StreamOption("HD (MP4)", mp4, isHls = false, headers = streamHeaders))
                    }
                }
            }
        }

        val html = runCatching { HttpClient.fetchString(item.pageUrl, pageHeaders) }.getOrNull().orEmpty()
        extractFromHtml(html)

        // Real numeric video ID from catalog block (stored in item.id when available) or HTML
        val idSuffix = item.id.removePrefix("${source.id}_")
        val numericIdFromCatalog = idSuffix.takeIf { it.all { ch -> ch.isDigit() } && it.length in 5..12 }
        val embedId = numericIdFromCatalog
            ?: Regex("""/embedframe/(\d+)""").find(html)?.groupValues?.get(1)
            ?: Regex("""id_video\s*[:=]\s*['"]?(\d+)""").find(html)?.groupValues?.get(1)
            ?: Regex("""video_(\d{5,12})""").find(html)?.groupValues?.get(1)

        // Fallback 1: lightweight embedframe endpoints (work even when main page returns age/geo/mobile wrapper)
        if (streams.isEmpty() && !embedId.isNullOrBlank()) {
            val embedUrls = listOf(
                "${source.baseUrl}/embedframe/$embedId",
                "https://www.xnxx2.com/embedframe/$embedId",
                "https://www.xvideos.com/embedframe/$embedId"
            )
            for (embedUrl in embedUrls) {
                val embedHtml = runCatching { HttpClient.fetchString(embedUrl, pageHeaders) }.getOrNull().orEmpty()
                extractFromHtml(embedHtml)
                if (streams.isNotEmpty()) break
            }
        }

        if (streams.isNotEmpty()) return streams.distinctBy { it.url }

        Log.w("Kora_XNXX", "HTML extraction empty for ${item.pageUrl} (htmlLen=${html.length}, embedId=$embedId) -> falling back to WebView")

        // Fallback 2: WebView stream sniffer (extracts window.html5player + intercepts m3u8/mp4)
        val sniffTarget = if (!embedId.isNullOrBlank()) "${source.baseUrl}/embedframe/$embedId" else item.pageUrl
        val sniffed = WebViewStreamSniffer.sniffStreams(context, sniffTarget)
        if (sniffed.isNotEmpty()) return sniffed
        if (sniffTarget != item.pageUrl) {
            return WebViewStreamSniffer.sniffStreams(context, item.pageUrl)
        }
        return emptyList()
    }

    private fun parseBlocks(html: String): List<MediaItem> {
        val doc = Jsoup.parse(html, source.baseUrl)
        val items = mutableListOf<MediaItem>()
        doc.select("div.thumb-block").forEach { block ->
            val link = block.selectFirst("div.thumb a[href*='/video-'], div.thumb-under a.title[href*='/video-'], div.thumb-under a[href*='/video-'], a[href*='/video-']")
                ?: return@forEach
            val pageUrl = link.absUrl("href").trim()
            if (!pageUrl.startsWith("http") || !pageUrl.contains("/video-")) return@forEach

            val numericId = block.attr("data-id").trim().takeIf { it.all(Char::isDigit) && it.length in 5..12 }
                ?: Regex("""video_(\d{5,12})""").find(block.id())?.groupValues?.get(1)
                ?: Regex("""id_video=(\d{5,12})""").find(block.outerHtml())?.groupValues?.get(1)

            val img = block.selectFirst("img")
            val titleEl = block.selectFirst("div.thumb-under a.title")
                ?: block.selectFirst("div.thumb-under p a[href*='/video-']")
                ?: block.selectFirst("div.thumb-under a[href*='/video-']")
                ?: block.selectFirst("div.thumb-under p a")
            val title = titleEl?.attr("title")?.trim()?.ifBlank { null }
                ?: titleEl?.text()?.trim()?.ifBlank { null }
                ?: img?.attr("alt")?.trim()?.ifBlank { null }
                ?: ""

            val rawThumb = img?.attr("data-src")?.ifBlank { null }
                ?: block.selectFirst("picture source[data-srcset]")?.attr("data-srcset")?.substringBefore(" ")?.trim()?.ifBlank { null }
                ?: img?.attr("src").orEmpty()
            val thumb = rawThumb.replace("THUMBNUM", "1")
            val meta = block.selectFirst("div.metadata, p.metadata")?.text().orEmpty()
            val duration = Regex("""\b\d+\s*(?:min|sec)\b|\b\d{1,2}:\d{2}\b""").find(meta)?.value
            val quality = Regex("""\b(?:1080p|720p|4K|HD)\b""", RegexOption.IGNORE_CASE).find(meta)?.value
            val dataVideoPreview = Regex(""""previewVideo"\s*:\s*"(https?:[^"]+)"""")
                .find(block.attr("data-video"))
                ?.groupValues?.get(1)
                ?.replace("\\/", "/")
                ?.takeIf { it.startsWith("http") }
            val preview = dataVideoPreview
                ?: img?.attr("data-pvv")?.takeIf { it.startsWith("http") }
                ?: derivePreviewUrl(thumb)

            if (title.isNotBlank() && thumb.startsWith("http")) {
                items.add(
                    MediaItem(
                        id = "${source.id}_${numericId ?: pageUrl.hashCode()}",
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
        }
        return items.distinctBy { it.pageUrl }
    }

    private fun derivePreviewUrl(thumb: String): String? {
        if (!thumb.contains("/thumbs169")) return null
        val dir = thumb.substringBeforeLast("/")
        val previewDir = dir.replace(Regex("""/thumbs169[^/]*"""), "/videopreview")
        return "$previewDir/videopreview_169.mp4"
    }
}
