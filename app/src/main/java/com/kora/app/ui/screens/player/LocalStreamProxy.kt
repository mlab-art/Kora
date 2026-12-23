package com.kora.app.ui.screens.player

import android.content.Context
import android.util.Base64
import android.util.Log
import com.kora.app.data.network.HttpClient
import com.kora.app.data.network.StripchatMouflonInterceptor
import com.kora.app.data.provider.BuiltInSources
import com.kora.app.data.provider.ProviderRegistry
import com.kora.app.domain.model.MediaItem
import com.kora.app.domain.model.StreamOption
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Protocol
import okhttp3.Request
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.io.RandomAccessFile
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URI
import java.net.URLDecoder
import java.nio.ByteBuffer
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Lightweight HTTP/1.1 streaming & on-the-fly remux proxy running on the Phone's Wi-Fi LAN.
 * Guarantees compatibility with BOTH old and new Smart TVs (LG webOS, Samsung Tizen/Orsay,
 * Sony, Philips, Hisense, TCL) WITHOUT VPN on the TV:
 *  1. Direct MP4: bulletproof HEAD via Range: bytes=0-0 fallback (fixes CDNs that return 403/405
 *     on HEAD and fixes missing Content-Length that broke LG/Samsung seeking).
 *  2. HLS (.m3u8) -> On-the-fly MPEG-TS (video/mp2t) remux: selects best H.264/AVC variant
 *     (skipping AV1/VP9/HEVC that old TVs reject), decrypts AES-128 segments if needed, and
 *     streams continuous MPEG-TS with ?start=<sec> timestamp jumping!
 *  3. Local offline files: full HTTP Range (206) seeking.
 */
object LocalStreamProxy {
    const val PROXY_PORT = 47823

    private const val DLNA_FEATURES_SEEKABLE =
        "DLNA.ORG_OP=01;DLNA.ORG_CI=0;DLNA.ORG_FLAGS=01700000000000000000000000000000"
    // Bit 31 (SENDER_PACED) + Bit 24 (STREAMING) + Bit 20 (DLNA_V15), NO connection-stalling bit -> tells LG/Samsung it's a LIVE stream without Content-Length!
    private const val DLNA_FEATURES_LIVE_TS =
        "DLNA.ORG_PN=MPEG_TS_SD_EU_ISO;DLNA.ORG_OP=00;DLNA.ORG_CI=1;DLNA.ORG_FLAGS=8D100000000000000000000000000000"

    private const val DESKTOP_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"

    enum class ProxyMode {
        MP4,
        HLS_TO_TS,
        HLS_TO_FMP4,
        HLS_NATIVE
    }

    data class RegisteredProxyInfo(
        val token: String,
        val proxyUrl: String,
        val mimeType: String,
        val mode: ProxyMode,
        val isSeekableByRange: Boolean
    )

    private data class HlsSegment(
        val url: String,
        val durationSec: Double,
        val keyUrl: String? = null,
        val keyIv: ByteArray? = null,
        val sequence: Long = 0L
    )

