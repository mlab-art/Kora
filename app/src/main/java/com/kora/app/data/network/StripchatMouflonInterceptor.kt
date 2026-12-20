package com.kora.app.data.network

import android.util.Base64
import android.util.Log
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import java.security.MessageDigest

/**
 * Native OkHttp interceptor that transparently decodes Stripchat's `#EXT-X-MOUFLON`
 * v2 HLS playlists:
 * 1) On master playlists (`_auto.m3u8`), finds a supported `PSCH:v2:<pkey>` and appends
 *    `&psch=v2&pkey=<pkey>` to every variant `.m3u8` URL so doppiocdn serves live media
 *    instead of `#EXT-X-MOUFLON-ADVERT`.
 * 2) On variant playlists, XOR-decodes `#EXT-X-MOUFLON:FILE:<base64>` using SHA-256(pdkey)
 *    and replaces the stub `media.mp4` URI with the real live segment filename.
 */
object StripchatMouflonInterceptor : Interceptor {

    private val keyMap = mapOf(
        "Ook7quaiNgiyuhai" to "EQueeGh2kaewa3ch",
        "Zeechoej4aleeshi" to "ubahjae7goPoodah",
        "Zokee2OhPh9kugh4" to "Quei7ohj8aighae2",
        "Tho6aeh3ahgh4iey" to "Phoh7aeh6iey4sho"
    )

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val response = chain.proceed(request)
        val url = request.url.toString()

        if (!response.isSuccessful ||
            !url.contains("doppiocdn", ignoreCase = true) ||
            !url.contains(".m3u8", ignoreCase = true)
        ) {
            return response
        }

        val bodyString = response.body?.string() ?: return response
        val rewritten = when {
            bodyString.contains("#EXT-X-STREAM-INF") -> rewriteMasterPlaylist(bodyString)
            bodyString.contains("#EXT-X-MOUFLON:FILE:") || bodyString.contains("#EXT-X-MOUFLON:URI:") -> {
                val pkeyFromUrl = request.url.queryParameter("pkey")
                rewriteVariantPlaylist(bodyString, pkeyFromUrl)
            }
            else -> bodyString
        }

        if (bodyString.contains("#EXT-X-MOUFLON-ADVERT")) {
            Log.w("StripchatM3U8", "Still got ADVERT for $url")
        }

