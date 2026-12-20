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
import org.json.JSONObject
import java.net.URLEncoder

class ChaturbateProvider(
    private val context: Context,
    override val source: MediaSource
) : MediaProvider {

    private val headers = mapOf(
        "User-Agent" to "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36",
        "Referer" to "https://chaturbate.com/",
        "Origin" to "https://chaturbate.com",
        "X-Requested-With" to "XMLHttpRequest"
    )

    override suspend fun getCategories(): List<MediaCategory> = listOf(
        MediaCategory("f", "Девушки", "f"),
        MediaCategory("c", "Пары", "c"),
        MediaCategory("m", "Парни", "m"),
        MediaCategory("t", "Транс", "t")
    )

    override suspend fun getItems(
        category: MediaCategory?,
        sort: SortOrder,
        orientation: ContentOrientation,
        page: Int
    ): List<MediaItem> {
        val limit = 36
        val offset = ((page - 1).coerceAtLeast(0)) * limit
        val gender = category?.id ?: when (orientation) {
            ContentOrientation.STRAIGHT -> "f"
            ContentOrientation.GAY -> "m"
            ContentOrientation.TRANS -> "t"
        }
        val url = "https://chaturbate.com/api/ts/roomlist/room-list/?limit=$limit&offset=$offset&genders=$gender"
        return parseRooms(HttpClient.fetchString(url, headers))
    }

    override suspend fun search(
        query: String,
        orientation: ContentOrientation,
        page: Int
    ): List<MediaItem> {
        val tag = URLEncoder.encode(query.trim().lowercase().replace(" ", ""), "UTF-8")
        val limit = 36
        val offset = ((page - 1).coerceAtLeast(0)) * limit
        val gender = when (orientation) {
            ContentOrientation.STRAIGHT -> "f"
            ContentOrientation.GAY -> "m"
            ContentOrientation.TRANS -> "t"
        }
        val url = "https://chaturbate.com/api/ts/roomlist/room-list/?limit=$limit&offset=$offset&genders=$gender&hashtags=$tag"
        return parseRooms(HttpClient.fetchString(url, headers))
    }

    override suspend fun resolveStreams(item: MediaItem): List<StreamOption> {
        val username = item.pageUrl.trimEnd('/').substringAfterLast("/")
        val streamHeaders = mapOf(
            "Referer" to "https://chaturbate.com/",
            "Origin" to "https://chaturbate.com",
            "User-Agent" to headers["User-Agent"]!!
        )

        // 1. Primary: official public chatvideocontext JSON API (gives clean hls_source directly)
        runCatching {
            val apiUrl = "https://chaturbate.com/api/chatvideocontext/$username/"
            val raw = HttpClient.fetchString(apiUrl, headers)
            val json = JSONObject(raw)
            val hls = json.optString("hls_source").replace("\\/", "/").trim()
            if (hls.startsWith("http")) {
                return listOf(StreamOption("LIVE (HLS)", hls, isHls = true, headers = streamHeaders))
            }
        }

        // 2. Fallback: HTML page regex decoding unicode escapes
        val html = runCatching { HttpClient.fetchString(item.pageUrl, streamHeaders) }.getOrNull().orEmpty()
        val decoded = html
            .replace("\\u0022", "\"")
            .replace("\\u002F", "/")
            .replace("\\u002D", "-")
            .replace("\\u003A", ":")
            .replace("\\/", "/")

        val streams = mutableListOf<StreamOption>()
        Regex(""""hls_source"\s*:\s*"(https?://[^"]+\.m3u8[^"]*)"""").find(decoded)?.groupValues?.get(1)?.let { hls ->
            streams.add(StreamOption("LIVE (HLS)", hls, isHls = true, headers = streamHeaders))
        }

        if (streams.isNotEmpty()) return streams.sortedByDescending { JsonUtils.qualityRank(it.quality, it.isHls) }
        return WebViewStreamSniffer.sniffStreams(context, item.pageUrl)
    }

    private fun parseRooms(raw: String): List<MediaItem> {
        val json = JSONObject(raw)
        val rooms = json.optJSONArray("rooms") ?: return emptyList()
        val result = mutableListOf<MediaItem>()
        for (i in 0 until rooms.length()) {
            val room = rooms.optJSONObject(i) ?: continue
            val username = room.optString("username").trim()
            if (username.isBlank()) continue
            val thumb = room.optString("img").ifBlank { room.optString("image_url") }
            val viewers = room.optInt("num_users", 0)
            val isHd = room.optBoolean("is_hd", false)
            result.add(
                MediaItem(
                    id = "${source.id}_$username",
                    sourceId = source.id,
                    title = username,
                    thumbnailUrl = thumb,
                    pageUrl = "${source.baseUrl}/$username/",
                    viewersCount = viewers,
                    qualityLabel = if (isHd) "HD" else null,
                    isLive = true
                )
            )
        }
        return result
    }
}
