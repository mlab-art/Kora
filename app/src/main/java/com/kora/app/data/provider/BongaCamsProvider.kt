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

class BongaCamsProvider(
    private val context: Context,
    override val source: MediaSource
) : MediaProvider {

    private val hostBase = source.baseUrl.trimEnd('/')

    private val apiHeaders = mapOf(
        "User-Agent" to "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36",
        "Referer" to "$hostBase/",
        "Origin" to hostBase,
        "X-Requested-With" to "XMLHttpRequest"
    )

    private val bongaFallbackHeaders = mapOf(
        "User-Agent" to "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36",
        "Referer" to "https://bongacams.com/",
        "Origin" to "https://bongacams.com",
        "X-Requested-With" to "XMLHttpRequest"
    )

    override suspend fun getCategories(): List<MediaCategory> = listOf(
        MediaCategory("female", "Девушки", "female"),
        MediaCategory("couples", "Пары", "couples"),
        MediaCategory("male", "Парни", "male"),
        MediaCategory("transsexual", "Транс", "transsexual"),
        MediaCategory("new", "Новые", "new")
    )

    override suspend fun getItems(
        category: MediaCategory?,
        sort: SortOrder,
        orientation: ContentOrientation,
        page: Int
    ): List<MediaItem> {
        val tab = category?.id ?: when (orientation) {
            ContentOrientation.STRAIGHT -> "female"
            ContentOrientation.GAY -> "male"
            ContentOrientation.TRANS -> "transsexual"
        }
        val limit = 36
        val offset = ((page - 1).coerceAtLeast(0)) * limit
        val query = "livetab=$tab&online_only=true&offset=$offset&limit=$limit"
        val primary = runCatching {
            parseModels(HttpClient.fetchString("$hostBase/tools/listing_v3.php?$query", apiHeaders))
        }.getOrDefault(emptyList())
        if (primary.isNotEmpty() || hostBase.contains("bongacams.com")) {
            return primary
        }
        // Fallback for white-label mirrors (e.g. runetki.com) via Russian BongaCams endpoint
        val fallbackHost = if (source.id == "runetki") "https://ru.bongacams.com" else "https://bongacams.com"
        return parseModels(HttpClient.fetchString("$fallbackHost/tools/listing_v3.php?$query", bongaFallbackHeaders))
    }

    override suspend fun search(
        query: String,
        orientation: ContentOrientation,
        page: Int
    ): List<MediaItem> {
        val q = URLEncoder.encode(query.trim(), "UTF-8")
        val tab = when (orientation) {
            ContentOrientation.STRAIGHT -> "female"
            ContentOrientation.GAY -> "male"
            ContentOrientation.TRANS -> "transsexual"
        }
        val params = "livetab=$tab&online_only=true&search=$q&offset=0&limit=36"
        val primary = runCatching {
            parseModels(HttpClient.fetchString("$hostBase/tools/listing_v3.php?$params", apiHeaders))
        }.getOrDefault(emptyList())
        if (primary.isNotEmpty() || hostBase.contains("bongacams.com")) {
            return primary
        }
        return parseModels(HttpClient.fetchString("https://bongacams.com/tools/listing_v3.php?$params", bongaFallbackHeaders))
    }

    override suspend fun resolveStreams(item: MediaItem): List<StreamOption> {
        val username = item.pageUrl.trimEnd('/').substringAfterLast("/")
        val streamHeaders = mapOf(
            "Referer" to "$hostBase/$username",
            "Origin" to hostBase,
            "User-Agent" to apiHeaders["User-Agent"]!!
        )

        val amfEndpoints = buildList {
            add("$hostBase/tools/amf.php" to apiHeaders)
            if (!hostBase.contains("bongacams.com")) {
                add("https://bongacams.com/tools/amf.php" to bongaFallbackHeaders)
            }
        }

        // POST to amf.php getRoomData to obtain localData.videoServerUrl
        for ((endpoint, headers) in amfEndpoints) {
            val resolved = runCatching {
                val response = HttpClient.postForm(
                    url = endpoint,
                    formParams = listOf(
                        "method" to "getRoomData",
                        "args[]" to username,
                        "args[]" to "false"
                    ),
                    headers = headers
                )
                val json = JSONObject(response)
                val localData = json.optJSONObject("localData")
                val serverUrl = localData?.optString("videoServerUrl")?.replace("\\/", "/").orEmpty()
                val performerUser = json.optJSONObject("performerData")?.optString("username")?.ifBlank { username } ?: username
                if (serverUrl.isNotBlank()) {
                    val baseServer = when {
                        serverUrl.startsWith("http") -> serverUrl
                        serverUrl.startsWith("//") -> "https:$serverUrl"
                        else -> "https://$serverUrl"
                    }.trimEnd('/')
                    listOf(
                        StreamOption(
                            quality = "LIVE (HLS)",
                            url = "$baseServer/hls/stream_$performerUser/public-aac/stream_$performerUser/chunks.m3u8",
                            isHls = true,
                            headers = streamHeaders
                        ),
                        StreamOption(
                            quality = "LIVE Backup (HLS)",
                            url = "$baseServer/hls/stream_$performerUser/playlist.m3u8",
                            isHls = true,
                            headers = streamHeaders
                        )
                    )
                } else {
                    emptyList()
                }
            }.getOrDefault(emptyList())
            if (resolved.isNotEmpty()) return resolved
        }

        return WebViewStreamSniffer.sniffStreams(context, item.pageUrl)
    }

    private fun parseModels(raw: String): List<MediaItem> {
        val modelsArray: JSONArray = runCatching {
            JSONObject(raw).optJSONArray("models")
        }.getOrNull() ?: runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()

        val result = mutableListOf<MediaItem>()
        for (i in 0 until modelsArray.length()) {
            val m = modelsArray.optJSONObject(i) ?: continue
            val username = m.optString("username").ifBlank { m.optString("display_name") }.trim()
            if (username.isBlank()) continue

            val profileImages = m.optJSONObject("profile_images")
            val rawThumb = listOf(
                profileImages?.optString("thumbnail_image_big_live"),
                profileImages?.optString("thumbnail_image_medium_live"),
                profileImages?.optString("thumbnail_image_small_live"),
                profileImages?.optString("thumbnail_image_big"),
                m.optString("es_thumb_image"),
                m.optString("thumb_image"),
                m.optString("image_url")
            ).firstOrNull { !it.isNullOrBlank() }
                ?.replace("{ext}", "jpg")
                ?.replace("\\/", "/")
                .orEmpty()

            val thumb = when {
                rawThumb.startsWith("http") -> rawThumb
                rawThumb.startsWith("//") -> "https:$rawThumb"
                rawThumb.startsWith("/") -> "https://bongacams.com$rawThumb"
                else -> "https://i.bcvcdn.com/thumbs/live/$username.jpg"
            }

            val viewers = m.optInt("members_count", 0)
            val isHd = m.optBoolean("hd_cam", false) || m.optBoolean("is_hd", false)

            result.add(
                MediaItem(
                    id = "${source.id}_$username",
                    sourceId = source.id,
                    title = m.optString("display_name").ifBlank { username },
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
