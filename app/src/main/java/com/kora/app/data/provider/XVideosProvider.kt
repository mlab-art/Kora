package com.kora.app.data.provider

import android.content.Context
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

class XVideosProvider(
    private val context: Context,
    override val source: MediaSource
) : MediaProvider {

    override suspend fun getCategories(): List<MediaCategory> {
        // Parse only XVideos' official main categories (/c/<Name>-<id>) from the homepage, NOT the huge /tags cloud
        val categoryHrefRegex = Regex("""/c/[A-Za-z0-9_]+-\d+/?$""")
        val parsed = runCatching {
            val html = HttpClient.fetchString(source.baseUrl)
            val doc = Jsoup.parse(html, source.baseUrl)
            doc.select("#main-cats-sub-list a[href*='/c/'], ul.main-categories a[href*='/c/'], nav a[href*='/c/'], a[href^='/c/']")
                .mapNotNull { el ->
                    val href = el.absUrl("href").substringBefore("?").substringBefore("#").trimEnd('/')
                    if (!categoryHrefRegex.containsMatchIn(href)) return@mapNotNull null
                    val clone = el.clone()
                    clone.select("span, var, small, i, em, b").remove()
                    val title = clone.text().trim()
                        .ifEmpty { el.ownText().trim() }
                        .replace(Regex("""\s+"""), " ")
                    if (title.length in 2..28 && title.any { it.isLetter() }) {
                        MediaCategory(id = href, title = title, url = href)
                    } else null
                }
                .distinctBy { it.id }
                .distinctBy { it.title.lowercase() }
        }.getOrDefault(emptyList())

        if (parsed.size >= 10) return parsed

        // Clean curated fallback matching XVideos' official /c/ categories
        return listOf(
            "Amateur-65" to "Amateur",
            "Anal-12" to "Anal",
            "Arab-159" to "Arab",
            "Asian_Woman-32" to "Asian",
            "ASMR-229" to "ASMR",
            "Ass-14" to "Ass",
            "BBW-51" to "BBW",
            "BDSM-185" to "BDSM",
            "Big_Ass-24" to "Big Ass",
            "Big_Cock-34" to "Big Cock",
            "Big_Tits-23" to "Big Tits",
            "Bi_Sexual-62" to "Bisexual",
            "Blonde-20" to "Blonde",
            "Blowjob-15" to "Blowjob",
            "Brunette-25" to "Brunette",
            "Cam_Porn-58" to "Cam Porn",
            "Creampie-40" to "Creampie",
            "Cuckold-45" to "Cuckold",
            "Cumshot-18" to "Cumshot",
            "Ebony-28" to "Ebony",
            "Fisting-165" to "Fisting",
            "Gangbang-57" to "Gangbang",
            "Gay-60" to "Gay",
            "Hentai-22" to "Hentai",
            "Indian-89" to "Indian",
            "Interracial-27" to "Interracial",
            "Latina-16" to "Latina",
            "Lesbian-26" to "Lesbian",
            "Lingerie-83" to "Lingerie",
            "Mature-38" to "Mature",
            "Milf-19" to "MILF",
            "Oiled-211" to "Oiled",
            "Only_Fans-225" to "OnlyFans",
            "Orgasm-191" to "Orgasm",
            "Public_Nudity-197" to "Public",
            "Redhead-31" to "Redhead",
            "Shemale-61" to "Trans",
            "Solo_and_Masturbation-33" to "Solo",
            "Squirting-56" to "Squirting",
            "Stockings-29" to "Stockings",
            "Teen-13" to "Teen",
            "Threesome-39" to "Threesome"
        ).map { (slug, title) ->
            val url = "${source.baseUrl}/c/$slug"
            MediaCategory(id = url, title = title, url = url)
        }
    }

    override suspend fun getItems(
        category: MediaCategory?,
        sort: SortOrder,
        orientation: ContentOrientation,
        page: Int
    ): List<MediaItem> {
        val url = when {
            category != null -> {
                if (page <= 1) category.url else "${category.url.trimEnd('/')}/${page - 1}"
            }
            orientation == ContentOrientation.GAY -> if (page <= 1) "${source.baseUrl}/gay" else "${source.baseUrl}/gay/${page - 1}"
            orientation == ContentOrientation.TRANS -> if (page <= 1) "${source.baseUrl}/shemale" else "${source.baseUrl}/shemale/${page - 1}"
            sort == SortOrder.NEWEST -> "${source.baseUrl}/new/$page"
            sort == SortOrder.TOP_RATED -> "${source.baseUrl}/best/${page - 1}"
            else -> if (page <= 1) source.baseUrl else "${source.baseUrl}/new/$page"
        }
        return parseVideoBlocks(HttpClient.fetchString(url))
    }

    override suspend fun search(
        query: String,
        orientation: ContentOrientation,
        page: Int
    ): List<MediaItem> {
        val encoded = URLEncoder.encode(query.trim(), "UTF-8")
        val typeParam = when (orientation) {
            ContentOrientation.GAY -> "&typef=gay"
            ContentOrientation.TRANS -> "&typef=shemale"
            ContentOrientation.STRAIGHT -> ""
        }
        val url = "${source.baseUrl}/?k=$encoded$typeParam&p=${(page - 1).coerceAtLeast(0)}"
        return parseVideoBlocks(HttpClient.fetchString(url))
    }

    override suspend fun resolveStreams(item: MediaItem): List<StreamOption> {
        val html = runCatching { HttpClient.fetchString(item.pageUrl) }.getOrNull().orEmpty()
        val streams = mutableListOf<StreamOption>()
        val headers = mapOf("Referer" to item.pageUrl, "User-Agent" to HttpClient.DEFAULT_USER_AGENT)

        Regex("""setVideoHLS\(['"]([^'"]+)['"]\)""").find(html)?.groupValues?.get(1)?.let { hls ->
            streams.add(StreamOption("1080p / Auto (HLS)", hls, isHls = true, headers = headers))
        }
        Regex("""setVideoUrlHigh\(['"]([^'"]+)['"]\)""").find(html)?.groupValues?.get(1)?.let { high ->
            streams.add(StreamOption("720p (MP4)", high, isHls = false, headers = headers))
        }
        Regex("""setVideoUrlLow\(['"]([^'"]+)['"]\)""").find(html)?.groupValues?.get(1)?.let { low ->
            streams.add(StreamOption("360p (MP4)", low, isHls = false, headers = headers))
        }

        if (streams.isNotEmpty()) return streams
        return WebViewStreamSniffer.sniffStreams(context, item.pageUrl)
    }

    private fun parseVideoBlocks(html: String): List<MediaItem> {
        val doc = Jsoup.parse(html, source.baseUrl)
        val items = mutableListOf<MediaItem>()
        doc.select("div.thumb-block").forEach { block ->
            val linkEl = block.selectFirst("p.title a, .thumb a") ?: return@forEach
            val pageUrl = linkEl.absUrl("href")
            if (pageUrl.isBlank()) return@forEach

            val title = block.selectFirst("p.title a")?.attr("title")?.ifBlank { null }
                ?: block.selectFirst("p.title a")?.text().orEmpty().trim()
            val img = block.selectFirst("img")
            val rawThumb = img?.attr("data-src")?.ifBlank { null }
                ?: img?.attr("src").orEmpty()
            val thumb = rawThumb.replace("THUMBNUM", "1")
            val duration = block.selectFirst("span.duration")?.text()?.trim()
            val quality = block.selectFirst("span.video-hd-mark")?.text()?.trim()

            // Derive XVideos animated mp4 preview from data-pvv or thumb path
            val preview = img?.attr("data-pvv")?.takeIf { it.startsWith("http") }
                ?: derivePreviewUrl(thumb)

            if (title.isNotBlank() && thumb.isNotBlank()) {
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
        }
        return items
    }

    private fun derivePreviewUrl(thumb: String): String? {
        if (!thumb.contains("/thumbs169")) return null
        val dir = thumb.substringBeforeLast("/")
        val previewDir = dir.replace(Regex("""/thumbs169[^/]*"""), "/videopreview")
        return "$previewDir/videopreview_169.mp4"
    }
}