        return response.newBuilder()
            .body(rewritten.toResponseBody("application/vnd.apple.mpegurl".toMediaTypeOrNull()))
            .build()
    }

    private fun rewriteMasterPlaylist(playlist: String): String {
        val advertisedKeys = Regex("""#EXT-X-MOUFLON:PSCH:v2:([^\s,]+)""")
            .findAll(playlist)
            .map { it.groupValues[1].trim() }
            .toList()

        val chosenPkey = advertisedKeys.firstOrNull { keyMap.containsKey(it) }
            ?: "Ook7quaiNgiyuhai"

        return playlist.lines().joinToString("\n") { line ->
            val trimmed = line.trim()
            if (!trimmed.startsWith("#") && trimmed.contains(".m3u8")) {
                val sep = if (trimmed.contains("?")) "&" else "?"
                if (trimmed.contains("pkey=")) {
                    trimmed
                } else {
                    "$trimmed${sep}psch=v2&pkey=$chosenPkey"
                }
            } else {
                line
            }
        }
    }

    private fun rewriteVariantPlaylist(playlist: String, pkeyFromUrl: String?): String {
        val pschMatch = Regex("""#EXT-X-MOUFLON:PSCH:(v\d+):([^\s,]+)""").find(playlist)
        val version = pschMatch?.groupValues?.get(1) ?: "v2"
        val pkeyFromHeader = pschMatch?.groupValues?.get(2)
        val activePkey = pkeyFromUrl ?: pkeyFromHeader ?: "Ook7quaiNgiyuhai"
        val pdkey = keyMap[activePkey] ?: keyMap.values.first()
        val keyHash = MessageDigest.getInstance("SHA-256").digest(pdkey.toByteArray(Charsets.UTF_8))

        val lines = playlist.lines()
        val out = ArrayList<String>(lines.size)
        var pendingReplacement: String? = null

        for (line in lines) {
            when {
                line.startsWith("#EXT-X-MOUFLON:FILE:") -> {
                    val encoded = line.removePrefix("#EXT-X-MOUFLON:FILE:").trim()
                    pendingReplacement = decodeToken(encoded, keyHash, preferReversed = (version == "v2"))
                }
                line.startsWith("#EXT-X-MOUFLON:URI:") -> {
                    val rawUri = line.removePrefix("#EXT-X-MOUFLON:URI:").trim()
                    pendingReplacement = decodeMouflonUri(rawUri, keyHash, preferReversed = (version == "v2"))
                }
                line.startsWith("#EXT-X-MOUFLON") -> Unit
                pendingReplacement != null && !line.startsWith("#") && line.isNotBlank() -> {
                    val replacement = pendingReplacement
                    val realLine = if (line.contains("/") && !replacement.contains("/")) {
                        line.substringBeforeLast("/") + "/" + replacement
                    } else {
                        replacement
                    }
                    out.add(realLine)
                    pendingReplacement = null
                }
                else -> out.add(line)
            }
        }
        return out.joinToString("\n")
    }

    private fun decodeMouflonUri(rawUri: String, keyHash: ByteArray, preferReversed: Boolean): String {
        val queryIdx = rawUri.indexOf('?')
        val pathPart = if (queryIdx >= 0) rawUri.substring(0, queryIdx) else rawUri
        val querySuffix = if (queryIdx >= 0) rawUri.substring(queryIdx) else ""

        // Do NOT split by '/' first — the Base64 token itself can contain '/' characters!
        // Format: https://.../156104630/156104630_720p_h264_8161_<BASE64_TOKEN>_1797707468.mp4
        val underscoreParts = pathPart.split('_')
        if (underscoreParts.size >= 2) {
            val encodedIdx = underscoreParts.size - 2
            val encodedToken = underscoreParts[encodedIdx]
            val decodedToken = decodeToken(encodedToken, keyHash, preferReversed)
            if (decodedToken != null) {
                val rebuilt = underscoreParts.toMutableList()
                rebuilt[encodedIdx] = decodedToken
                return rebuilt.joinToString("_") + querySuffix
            }
        }
        return rawUri
    }

    private fun decodeToken(encoded: String, keyHash: ByteArray, preferReversed: Boolean): String? {
        val candidates = if (preferReversed) listOf(encoded.reversed(), encoded) else listOf(encoded, encoded.reversed())
        for (cand in candidates) {
            val decoded = tryDecodeBase64Xor(cand, keyHash)
            if (decoded != null && isCleanSegmentToken(decoded)) {
                return decoded
            }
        }
        return null
    }

    private fun tryDecodeBase64Xor(b64: String, keyHash: ByteArray): String? {
        return runCatching {
            val normalized = b64.replace('-', '+').replace('_', '/')
            val padLen = (4 - (normalized.length % 4)) % 4
            val padded = normalized + "=".repeat(padLen)
            val bytes = Base64.decode(padded, Base64.DEFAULT)
            if (bytes.isEmpty()) return null
            val decoded = ByteArray(bytes.size) { i ->
                (bytes[i].toInt() xor keyHash[i % keyHash.size].toInt()).toByte()
            }
            String(decoded, Charsets.UTF_8).trim()
        }.getOrNull()
    }

    private fun isCleanSegmentToken(value: String): Boolean {
        if (value.isEmpty()) return false
        return value.all { ch ->
            ch in 'a'..'z' || ch in 'A'..'Z' || ch in '0'..'9' ||
                ch == '_' || ch == '-' || ch == '.' || ch == '/' || ch == ':'
        }
    }
}
