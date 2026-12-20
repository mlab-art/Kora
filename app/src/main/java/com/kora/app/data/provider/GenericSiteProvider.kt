package com.kora.app.data.provider

import android.content.Context
import com.kora.app.data.network.HttpClient
import com.kora.app.data.network.WebViewStreamSniffer
import com.kora.app.domain.model.ContentOrientation
import com.kora.app.domain.model.MediaCategory
import com.kora.app.domain.model.MediaItem
import com.kora.app.domain.model.MediaSource
import com.kora.app.domain.model.SortOrder
import com.kora.app.domain.model.SourceType
import com.kora.app.domain.model.StreamOption
import com.kora.app.domain.provider.MediaProvider
import org.jsoup.Jsoup
import java.net.URLEncoder

/**
 * Adaptive heuristic provider for any user-added custom site (and built-in sites without a custom parser).
 * Extracts categories, video/cam cards, search endpoints, and media streams automatically.
 */
class GenericSiteProvider(
    private val context: Context,
    override val source: MediaSource
) : MediaProvider {

    override val supportedOrientations: List<ContentOrientation> = listOf(ContentOrientation.STRAIGHT)

    private var cachedSearchTemplate: String? = null

    override suspend fun getCategories(): List<MediaCategory> {
        val html = HttpClient.fetchString(source.baseUrl)
        val doc = Jsoup.parse(html, source.baseUrl)
        detectSearchTemplate(doc)

        val junkWords = setOf(
            "login", "log in", "sign in", "signup", "sign up", "register", "language",
            "privacy", "terms", "dmca", "contact", "support", "upload", "premium",
            "home", "menu", "account", "settings", "help", "faq", "2257", "cookies"
        )

        val candidates = doc.select("a[href*='categor'], a[href*='/tag'], a[href*='/c/'], a[href*='/channel'], nav a")
        return candidates
            .mapNotNull { el ->
                val text = el.text().trim()
                val lowerText = text.lowercase()
                val href = el.absUrl("href")
                val lowerHref = href.lowercase()
                if (text.length in 2..24 &&
                    href.startsWith("http") &&
                    junkWords.none { lowerText == it || lowerText.contains(it) || lowerHref.contains("/$it") }
                ) {
                    MediaCategory(id = href, title = text, url = href)
                } else null
            }
            .distinctBy { it.id }
            .distinctBy { it.title.lowercase() }
            .take(24)
    }

    override suspend fun getItems(
        category: MediaCategory?,
        sort: SortOrder,
        orientation: ContentOrientation,
        page: Int
    ): List<MediaItem> {
        val base = when {
            category != null -> category.url
            orientation == ContentOrientation.GAY -> "${source.baseUrl.trimEnd('/')}/gay"
            orientation == ContentOrientation.TRANS -> "${source.baseUrl.trimEnd('/')}/trans"
            else -> source.baseUrl
        }
        val url = if (page <= 1) {
            base
        } else {
            val sep = if (base.contains("?")) "&" else "?"
            "$base${sep}page=$page"
        }
        val html = HttpClient.fetchString(url)
        val doc = Jsoup.parse(html, source.baseUrl)
        if (cachedSearchTemplate == null) detectSearchTemplate(doc)
        return extractMediaCards(doc)
    }

    override suspend fun search(
        query: String,
        orientation: ContentOrientation,
        page: Int
    ): List<MediaItem> {
        val orientedQuery = when (orientation) {
            ContentOrientation.GAY -> "${query.trim()} gay"
            ContentOrientation.TRANS -> "${query.trim()} trans"
            ContentOrientation.STRAIGHT -> query.trim()
        }
        val encoded = URLEncoder.encode(orientedQuery, "UTF-8")
        val template = cachedSearchTemplate
        val candidateUrls = buildList {
            if (template != null) add(template.replace("{q}", encoded))
            val base = source.baseUrl.trimEnd('/')
            add("$base/search/$encoded/")
            add("$base/?s=$encoded")
            add("$base/search?q=$encoded")
            add("$base/?k=$encoded")
        }

        for (url in candidateUrls) {
            val items = runCatching {
                val html = HttpClient.fetchString(url)
                extractMediaCards(Jsoup.parse(html, source.baseUrl))
            }.getOrDefault(emptyList())
            if (items.isNotEmpty()) return items
        }
        return emptyList()
    }

    override suspend fun resolveStreams(item: MediaItem): List<StreamOption> {
        val html = runCatching { HttpClient.fetchString(item.pageUrl) }.getOrNull().orEmpty()
        val headers = mapOf("Referer" to item.pageUrl, "User-Agent" to HttpClient.DEFAULT_USER_AGENT)
        val streams = mutableListOf<StreamOption>()

        val doc = Jsoup.parse(html, item.pageUrl)
        doc.select("video source, video").forEach { el ->
            val src = el.absUrl("src").ifBlank { el.attr("data-src") }
            if (src.startsWith("http")) {
                streams.add(
                    StreamOption(
                        quality = el.attr("label").ifBlank { el.attr("title").ifBlank { "HD" } },
                        url = src,
                        isHls = src.contains(".m3u8", ignoreCase = true),
                        headers = headers
                    )
                )
            }
        }

        val regex = Regex("""https?:\\?/\\?/[^"'\s<>\\]+\.(?:m3u8|mp4)(?:\?[^"'\s<>\\]*)?""", RegexOption.IGNORE_CASE)
        regex.findAll(html).forEach { match ->
            val url = match.value.replace("\\/", "/")
            if (!url.contains("preview", true) && !url.contains("thumb", true) && streams.none { it.url == url }) {
                streams.add(
                    StreamOption(
                        quality = if (url.contains(".m3u8", true)) "Auto (HLS)" else "MP4",
                        url = url,
                        isHls = url.contains(".m3u8", true),
                        headers = headers
                    )
                )
            }
        }

        if (streams.isNotEmpty()) return streams
        return WebViewStreamSniffer.sniffStreams(context, item.pageUrl)
    }

    private fun detectSearchTemplate(doc: org.jsoup.nodes.Document) {
        val form = doc.selectFirst("form[action*='search'], form:has(input[type='search']), form:has(input[name='q']), form:has(input[name='s'])")
            ?: return
        val action = form.absUrl("action").ifBlank { source.baseUrl }
        val inputName = form.selectFirst("input[type='search'], input[name='q'], input[name='s'], input[name='k'], input[name='search'], input[type='text']")
            ?.attr("name")
            ?.ifBlank { "q" } ?: "q"
        val sep = if (action.contains("?")) "&" else "?"
        cachedSearchTemplate = "$action${sep}$inputName={q}"
    }

    private fun extractMediaCards(doc: org.jsoup.nodes.Document): List<MediaItem> {
        val durationRegex = Regex("""\b\d{1,2}:\d{2}(?::\d{2})?\b""")
        val items = mutableListOf<MediaItem>()

        doc.select("a:has(img)").forEach { link ->
            val pageUrl = link.absUrl("href")
            if (!pageUrl.startsWith("http") || pageUrl == source.baseUrl) return@forEach

            val img = link.selectFirst("img") ?: return@forEach
            val thumb = img.absUrl("data-src").ifBlank {
                img.absUrl("data-original").ifBlank {
                    img.absUrl("data-thumb").ifBlank {
                        img.absUrl("src")
                    }
                }
            }
            if (!thumb.startsWith("http") || thumb.endsWith(".svg", true)) return@forEach

            val parentText = link.parent()?.text().orEmpty()
            val title = link.attr("title").trim()
                .ifBlank { img.attr("alt").trim() }
                .ifBlank { link.text().trim() }
                .ifBlank { link.parent()?.selectFirst("h2, h3, h4, .title")?.text()?.trim().orEmpty() }

            if (title.length < 2) return@forEach

            val duration = durationRegex.find(link.text())?.value
                ?: durationRegex.find(parentText)?.value
            val preview = img.attr("data-mediabook").ifBlank {
                img.attr("data-preview").ifBlank {
                    img.attr("data-webm").ifBlank { null }
                }
            }

            items.add(
                MediaItem(
                    id = "${source.id}_${pageUrl.hashCode()}",
                    sourceId = source.id,
                    title = title.take(120),
                    thumbnailUrl = thumb,
                    previewVideoUrl = preview,
                    pageUrl = pageUrl,
                    durationLabel = duration,
                    isLive = source.type == SourceType.LIVE_CAM
                )
            )
        }

        return items.distinctBy { it.pageUrl }.take(60)
    }
}
