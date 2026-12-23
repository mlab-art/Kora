package com.kora.app.data.provider

import android.content.Context
import com.kora.app.data.network.HttpClient
import com.kora.app.domain.model.ContentOrientation
import com.kora.app.domain.model.MediaCategory
import com.kora.app.domain.model.MediaItem
import com.kora.app.domain.model.MediaSource
import com.kora.app.domain.model.SortOrder
import com.kora.app.domain.model.StreamOption
import com.kora.app.domain.provider.MediaProvider
import org.json.JSONArray
import java.net.URI
import java.net.URLEncoder

class BeegProvider(
    private val context: Context,
    override val source: MediaSource
) : MediaProvider {

    private val apiHeaders = mapOf(
        "User-Agent" to HttpClient.DEFAULT_USER_AGENT,
        "Referer" to "https://beeg.com/",
        "Origin" to "https://beeg.com",
        "Accept" to "application/json, text/plain, */*"
    )

    override val supportedOrientations: List<ContentOrientation> = listOf(
        ContentOrientation.STRAIGHT,
        ContentOrientation.GAY,
        ContentOrientation.TRANS
    )

    override suspend fun getCategories(): List<MediaCategory> {
        // Curated genre categories (Beeg's /tag/recommends mixes in mostly performers/studios)
        val curatedGenres = listOf(
            "amateur" to "Amateur",
            "anal" to "Anal",
            "asian" to "Asian",
            "bbw" to "BBW",
            "bigass" to "Big Ass",
            "bigcock" to "Big Cock",
            "bigtits" to "Big Tits",
            "blonde" to "Blonde",
            "blowjob" to "Blowjob",
            "brunette" to "Brunette",
            "creampie" to "Creampie",
            "cumshot" to "Cumshot",
            "deepthroat" to "Deepthroat",
            "ebony" to "Ebony",
            "fetish" to "Fetish",
            "gangbang" to "Gangbang",
            "hardcore" to "Hardcore",
            "indian" to "Indian",
            "interracial" to "Interracial",
            "japanese" to "Japanese",
            "latina" to "Latina",
            "lesbian" to "Lesbian",
            "lingerie" to "Lingerie",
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
            "stepmom" to "Stepmom",
            "stockings" to "Stockings",
            "teen" to "Teen",
            "threesome" to "Threesome",
            "vintage" to "Vintage"
        )
        return curatedGenres.map { (slug, title) ->
            MediaCategory(id = slug, title = title, url = slug)
        }
    }

    override suspend fun getItems(
        category: MediaCategory?,
        sort: SortOrder,
        orientation: ContentOrientation,
        page: Int
    ): List<MediaItem> {
        val limit = 48
        val offset = ((page - 1).coerceAtLeast(0)) * limit
        val slug = when {
            category != null -> category.url.lowercase()
            orientation == ContentOrientation.GAY -> "gay"
            orientation == ContentOrientation.TRANS -> "shemale"
            else -> "index"
        }
        val sortParam = when (sort) {
            SortOrder.TOP_RATED -> "&sort=popular"
            SortOrder.POPULAR -> "&sort=views"
            else -> ""
        }
        val url = "https://store.externulls.com/tag/videos/${URLEncoder.encode(slug, "UTF-8")}?limit=$limit&offset=$offset$sortParam"
        val raw = runCatching { HttpClient.fetchString(url, apiHeaders) }.getOrNull().orEmpty()
        return parseVideos(raw)
    }

    override suspend fun search(
        query: String,
        orientation: ContentOrientation,
        page: Int
    ): List<MediaItem> {
        val limit = 48
        val offset = ((page - 1).coerceAtLeast(0)) * limit
        val slug = query.trim().lowercase().replace(Regex("[^a-z0-9]+"), "")
        if (slug.isBlank()) return emptyList()
        val url = "https://store.externulls.com/tag/videos/${URLEncoder.encode(slug, "UTF-8")}?limit=$limit&offset=$offset"
        val raw = runCatching { HttpClient.fetchString(url, apiHeaders) }.getOrNull().orEmpty()
        val items = parseVideos(raw)
        if (items.isNotEmpty()) return items
        // Fallback: try hyphenated slug
        val hyphenSlug = query.trim().lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-')
        if (hyphenSlug.isNotBlank() && hyphenSlug != slug) {
            val url2 = "https://store.externulls.com/tag/videos/${URLEncoder.encode(hyphenSlug, "UTF-8")}?limit=$limit&offset=$offset"
            return parseVideos(runCatching { HttpClient.fetchString(url2, apiHeaders) }.getOrNull().orEmpty())
        }
        return emptyList()
    }

    override suspend fun resolveStreams(item: MediaItem): List<StreamOption> {
        val fileId = item.id.removePrefix("${source.id}_").takeIf { it.all(Char::isDigit) }
            ?: item.pageUrl.substringAfterLast("/").takeIf { it.all(Char::isDigit) }
            ?: return emptyList()

        val playPath = runCatching {
            HttpClient.fetchString("https://store.externulls.com/video/play_url/$fileId", apiHeaders)
        }.getOrNull()?.trim()?.trim('"').orEmpty()
        if (playPath.isBlank()) return emptyList()

        val masterUrl = if (playPath.startsWith("http")) playPath else "https://video.beeg.com/${playPath.trimStart('/')}"
        val streamHeaders = mapOf(
            "User-Agent" to HttpClient.DEFAULT_USER_AGENT,
            "Referer" to "https://beeg.com/",
            "Origin" to "https://beeg.com"
        )

        val streams = mutableListOf<StreamOption>()
        // Parse variant playlists from the master m3u8 so user gets explicit 1080p / 720p / 480p choices
        val masterBody = runCatching { HttpClient.fetchString(masterUrl, streamHeaders) }.getOrNull().orEmpty()
        if (masterBody.contains("#EXT-X-STREAM-INF")) {
            val lines = masterBody.lines().map { it.trim() }
            val baseUri = runCatching { URI(masterUrl) }.getOrNull()
            for (i in lines.indices) {
                val line = lines[i]
                if (!line.startsWith("#EXT-X-STREAM-INF")) continue
                val nextUrlLine = lines.drop(i + 1).firstOrNull { it.isNotBlank() && !it.startsWith("#") } ?: continue
                val resolvedUrl = runCatching {
                    if (nextUrlLine.startsWith("http")) nextUrlLine else baseUri?.resolve(nextUrlLine)?.toString()
                }.getOrNull() ?: continue
                val resHeight = Regex("""RESOLUTION=\d+x(\d+)""").find(line)?.groupValues?.get(1)?.toIntOrNull()
                val label = when {
                    resHeight == null -> "HD (HLS)"
                    resHeight >= 2000 -> "4K (HLS)"
                    else -> "${resHeight}p (HLS)"
                }
                streams.add(StreamOption(label, resolvedUrl, isHls = true, headers = streamHeaders))
            }
        }
        streams.add(StreamOption("Auto (HLS)", masterUrl, isHls = true, headers = streamHeaders))
        return streams.distinctBy { it.url }
    }

    private fun parseVideos(rawJson: String): List<MediaItem> {
        if (rawJson.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(rawJson)
            val items = mutableListOf<MediaItem>()
            for (i in 0 until arr.length()) {
                val entry = arr.optJSONObject(i) ?: continue
                val fileObj = entry.optJSONObject("file") ?: continue
                val fileId = fileObj.optLong("id", 0L)
                if (fileId <= 0L) continue

                var title = ""
                val dataArr = fileObj.optJSONArray("data")
                if (dataArr != null) {
                    for (j in 0 until dataArr.length()) {
                        val d = dataArr.optJSONObject(j) ?: continue
                        if (d.optString("cd_column") == "sf_name") {
                            title = d.optString("cd_value").trim()
                            break
                        }
                    }
                }
                if (title.isBlank()) {
                    val tagsArr = entry.optJSONArray("tags")
                    if (tagsArr != null && tagsArr.length() > 0) {
                        title = tagsArr.optJSONObject(0)?.optString("tg_name")?.trim().orEmpty()
                    }
                }
                if (title.isBlank()) title = "Beeg #$fileId"

                var thumbIdx = 0
                val factsArr = entry.optJSONArray("fc_facts")
                if (factsArr != null && factsArr.length() > 0) {
                    val thumbsArr = factsArr.optJSONObject(0)?.optJSONArray("fc_thumbs")
                    if (thumbsArr != null && thumbsArr.length() > 0) {
                        thumbIdx = thumbsArr.optInt(0, 0)
                    }
                }
                val thumbUrl = "https://thumbs.externulls.com/videos/$fileId/$thumbIdx.webp?size=480x270"
                val durationSec = fileObj.optInt("fl_duration", 0)
                val durationLabel = if (durationSec > 0) {
                    val mins = durationSec / 60
                    val secs = durationSec % 60
                    "%d:%02d".format(mins, secs)
                } else null
                val height = fileObj.optInt("fl_height", 0)
                val qualityLabel = when {
                    height >= 2000 -> "4K"
                    height >= 1000 -> "1080p"
                    height >= 700 -> "720p"
                    else -> "HD"
                }

                items.add(
                    MediaItem(
                        id = "${source.id}_$fileId",
                        sourceId = source.id,
                        title = title,
                        thumbnailUrl = thumbUrl,
                        pageUrl = "https://beeg.com/$fileId",
                        durationLabel = durationLabel,
                        qualityLabel = qualityLabel
                    )
                )
            }
            items.distinctBy { it.id }
        }.getOrDefault(emptyList())
    }
}