    private data class RegisteredStream(
        @Volatile var stream: StreamOption,
        val proxyBaseUrl: String,
        val mode: ProxyMode,
        val appContext: Context? = null,
        val item: MediaItem? = null,
        @Volatile var lastRefreshMs: Long = 0L,
        @Volatile var cachedHlsSegments: List<HlsSegment>? = null,
        @Volatile var cachedHlsMediaUrl: String? = null,
        @Volatile var cachedInitMapUrl: String? = null,
        @Volatile var cachedAudioMediaUrl: String? = null,
        @Volatile var cachedAudioInitMapUrl: String? = null,
        @Volatile var isLiveHls: Boolean = false
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var serverJob: Job? = null
    @Volatile private var serverSocket: ServerSocket? = null
    private val streams = ConcurrentHashMap<String, RegisteredStream>()

    @Synchronized
    fun ensureStarted(): Boolean {
        val current = serverSocket
        if (current != null && !current.isClosed && serverJob?.isActive == true) return true
        return runCatching {
            val ss = ServerSocket().apply {
                reuseAddress = true
                bind(InetSocketAddress(PROXY_PORT))
            }
            serverSocket = ss
            serverJob = scope.launch {
                Log.d("KoraDlnaProxy", "LocalStreamProxy listening on :$PROXY_PORT")
                while (isActive && !ss.isClosed) {
                    val client = runCatching { ss.accept() }.getOrNull() ?: break
                    launch(Dispatchers.IO) {
                        handleClient(client)
                    }
                }
            }
            true
        }.onFailure {
            Log.e("KoraDlnaProxy", "Failed to start LocalStreamProxy: ${it.message}")
        }.getOrDefault(false)
    }

    /**
     * Registers a stream and automatically detects whether to serve it as:
     *  - MP4 (video/mp4, Range-seekable)
     *  - On-the-fly HLS -> MPEG-TS (video/mp2t, universally supported by old & new LG/Samsung TVs)
     *  - Native proxied HLS (only if HLS uses fMP4 .m4s segments that cannot be raw-concatenated as TS)
     */
    fun registerStream(
        stream: StreamOption,
        localWifiIp: String,
        startSec: Int = 0,
        preferNativeHls: Boolean = false,
        context: Context? = null,
        item: MediaItem? = null
    ): RegisteredProxyInfo? {
        if (!ensureStarted()) return null
        // Keep Android 14/15 background network & DNS alive while VLC / Smart TV streams from this proxy!
        context?.let { CastProxyService.start(it) }
        if (streams.size > 6) {
            streams.clear()
        }
        val token = UUID.randomUUID().toString().replace("-", "").take(12)
        val base = "http://$localWifiIp:$PROXY_PORT"
        val isHls = stream.isHls || stream.url.contains(".m3u8", ignoreCase = true)
        val appCtx = context?.applicationContext

        if (!isHls) {
            streams[token] = RegisteredStream(
                stream = stream,
                proxyBaseUrl = base,
                mode = ProxyMode.MP4,
                appContext = appCtx,
                item = item
            )
            return RegisteredProxyInfo(
                token = token,
                proxyUrl = "$base/v/$token/video.mp4",
                mimeType = "video/mp4",
                mode = ProxyMode.MP4,
                isSeekableByRange = true
            )
        }

        // For modern external players (VLC, MX Player, Web Video Caster) playing VOD HLS,
        // serve proxied .m3u8 directly so full timeline duration & native seeking work!
        if (preferNativeHls) {
            streams[token] = RegisteredStream(
                stream = stream,
                proxyBaseUrl = base,
                mode = ProxyMode.HLS_NATIVE,
                appContext = appCtx,
                item = item
            )
            return RegisteredProxyInfo(
                token = token,
                proxyUrl = "$base/v/$token/playlist.m3u8",
                mimeType = "application/vnd.apple.mpegurl",
                mode = ProxyMode.HLS_NATIVE,
                isSeekableByRange = false
            )
        }

        // Inspect HLS playlist upfront so we can choose universal MPEG-TS remux vs fMP4 stream (Stripchat)
        val resolved = runCatching { resolveHlsMediaPlaylist(stream, stream.url) }
            .onFailure { Log.w("KoraDlnaProxy", "resolveHlsMediaPlaylist error: ${it.javaClass.simpleName}: ${it.message}") }
            .getOrNull()
        val usesFmp4 = resolved?.usesFmp4 == true
        val initMapUrl = resolved?.initMapUrl
        Log.d(
            "KoraDlnaProxy",
            "HLS inspect: resolved=${resolved != null}, segs=${resolved?.segments?.size ?: 0}, live=${resolved?.isLive}, fmp4=$usesFmp4, init=${initMapUrl != null}, sepAudio=${resolved?.audioMediaPlaylistUrl != null}, url=${stream.url.take(90)}"
        )

        return when {
            usesFmp4 && !initMapUrl.isNullOrBlank() -> {
                // Remux fMP4 (Stripchat / Chaturbate LL-HLS .m4s) -> universal MPEG-TS (video/mp2t) on the fly!
                val entry = RegisteredStream(
                    stream = stream,
                    proxyBaseUrl = base,
                    mode = ProxyMode.HLS_TO_FMP4,
                    cachedHlsSegments = resolved.segments,
                    cachedHlsMediaUrl = resolved.mediaPlaylistUrl,
                    cachedInitMapUrl = initMapUrl,
                    cachedAudioMediaUrl = resolved.audioMediaPlaylistUrl,
                    cachedAudioInitMapUrl = resolved.audioInitMapUrl,
                    isLiveHls = resolved.isLive
                )
                streams[token] = entry
                val startParam = if (startSec > 0) "?start=$startSec" else ""
                RegisteredProxyInfo(
                    token = token,
                    proxyUrl = "$base/v/$token/stream.ts$startParam",
                    mimeType = "video/mp2t",
                    mode = ProxyMode.HLS_TO_FMP4,
                    isSeekableByRange = false
                )
            }
            !usesFmp4 && resolved != null && resolved.segments.isNotEmpty() -> {
                val entry = RegisteredStream(
                    stream = stream,
                    proxyBaseUrl = base,
                    mode = ProxyMode.HLS_TO_TS,
                    cachedHlsSegments = resolved.segments,
                    cachedHlsMediaUrl = resolved.mediaPlaylistUrl,
                    isLiveHls = resolved.isLive
                )
                streams[token] = entry
                val startParam = if (startSec > 0) "?start=$startSec" else ""
                RegisteredProxyInfo(
                    token = token,
                    proxyUrl = "$base/v/$token/stream.ts$startParam",
                    mimeType = "video/mp2t",
                    mode = ProxyMode.HLS_TO_TS,
                    isSeekableByRange = false
                )
            }
            else -> {
                streams[token] = RegisteredStream(stream = stream, proxyBaseUrl = base, mode = ProxyMode.HLS_NATIVE)
                RegisteredProxyInfo(
                    token = token,
                    proxyUrl = "$base/v/$token/playlist.m3u8",
                    mimeType = "application/vnd.apple.mpegurl",
                    mode = ProxyMode.HLS_NATIVE,
                    isSeekableByRange = false
                )
            }
        }
    }

    fun buildSeekUrlForToken(token: String, startSec: Int): String? {
        val entry = streams[token] ?: return null
        return when (entry.mode) {
            ProxyMode.HLS_TO_TS, ProxyMode.HLS_TO_FMP4 -> "${entry.proxyBaseUrl}/v/$token/stream.ts?start=${startSec.coerceAtLeast(0)}"
            else -> null
        }
    }

    private fun handleClient(client: Socket) {
        runCatching {
            client.tcpNoDelay = true
            client.soTimeout = 20_000
            client.use { sock ->
                val reader = BufferedReader(InputStreamReader(sock.getInputStream(), Charsets.ISO_8859_1))
                val requestLine = reader.readLine() ?: return@use
                val parts = requestLine.split(" ")
                if (parts.size < 2) return@use
                val method = parts[0].uppercase()
                val rawTarget = parts[1]

                val reqHeaders = LinkedHashMap<String, String>()
                while (true) {
                    val line = reader.readLine() ?: break
                    if (line.isEmpty()) break
                    val idx = line.indexOf(':')
                    if (idx > 0) {
                        reqHeaders[line.substring(0, idx).trim().lowercase()] =
                            line.substring(idx + 1).trim()
                    }
                }

                val out = BufferedOutputStream(sock.getOutputStream(), 64 * 1024)
                val path = rawTarget.substringBefore('?')
                val query = parseQuery(rawTarget.substringAfter('?', ""))
                Log.d("KoraDlnaProxy", "$method $rawTarget (Range=${reqHeaders["range"] ?: "-"})")

                when {
                    path.startsWith("/v/") -> {
                        val segs = path.removePrefix("/v/").split("/")
                        val token = segs.getOrNull(0).orEmpty()
                        val fileName = segs.getOrNull(1).orEmpty()
                        val entry = streams[token]
                        if (entry == null) {
                            writeSimpleError(out, 404, "Stream expired")
                            return@use
                        }
                        val streamUrl = entry.stream.url
                        when {
                            streamUrl.startsWith("file://") || streamUrl.startsWith("/") -> {
                                serveLocalFile(out, method, streamUrl, reqHeaders)
                            }
                            entry.mode == ProxyMode.HLS_TO_FMP4 -> {
                                val startSec = query["start"]?.toIntOrNull()?.coerceAtLeast(0) ?: 0
                                serveHlsAsContinuousStream(out, method, entry, startSec, contentType = "video/mp2t")
                            }
                            fileName.endsWith(".ts", ignoreCase = true) || entry.mode == ProxyMode.HLS_TO_TS -> {
                                val startSec = query["start"]?.toIntOrNull()?.coerceAtLeast(0) ?: 0
                                serveHlsAsContinuousStream(out, method, entry, startSec, contentType = "video/mp2t")
                            }
                            fileName.endsWith(".m3u8", ignoreCase = true) || entry.stream.isHls -> {
                                serveHlsPlaylist(out, method, token, entry, streamUrl)
                            }
                            else -> {
                                proxyUpstreamBinary(
                                    out = out,
                                    method = method,
                                    targetUrl = streamUrl,
                                    streamHeaders = entry.stream.headers,
                                    clientHeaders = reqHeaders,
                                    isVideo = true,
                                    entryForRefresh = entry
                                )
                            }
                        }
                    }
                    path == "/m3u8" || path.startsWith("/m3u8/") -> {
                        val token = query["t"].orEmpty()
                        val encodedUrl = query["u"].orEmpty()
                        val entry = streams[token]
                        val targetUrl = decodeUrlParam(encodedUrl)
                        if (entry == null || targetUrl.isBlank()) {
                            writeSimpleError(out, 404, "Not found")
                            return@use
                        }
                        serveHlsPlaylist(out, method, token, entry, targetUrl)
                    }
                    path == "/seg" || path.startsWith("/seg/") -> {
                        val token = query["t"].orEmpty()
                        val encodedUrl = query["u"].orEmpty()
                        val entry = streams[token]
                        val targetUrl = decodeUrlParam(encodedUrl)
                        if (entry == null || targetUrl.isBlank()) {
                            writeSimpleError(out, 404, "Not found")
                            return@use
                        }
                        proxyUpstreamBinary(out, method, targetUrl, entry.stream.headers, reqHeaders, isVideo = false)
                    }
                    else -> writeSimpleError(out, 404, "Not found")
                }
            }
        }.onFailure { err ->
            val msg = err.message.orEmpty()
            if (!msg.contains("Broken pipe", true) && !msg.contains("Connection reset", true) && !msg.contains("Socket closed", true)) {
                Log.w("KoraDlnaProxy", "Client error: $msg")
            }
        }
    }

    private fun clientForUrl(url: String) = if (url.contains("doppiocdn", ignoreCase = true)) {
        HttpClient.client.newBuilder()
            .protocols(listOf(Protocol.HTTP_1_1))
            .addInterceptor(StripchatMouflonInterceptor)
            .build()
    } else {
        HttpClient.client
    }

    private fun buildUpstreamRequest(
        url: String,
        streamHeaders: Map<String, String>,
        rangeHeader: String? = null,
        isHead: Boolean = false
    ): Request {
        val builder = Request.Builder().url(url)
        streamHeaders.forEach { (k, v) -> builder.header(k, v) }
        if (streamHeaders.keys.none { it.equals("User-Agent", true) }) {
            builder.header("User-Agent", DESKTOP_UA)
        }
        if (!rangeHeader.isNullOrBlank()) {
            builder.header("Range", rangeHeader)
        }
        return if (isHead) builder.head().build() else builder.get().build()
    }

    /**
     * Bulletproof MP4/binary proxy:
     * Many adult CDNs reject HTTP HEAD with 403/405, causing LG/Samsung TVs to say
     * "File type not supported" or disable seeking. For HEAD, we probe with GET Range: bytes=0-0
     * to extract the exact Content-Length and always return clean 200 OK + video/mp4 + Accept-Ranges: bytes!
     */
    private fun tryRefreshEntryStream(entry: RegisteredStream): Boolean {
        val ctx = entry.appContext ?: return false
        val item = entry.item ?: return false
        if (!item.pageUrl.startsWith("http")) return false
        val now = System.currentTimeMillis()
        if (now - entry.lastRefreshMs < 4000L) return true // recently refreshed by another parallel request
        entry.lastRefreshMs = now
        val src = BuiltInSources.all.firstOrNull { it.id == item.sourceId } ?: return false
        val freshList = runCatching {
            runBlocking { ProviderRegistry.getProvider(ctx, src).resolveStreams(item) }
        }.getOrNull().orEmpty()
        if (freshList.isEmpty()) return false
        val targetQuality = entry.stream.quality
        val wantHls = entry.stream.isHls
        val replacement = freshList.firstOrNull { it.isHls == wantHls && it.quality.equals(targetQuality, true) }
            ?: freshList.firstOrNull { it.isHls == wantHls }
            ?: freshList.firstOrNull { !it.isWebEmbed }
            ?: return false
        entry.stream = replacement
        Log.d("KoraDlnaProxy", "Auto-refreshed expired/474 stream for '${item.title}' -> ${replacement.quality}")
        return true
    }

    private fun proxyUpstreamBinary(
        out: BufferedOutputStream,
        method: String,
        targetUrl: String,
        streamHeaders: Map<String, String>,
        clientHeaders: Map<String, String>,
        isVideo: Boolean,
        entryForRefresh: RegisteredStream? = null
    ) {
        var effectiveUrl = targetUrl
        var effectiveHeaders = streamHeaders
        val okClient = clientForUrl(effectiveUrl)

        if (method == "HEAD") {
            val probeReq = buildUpstreamRequest(effectiveUrl, effectiveHeaders, rangeHeader = "bytes=0-0", isHead = false)
            var totalLength: String? = null
            var mime = if (isVideo) "video/mp4" else guessMime(effectiveUrl)

            runCatching {
                okClient.newCall(probeReq).execute().use { resp ->
                    val cr = resp.header("Content-Range") // e.g. "bytes 0-0/123456789"
                    if (!cr.isNullOrBlank() && cr.contains('/')) {
                        val sizePart = cr.substringAfter('/').trim()
                        if (sizePart.all { it.isDigit() } && sizePart.isNotEmpty()) {
                            totalLength = sizePart
                        }
                    }
                    if (totalLength == null && resp.code == 200) {
                        totalLength = resp.header("Content-Length")
                    }
                    val ct = resp.header("Content-Type")
                    if (!ct.isNullOrBlank() && ct.startsWith("video/", true)) {
                        mime = ct.substringBefore(';').trim()
                    }
                }
            }

            val sb = StringBuilder()
            sb.append("HTTP/1.1 200 OK\r\n")
            sb.append("Content-Type: ").append(mime).append("\r\n")
            if (!totalLength.isNullOrBlank()) {
                sb.append("Content-Length: ").append(totalLength).append("\r\n")
            }
            sb.append("Accept-Ranges: bytes\r\n")
            sb.append("transferMode.dlna.org: Streaming\r\n")
            sb.append("contentFeatures.dlna.org: ").append(DLNA_FEATURES_SEEKABLE).append("\r\n")
            sb.append("Access-Control-Allow-Origin: *\r\n")
            sb.append("Connection: close\r\n\r\n")
            out.write(sb.toString().toByteArray(Charsets.ISO_8859_1))
            out.flush()
            return
        }

        var req = buildUpstreamRequest(effectiveUrl, effectiveHeaders, rangeHeader = clientHeaders["range"], isHead = false)
        var resp = okClient.newCall(req).execute()
        // Handle PornHub HTTP 474 / CDN 403 / 410 token expiry transparently on seek so VLC & Smart TVs never crash!
        if ((resp.code == 474 || resp.code == 403 || resp.code == 410) && entryForRefresh != null) {
            Log.w("KoraDlnaProxy", "Upstream HTTP ${resp.code} — retrying with fresh token...")
            resp.close()
            Thread.sleep(250)
            if (tryRefreshEntryStream(entryForRefresh)) {
                effectiveUrl = entryForRefresh.stream.url
                effectiveHeaders = entryForRefresh.stream.headers
            }
            req = buildUpstreamRequest(effectiveUrl, effectiveHeaders, rangeHeader = clientHeaders["range"], isHead = false)
            resp = clientForUrl(effectiveUrl).newCall(req).execute()
        }

        resp.use { finalResp ->
            val code = finalResp.code
            val statusText = when (code) {
                200 -> "OK"
                206 -> "Partial Content"
                416 -> "Range Not Satisfiable"
                else -> finalResp.message.ifBlank { "Error" }
            }
            val rawCt = finalResp.header("Content-Type")?.substringBefore(';')?.trim()
            val contentType = if (!rawCt.isNullOrBlank() && rawCt.startsWith("video/", true)) {
                rawCt
            } else {
                if (isVideo) "video/mp4" else guessMime(effectiveUrl)
            }
            val contentLength = finalResp.header("Content-Length")
            val contentRange = finalResp.header("Content-Range")
            val acceptRanges = finalResp.header("Accept-Ranges") ?: "bytes"

            val sb = StringBuilder()
            sb.append("HTTP/1.1 ").append(code).append(' ').append(statusText).append("\r\n")
            sb.append("Content-Type: ").append(contentType).append("\r\n")
            if (!contentLength.isNullOrBlank()) {
                sb.append("Content-Length: ").append(contentLength).append("\r\n")
            }
            if (!contentRange.isNullOrBlank()) {
                sb.append("Content-Range: ").append(contentRange).append("\r\n")
            }
            sb.append("Accept-Ranges: ").append(acceptRanges).append("\r\n")
            sb.append("transferMode.dlna.org: Streaming\r\n")
            sb.append("contentFeatures.dlna.org: ").append(DLNA_FEATURES_SEEKABLE).append("\r\n")
            sb.append("Access-Control-Allow-Origin: *\r\n")
            sb.append("Connection: close\r\n\r\n")

            out.write(sb.toString().toByteArray(Charsets.ISO_8859_1))
            out.flush()

            val body = finalResp.body ?: return
            val buf = ByteArray(64 * 1024)
            BufferedInputStream(body.byteStream(), 64 * 1024).use { input ->
                while (true) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    out.write(buf, 0, read)
                }
                out.flush()
            }
        }
    }

