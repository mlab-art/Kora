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
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder

class StripchatProvider(
    private val context: Context,
    override val source: MediaSource
) : MediaProvider {

    private val apiHeaders = mapOf(
        "User-Agent" to "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36",
        "Referer" to "https://stripchat.com/",
        "Origin" to "https://stripchat.com",
        "Accept" to "application/json, text/plain, */*"
    )

    override suspend fun getCategories(): List<MediaCategory> = listOf(
        MediaCategory("girls", "Девушки", "girls"),
        MediaCategory("couples", "Пары", "couples"),
        MediaCategory("men", "Парни", "men"),
        MediaCategory("trans", "Трансы", "trans")
    )

    override suspend fun getItems(
        category: MediaCategory?,
        sort: SortOrder,
        orientation: ContentOrientation,
        page: Int
    ): List<MediaItem> {
        val tag = category?.id ?: "girls"
        val limit = 36
        val offset = ((page - 1).coerceAtLeast(0)) * limit
        val url = "https://stripchat.com/api/front/models?limit=$limit&offset=$offset&primaryTag=$tag&sortBy=stripRanking"
        val raw = HttpClient.fetchString(url, apiHeaders)
        return parseModels(raw)
    }

    override suspend fun search(
        query: String,
        orientation: ContentOrientation,
        page: Int
    ): List<MediaItem> {
        val q = URLEncoder.encode(query.trim(), "UTF-8")
        val url = "https://stripchat.com/api/front/v4/models/search/group/username?query=$q&limit=36&primaryTag=girls"
        return parseModels(HttpClient.fetchString(url, apiHeaders))
    }

    override suspend fun resolveStreams(item: MediaItem): List<StreamOption> {
        val username = item.pageUrl.trimEnd('/').substringAfterLast("/")
        val idFromItem = item.id.removePrefix("${source.id}_").takeIf { it.all(Char::isDigit) && it.isNotBlank() }
        val streamHeaders = mapOf(
            "Referer" to "https://stripchat.com/",
            "Origin" to "https://stripchat.com",
            "User-Agent" to apiHeaders["User-Agent"]!!
        )

        var resolvedModelId = idFromItem.orEmpty()
        var customHost: String? = null

        runCatching {
            val raw = HttpClient.fetchString(
                "https://stripchat.com/api/front/v2/models/username/$username/cam",
                apiHeaders
            )
            val json = JSONObject(raw)
            val cam = json.optJSONObject("cam")
            val streamName = cam?.optString("streamName").orEmpty().trim()
            val userObj = json.optJSONObject("user")?.optJSONObject("user")
            val apiId = streamName.ifBlank { userObj?.optString("id").orEmpty().trim() }
            if (apiId.isNotBlank()) resolvedModelId = apiId

            val viewServers = cam?.optJSONObject("viewServers")
            val hlsHost = viewServers?.optString("flashphoner-hls")?.ifBlank { null }
                ?: viewServers?.optString("hls-cmaf")?.ifBlank { null }
            if (!hlsHost.isNullOrBlank()) {
                customHost = hlsHost.removePrefix("https://").removePrefix("http://").trimEnd('/')
            }
        }

        val options = mutableListOf<StreamOption>()
        if (resolvedModelId.isNotBlank()) {
            val query = "?playlistType=standard"
            val hosts = buildList {
                customHost?.let { add(it) }
                add("edge-hls.doppiocdn.com")
                add("edge-hls.doppiocdn.org")
                add("edge-hls.doppiocdn.net")
            }.distinct()

            hosts.forEachIndexed { idx, host ->
                options.add(
                    StreamOption(
                        quality = if (idx == 0) "LIVE (HD)" else "LIVE CDN ${idx + 1}",
                        url = "https://$host/hls/$resolvedModelId/master/${resolvedModelId}_auto.m3u8$query",
                        isHls = true,
                        isWebEmbed = false,
                        headers = streamHeaders
                    )
                )
            }
        }

        return options.distinctBy { it.url }
    }

    private fun parseModels(raw: String): List<MediaItem> {
        val json = JSONObject(raw)
        val models: JSONArray = json.optJSONArray("models")
            ?: json.optJSONObject("data")?.optJSONArray("models")
            ?: return emptyList()

        val result = mutableListOf<MediaItem>()
        for (i in 0 until models.length()) {
            val m = models.optJSONObject(i) ?: continue
            val username = m.optString("username").trim()
            if (username.isBlank()) continue

            val numericId = m.optString("id").trim()
            val rawThumb = listOf(
                m.optString("previewUrlThumbBig"),
                m.optString("snapshotUrl"),
                m.optString("avatarUrl")
            ).firstOrNull { it.startsWith("http") || it.startsWith("//") }.orEmpty()

            val thumb = if (rawThumb.startsWith("//")) "https:$rawThumb" else rawThumb
            if (thumb.isBlank()) continue

            val viewers = m.optInt("viewersCount", 0)
            val isHd = m.optBoolean("isHd", false)

            result.add(
                MediaItem(
                    id = "${source.id}_${numericId.ifBlank { username }}",
                    sourceId = source.id,
                    title = username,
                    thumbnailUrl = thumb,
                    pageUrl = "${source.baseUrl}/$username",
                    viewersCount = viewers,
                    qualityLabel = if (isHd) "HD" else null,
                    isLive = true
                )
            )
        }
        return result
    }
}