    private fun writeHttpChunk(out: BufferedOutputStream, data: ByteArray, offset: Int, length: Int) {
        if (length <= 0) return
        val sizeLine = "${length.toString(16)}\r\n".toByteArray(Charsets.ISO_8859_1)
        out.write(sizeLine)
        out.write(data, offset, length)
        out.write("\r\n".toByteArray(Charsets.ISO_8859_1))
    }

    private fun finishHttpChunks(out: BufferedOutputStream) {
        runCatching {
            out.write("0\r\n\r\n".toByteArray(Charsets.ISO_8859_1))
            out.flush()
        }
    }

    /**
     * On-the-fly HLS (.m3u8) -> Continuous HTTP/1.1 Chunked Stream:
     *  - Standard HLS (.ts segments) -> video/mp2t (MPEG-TS)
     *  - Fragmented MP4 HLS (Stripchat #EXT-X-MAP + .m4s) -> video/mp4 (init.mp4 + .m4s boxes!)
     * Proper HTTP/1.1 Transfer-Encoding: chunked guarantees LG webOS & Samsung Tizen accept it!
     */
    private fun serveHlsAsContinuousStream(
        out: BufferedOutputStream,
        method: String,
        entry: RegisteredStream,
        startSec: Int,
        contentType: String
    ) {
        val isFmp4 = entry.mode == ProxyMode.HLS_TO_FMP4
        val sb = StringBuilder()
        sb.append("HTTP/1.1 200 OK\r\n")
        sb.append("Content-Type: ").append(contentType).append("\r\n")
        if (method != "HEAD") {
            sb.append("Transfer-Encoding: chunked\r\n")
        }
        sb.append("Accept-Ranges: none\r\n")
        sb.append("transferMode.dlna.org: Streaming\r\n")
        sb.append("contentFeatures.dlna.org: ").append(DLNA_FEATURES_LIVE_TS).append("\r\n")
        sb.append("Access-Control-Allow-Origin: *\r\n")
        sb.append("Connection: close\r\n\r\n")
        out.write(sb.toString().toByteArray(Charsets.ISO_8859_1))
        out.flush()

        if (method == "HEAD") return

        val okClient = clientForUrl(entry.stream.url)
        val keyCache = HashMap<String, ByteArray>()
        val remuxer = if (isFmp4) Fmp4ToTsRemuxer() else null

        // Helper OutputStream that wraps writes into HTTP/1.1 chunks
        val chunkedOut = object : java.io.OutputStream() {
            override fun write(b: Int) {
                writeHttpChunk(out, byteArrayOf(b.toByte()), 0, 1)
            }
            override fun write(b: ByteArray, off: Int, len: Int) {
                writeHttpChunk(out, b, off, len)
            }
            override fun flush() {
                out.flush()
            }
        }

        fun fetchKey(keyUrl: String): ByteArray? {
            keyCache[keyUrl]?.let { return it }
            val bytes = runCatching {
                okClient.newCall(buildUpstreamRequest(keyUrl, entry.stream.headers)).execute().use { r ->
                    if (r.isSuccessful) r.body?.bytes() else null
                }
            }.getOrNull()
            if (bytes != null) keyCache[keyUrl] = bytes
            return bytes
        }

        fun fetchRawBytes(url: String): ByteArray? {
            return runCatching {
                okClient.newCall(buildUpstreamRequest(url, entry.stream.headers)).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        Log.w("KoraDlnaProxy", "Fetch HTTP ${resp.code}: $url")
                        null
                    } else resp.body?.bytes()
                }
            }.getOrNull()
        }

        // For fMP4 (Stripchat / Chaturbate LL-HLS), parse init.mp4 (+ optional separate audio init.mp4!) into Fmp4ToTsRemuxer
        if (remuxer != null) {
            val initMap = entry.cachedInitMapUrl
            val initBytes = if (!initMap.isNullOrBlank()) fetchRawBytes(initMap) else null
            if (initBytes == null || !remuxer.initFromMp4(initBytes)) {
                Log.w("KoraDlnaProxy", "Failed to initialize Fmp4ToTsRemuxer from init.mp4 ($initMap)")
                finishHttpChunks(out)
                return
            }
            val audioInitMap = entry.cachedAudioInitMapUrl
            val audioInitBytes = if (!audioInitMap.isNullOrBlank()) fetchRawBytes(audioInitMap) else null
            val audioOk = audioInitBytes != null && remuxer.initAudioFromMp4(audioInitBytes)
            Log.d("KoraDlnaProxy", "Fmp4ToTsRemuxer initialized (videoInit=${initBytes.size}B, sepAudioInit=${audioInitBytes?.size ?: 0}B, audioOk=$audioOk)")
        }

        // Returns: 1 = streamed OK, 0 = upstream HTTP error (skip segment), -1 = TV socket closed (stop!)
        fun streamRawUrl(
            url: String,
            keyUrl: String? = null,
            keyIv: ByteArray? = null,
            seq: Long = 0L,
            audioSegUrl: String? = null
        ): Int {
            return try {
                okClient.newCall(buildUpstreamRequest(url, entry.stream.headers)).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        Log.w("KoraDlnaProxy", "Segment HTTP ${resp.code}: $url")
                        return@use 0
                    }
                    val body = resp.body ?: return@use 0
                    if (remuxer != null) {
                        var raw = body.bytes()
                        if (!keyUrl.isNullOrBlank()) {
                            val keyBytes = fetchKey(keyUrl) ?: return@use 0
                            val iv = keyIv ?: ByteBuffer.allocate(16).putLong(0L).putLong(seq).array()
                            val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
                            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(keyBytes, "AES"), IvParameterSpec(iv))
                            raw = cipher.doFinal(raw)
                        }
                        val audioBytes = if (!audioSegUrl.isNullOrBlank()) fetchRawBytes(audioSegUrl) else null
                        val written = remuxer.remuxFragment(raw, chunkedOut, audioBytes)
                        out.flush()
                        if (written <= 0) return@use 0
                    } else if (!keyUrl.isNullOrBlank()) {
                        val keyBytes = fetchKey(keyUrl) ?: return@use 0
                        val raw = body.bytes()
                        val iv = keyIv ?: ByteBuffer.allocate(16).putLong(0L).putLong(seq).array()
                        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
                        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(keyBytes, "AES"), IvParameterSpec(iv))
                        val decrypted = cipher.doFinal(raw)
                        writeHttpChunk(out, decrypted, 0, decrypted.size)
                        out.flush()
                    } else {
                        val buf = ByteArray(32 * 1024)
                        BufferedInputStream(body.byteStream(), 32 * 1024).use { input ->
                            while (true) {
                                val read = input.read(buf)
                                if (read <= 0) break
                                writeHttpChunk(out, buf, 0, read)
                            }
                            out.flush()
                        }
                    }
                    1
                }
            } catch (e: java.io.IOException) {
                val msg = e.message.orEmpty()
                if (msg.contains("Broken pipe", true) || msg.contains("Connection reset", true) ||
                    msg.contains("Socket closed", true) || msg.contains("Software caused", true)
                ) {
                    -1
                } else {
                    Log.w("KoraDlnaProxy", "Upstream IO error on segment: $msg")
                    0
                }
            }
        }

        // VOD HLS: stream all segments starting from requested timestamp
        if (!entry.isLiveHls) {
            val segs = entry.cachedHlsSegments ?: resolveHlsMediaPlaylist(entry.stream, entry.stream.url)?.segments.orEmpty()
            var elapsed = 0.0
            for (seg in segs) {
                if (startSec > 0 && elapsed + seg.durationSec < startSec) {
                    elapsed += seg.durationSec
                    continue
                }
                elapsed += seg.durationSec
                if (streamRawUrl(seg.url, seg.keyUrl, seg.keyIv, seg.sequence) == -1) break
            }
            finishHttpChunks(out)
            return
        }

        // Live HLS: keep refreshing media playlist (and separate audio playlist if present) continuously
        val mediaUrl = entry.cachedHlsMediaUrl ?: entry.stream.url
        val audioMediaUrl = entry.cachedAudioMediaUrl
        val seenUrls = LinkedHashSet<String>()
        val seenAudioUrls = LinkedHashSet<String>()
        val audioQueue = ArrayDeque<String>()
        var emptyLoops = 0
        while (emptyLoops < 15) {
            val playlist = runCatching { parseMediaPlaylist(entry.stream, mediaUrl) }.getOrNull() ?: break
            if (!audioMediaUrl.isNullOrBlank()) {
                val audioPl = runCatching { parseMediaPlaylist(entry.stream, audioMediaUrl) }.getOrNull()
                audioPl?.segments?.forEach { aSeg ->
                    if (seenAudioUrls.add(aSeg.url)) {
                        audioQueue.addLast(aSeg.url)
                    }
                }
            }
            var pushedAny = false
            for (seg in playlist.segments) {
                if (seenUrls.add(seg.url)) {
                    val pairedAudio = if (audioQueue.isNotEmpty()) audioQueue.removeFirst() else null
                    val status = streamRawUrl(seg.url, seg.keyUrl, seg.keyIv, seg.sequence, pairedAudio)
                    if (status == -1) return
                    if (status == 1) pushedAny = true
                }
            }
            if (seenUrls.size > 120) {
                val iter = seenUrls.iterator()
                repeat(40) { if (iter.hasNext()) { iter.next(); iter.remove() } }
            }
            if (seenAudioUrls.size > 120) {
                val iter = seenAudioUrls.iterator()
                repeat(40) { if (iter.hasNext()) { iter.next(); iter.remove() } }
            }
            if (pushedAny) {
                emptyLoops = 0
            } else {
                emptyLoops++
                Thread.sleep(700)
            }
        }
        finishHttpChunks(out)
    }

    private data class ResolvedHls(
        val mediaPlaylistUrl: String,
        val segments: List<HlsSegment>,
        val isLive: Boolean,
        val usesFmp4: Boolean,
        val initMapUrl: String? = null,
        val audioMediaPlaylistUrl: String? = null,
        val audioInitMapUrl: String? = null
    )

    private fun resolveHlsMediaPlaylist(stream: StreamOption, initialUrl: String): ResolvedHls? {
        val okClient = clientForUrl(initialUrl)
        val (finalUrl, text) = okClient.newCall(buildUpstreamRequest(initialUrl, stream.headers)).execute().use { resp ->
            if (!resp.isSuccessful) {
                Log.w("KoraDlnaProxy", "Master HLS HTTP ${resp.code} for $initialUrl")
                return null
            }
            resp.request.url.toString() to resp.body?.string().orEmpty()
        }
        if (text.isBlank()) {
            Log.w("KoraDlnaProxy", "Master HLS empty body for $initialUrl")
            return null
        }

        // If this is a Master Playlist, pick the best H.264/AVC variant + any separate #EXT-X-MEDIA:TYPE=AUDIO track!
        if (text.contains("#EXT-X-STREAM-INF")) {
            val baseHttp = finalUrl.toHttpUrlOrNull()
            val lines = text.lines()

            // Parse separate audio playlists (#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="...",URI="...")
            val audioGroups = LinkedHashMap<String, String>()
            var defaultAudioUrl: String? = null
            for (rawLine in lines) {
                val line = rawLine.trim()
                if (line.startsWith("#EXT-X-MEDIA:") && line.contains("TYPE=AUDIO", ignoreCase = true)) {
                    val uriRef = Regex("""URI="([^"]+)"""").find(line)?.groupValues?.get(1) ?: continue
                    val resolvedAudio = baseHttp?.resolve(uriRef)?.toString() ?: resolveUrl(null, uriRef)
                    val groupId = Regex("""GROUP-ID="([^"]+)"""").find(line)?.groupValues?.get(1)
                    if (!groupId.isNullOrBlank()) {
                        if (!audioGroups.containsKey(groupId) || line.contains("DEFAULT=YES", ignoreCase = true)) {
                            audioGroups[groupId] = resolvedAudio
                        }
                    }
                    if (defaultAudioUrl == null || line.contains("DEFAULT=YES", ignoreCase = true)) {
                        defaultAudioUrl = resolvedAudio
                    }
                }
            }

            data class Variant(
                val url: String,
                val bandwidth: Long,
                val height: Int,
                val isAvcSafe: Boolean,
                val audioGroup: String?
            )
            val variants = mutableListOf<Variant>()
            var i = 0
            while (i < lines.size) {
                val line = lines[i].trim()
                if (line.startsWith("#EXT-X-STREAM-INF")) {
                    val bw = Regex("""BANDWIDTH=(\d+)""").find(line)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
                    val resH = Regex("""RESOLUTION=\d+x(\d+)""").find(line)?.groupValues?.get(1)?.toIntOrNull() ?: 0
                    val codecs = Regex("""CODECS="([^"]+)"""").find(line)?.groupValues?.get(1)?.lowercase().orEmpty()
                    val audioGroup = Regex("""AUDIO="([^"]+)"""").find(line)?.groupValues?.get(1)
                    val isUnsafeCodec = codecs.contains("av01") || codecs.contains("vp09") || codecs.contains("vp9") || codecs.contains("hvc1") || codecs.contains("hev1")
                    var j = i + 1
                    while (j < lines.size && (lines[j].trim().isEmpty() || lines[j].trim().startsWith("#"))) j++
                    if (j < lines.size) {
                        val rawRef = lines[j].trim()
                        val variantUrl = baseHttp?.resolve(rawRef)?.toString() ?: resolveUrl(null, rawRef)
                        variants.add(Variant(variantUrl, bw, resH, isAvcSafe = !isUnsafeCodec, audioGroup = audioGroup))
                    }
                    i = j
                }
                i++
            }
            val safe = variants.filter { it.isAvcSafe }.ifEmpty { variants }
            val ordered = (safe.filter { it.height in 1..1080 }.sortedByDescending { it.height * 10_000_000L + it.bandwidth } +
                safe.filter { it.height !in 1..1080 }.sortedByDescending { it.bandwidth }).distinctBy { it.url }

            for (candidate in ordered) {
                val mediaPl = parseMediaPlaylist(stream, candidate.url) ?: continue
                val audioUrl = candidate.audioGroup?.let { audioGroups[it] } ?: defaultAudioUrl
                val audioPl = if (!audioUrl.isNullOrBlank()) {
                    runCatching { parseMediaPlaylist(stream, audioUrl) }.getOrNull()
                } else null
                return mediaPl.copy(
                    audioMediaPlaylistUrl = audioPl?.mediaPlaylistUrl,
                    audioInitMapUrl = audioPl?.initMapUrl
                )
            }
            return null
        }

        return parseMediaPlaylistFromText(finalUrl, text)
    }

    private fun parseMediaPlaylist(stream: StreamOption, mediaUrl: String): ResolvedHls? {
        val okClient = clientForUrl(mediaUrl)
        val (finalUrl, text) = okClient.newCall(buildUpstreamRequest(mediaUrl, stream.headers)).execute().use { resp ->
            if (!resp.isSuccessful) {
                Log.w("KoraDlnaProxy", "Media HLS HTTP ${resp.code} for $mediaUrl")
                return null
            }
            resp.request.url.toString() to resp.body?.string().orEmpty()
        }
        return parseMediaPlaylistFromText(finalUrl, text)
    }

    private fun parseMediaPlaylistFromText(finalUrl: String, text: String): ResolvedHls {
        val baseHttp = finalUrl.toHttpUrlOrNull()
        val baseUri = runCatching { URI(finalUrl) }.getOrNull()
        fun resolveRef(raw: String): String = baseHttp?.resolve(raw)?.toString() ?: resolveUrl(baseUri, raw)
        val segments = mutableListOf<HlsSegment>()
        var seq = Regex("""#EXT-X-MEDIA-SEQUENCE:(\d+)""").find(text)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
        val isLive = !text.contains("#EXT-X-ENDLIST")
        var usesFmp4 = false
        var initMapUrl: String? = null
        var currentDuration = 4.0
        var currentKeyUrl: String? = null
        var currentKeyIv: ByteArray? = null

        for (rawLine in text.lineSequence()) {
            val line = rawLine.trim()
            when {
                line.isEmpty() -> Unit
                line.startsWith("#EXT-X-MAP:") -> {
                    usesFmp4 = true
                    val mapUri = Regex("""URI="([^"]+)"""").find(line)?.groupValues?.get(1)
                    if (!mapUri.isNullOrBlank()) {
                        initMapUrl = resolveRef(mapUri)
                    }
                }
                line.startsWith("#EXT-X-KEY:") -> {
                    if (line.contains("METHOD=NONE", ignoreCase = true)) {
                        currentKeyUrl = null
                        currentKeyIv = null
                    } else if (line.contains("METHOD=AES-128", ignoreCase = true)) {
                        val keyUri = Regex("""URI="([^"]+)"""").find(line)?.groupValues?.get(1)
                        currentKeyUrl = keyUri?.let { resolveRef(it) }
                        val ivHex = Regex("""IV=0x([0-9a-fA-F]+)""").find(line)?.groupValues?.get(1)
                        currentKeyIv = ivHex?.let { hexToBytes16(it) }
                    }
                }
                line.startsWith("#EXTINF:") -> {
                    currentDuration = line.removePrefix("#EXTINF:").substringBefore(',').toDoubleOrNull() ?: 4.0
                }
                line.startsWith("#") -> Unit
                else -> {
                    val segUrl = resolveRef(line)
                    val cleanPath = segUrl.substringBefore('?').lowercase()
                    if (cleanPath.endsWith(".m4s") || cleanPath.endsWith(".mp4")) {
                        usesFmp4 = true
                    }
                    segments.add(
                        HlsSegment(
                            url = segUrl,
                            durationSec = currentDuration,
                            keyUrl = currentKeyUrl,
                            keyIv = currentKeyIv,
                            sequence = seq
                        )
                    )
                    seq++
                    currentDuration = 4.0
                }
            }
        }
        return ResolvedHls(
            mediaPlaylistUrl = finalUrl,
            segments = segments,
            isLive = isLive,
            usesFmp4 = usesFmp4,
            initMapUrl = initMapUrl
        )
    }

    private fun hexToBytes16(hex: String): ByteArray {
        val padded = hex.padStart(32, '0').takeLast(32)
        return ByteArray(16) { idx ->
            padded.substring(idx * 2, idx * 2 + 2).toInt(16).toByte()
        }
    }

    private fun serveHlsPlaylist(
        out: BufferedOutputStream,
        method: String,
        token: String,
        entry: RegisteredStream,
        playlistUrl: String
    ) {
        var currentUrl = playlistUrl
        val okClient = clientForUrl(currentUrl)
        var resp = okClient.newCall(buildUpstreamRequest(currentUrl, entry.stream.headers)).execute()
        if ((resp.code == 403 || resp.code == 410 || resp.code == 474) && tryRefreshEntryStream(entry)) {
            resp.close()
            currentUrl = entry.stream.url
            resp = clientForUrl(currentUrl).newCall(buildUpstreamRequest(currentUrl, entry.stream.headers)).execute()
        }
        resp.use { finalResp ->
            if (!finalResp.isSuccessful) {
                Log.w("KoraDlnaProxy", "serveHlsPlaylist upstream ${finalResp.code} for ${currentUrl.take(80)}")
                writeSimpleError(out, finalResp.code, finalResp.message.ifBlank { "Upstream error" })
                return
            }
            val finalUrl = finalResp.request.url.toString()
            val rawText = finalResp.body?.string().orEmpty()
            val rewritten = rewriteHlsPlaylist(rawText, finalUrl, entry.proxyBaseUrl, token)
            val bytes = rewritten.toByteArray(Charsets.UTF_8)

            val sb = StringBuilder()
            sb.append("HTTP/1.1 200 OK\r\n")
            sb.append("Content-Type: application/vnd.apple.mpegurl\r\n")
            sb.append("Content-Length: ").append(bytes.size).append("\r\n")
            sb.append("Accept-Ranges: none\r\n")
            sb.append("transferMode.dlna.org: Streaming\r\n")
            sb.append("Access-Control-Allow-Origin: *\r\n")
            sb.append("Connection: close\r\n\r\n")

            out.write(sb.toString().toByteArray(Charsets.ISO_8859_1))
            if (method != "HEAD") {
                out.write(bytes)
            }
            out.flush()
        }
    }

    private fun rewriteHlsPlaylist(
        content: String,
        baseUrl: String,
        proxyBase: String,
        token: String
    ): String {
        val baseUri = runCatching { URI(baseUrl) }.getOrNull()
        val uriAttrRegex = Regex("""URI="([^"]+)"""")

        fun wrapUrl(raw: String): String {
            val resolved = resolveUrl(baseUri, raw)
            val enc = encodeUrlParam(resolved)
            val clean = resolved.substringBefore('?').lowercase()
            return when {
                clean.endsWith(".m3u8") -> "$proxyBase/m3u8/index.m3u8?t=$token&u=$enc"
                clean.endsWith(".m4s") -> "$proxyBase/seg/part.m4s?t=$token&u=$enc"
                clean.endsWith(".mp4") -> "$proxyBase/seg/init.mp4?t=$token&u=$enc"
                clean.endsWith(".ts") -> "$proxyBase/seg/part.ts?t=$token&u=$enc"
                else -> "$proxyBase/seg/data.bin?t=$token&u=$enc"
            }
        }

        return content.lineSequence().joinToString("\n") { line ->
            val trimmed = line.trim()
            when {
                trimmed.isEmpty() -> line
                trimmed.startsWith("#") -> {
                    if (trimmed.contains("URI=\"")) {
                        uriAttrRegex.replace(line) { m ->
                            """URI="${wrapUrl(m.groupValues[1])}""""
                        }
                    } else line
                }
                else -> wrapUrl(trimmed)
            }
        }
    }

    private fun serveLocalFile(
        out: BufferedOutputStream,
        method: String,
        fileUrl: String,
        clientHeaders: Map<String, String>
    ) {
        val path = fileUrl.removePrefix("file://")
        val file = File(path)
        if (!file.exists() || !file.isFile) {
            writeSimpleError(out, 404, "File not found")
            return
        }
        val total = file.length()
        val rangeHeader = clientHeaders["range"]
        var start = 0L
        var end = total - 1
        var partial = false

        if (!rangeHeader.isNullOrBlank() && rangeHeader.startsWith("bytes=")) {
            val spec = rangeHeader.removePrefix("bytes=").substringBefore(',')
            val parts = spec.split("-")
            val s = parts.getOrNull(0)?.toLongOrNull()
            val e = parts.getOrNull(1)?.toLongOrNull()
            if (s != null) {
                start = s.coerceIn(0L, (total - 1).coerceAtLeast(0L))
                end = (e ?: (total - 1)).coerceIn(start, (total - 1).coerceAtLeast(start))
                partial = true
            }
        }
        val len = (end - start + 1).coerceAtLeast(0L)

        val sb = StringBuilder()
        sb.append(if (partial) "HTTP/1.1 206 Partial Content\r\n" else "HTTP/1.1 200 OK\r\n")
        sb.append("Content-Type: video/mp4\r\n")
        sb.append("Content-Length: ").append(len).append("\r\n")
        if (partial) {
            sb.append("Content-Range: bytes ").append(start).append('-').append(end).append('/').append(total).append("\r\n")
        }
        sb.append("Accept-Ranges: bytes\r\n")
        sb.append("transferMode.dlna.org: Streaming\r\n")
        sb.append("contentFeatures.dlna.org: ").append(DLNA_FEATURES_SEEKABLE).append("\r\n")
        sb.append("Connection: close\r\n\r\n")
        out.write(sb.toString().toByteArray(Charsets.ISO_8859_1))
        out.flush()

        if (method != "HEAD" && len > 0) {
            RandomAccessFile(file, "r").use { raf ->
                raf.seek(start)
                val buf = ByteArray(64 * 1024)
                var remaining = len
                while (remaining > 0) {
                    val toRead = minOf(buf.size.toLong(), remaining).toInt()
                    val read = raf.read(buf, 0, toRead)
                    if (read <= 0) break
                    out.write(buf, 0, read)
                    remaining -= read
                }
                out.flush()
            }
        }
    }

    private fun resolveUrl(baseUri: URI?, raw: String): String {
        if (raw.startsWith("http://", true) || raw.startsWith("https://", true)) return raw
        if (raw.startsWith("//")) return "https:$raw"
        return runCatching { baseUri?.resolve(raw)?.toString() }.getOrNull() ?: raw
    }

    private fun encodeUrlParam(url: String): String =
        Base64.encodeToString(url.toByteArray(Charsets.UTF_8), Base64.URL_SAFE or Base64.NO_WRAP)

    private fun decodeUrlParam(encoded: String): String =
        runCatching {
            String(Base64.decode(encoded, Base64.URL_SAFE or Base64.NO_WRAP), Charsets.UTF_8)
        }.getOrDefault("")

    private fun parseQuery(query: String): Map<String, String> {
        if (query.isBlank()) return emptyMap()
        val map = LinkedHashMap<String, String>()
        query.split("&").forEach { pair ->
            val idx = pair.indexOf('=')
            if (idx > 0) {
                val k = URLDecoder.decode(pair.substring(0, idx), "UTF-8")
                val v = URLDecoder.decode(pair.substring(idx + 1), "UTF-8")
                map[k] = v
            }
        }
        return map
    }

    private fun guessMime(url: String): String {
        val clean = url.substringBefore('?').lowercase()
        return when {
            clean.endsWith(".mp4") || clean.endsWith(".m4s") -> "video/mp4"
            clean.endsWith(".ts") -> "video/mp2t"
            clean.endsWith(".m3u8") -> "application/vnd.apple.mpegurl"
            clean.endsWith(".key") -> "application/octet-stream"
            else -> "video/mp4"
        }
    }

    private fun writeSimpleError(out: BufferedOutputStream, code: Int, message: String) {
        val body = message.toByteArray(Charsets.UTF_8)
        val header = "HTTP/1.1 $code $message\r\nContent-Type: text/plain\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n"
        out.write(header.toByteArray(Charsets.ISO_8859_1))
        out.write(body)
        out.flush()
    }
}
