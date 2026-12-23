package com.kora.app.data.downloads

import android.content.Context
import android.os.Process
import com.kora.app.data.network.HttpClient
import com.kora.app.domain.model.MediaItem
import com.kora.app.domain.model.StreamOption
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.URI
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

enum class DownloadDestination {
    PRIVATE_STORAGE,
    FILE_MANAGER
}

enum class DownloadStatus {
    DOWNLOADING,
    COMPLETED,
    FAILED,
    CANCELLED
}

data class DownloadedVideo(
    val id: String,
    val sourceId: String,
    val title: String,
    val thumbnailUrl: String,
    val quality: String,
    val durationLabel: String? = null,
    val filePath: String,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = -1L,
    val progress: Float = 0f,
    val status: DownloadStatus = DownloadStatus.DOWNLOADING,
    val errorMessage: String? = null,
    val createdAtMs: Long = System.currentTimeMillis()
)

object VideoDownloadManager {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeJobs = ConcurrentHashMap<String, Job>()
    // Serialize downloads to 1 active file at a time so online streaming & UI never starve
    private val downloadSemaphore = Semaphore(permits = 1)
    private val _downloads = MutableStateFlow<List<DownloadedVideo>>(emptyList())
    val downloads: StateFlow<List<DownloadedVideo>> = _downloads.asStateFlow()

    @Volatile
    private lateinit var appContext: Context

    // Completely isolated OkHttpClient (own Dispatcher + ConnectionPool) so downloads NEVER contend with ExoPlayer!
    private val downloadClient by lazy {
        val bgDispatcher = Dispatcher().apply {
            maxRequests = 2
            maxRequestsPerHost = 1
        }
        OkHttpClient.Builder()
            .dispatcher(bgDispatcher)
            .connectionPool(ConnectionPool(2, 2, TimeUnit.MINUTES))
            .protocols(listOf(Protocol.HTTP_1_1))
            .followRedirects(true)
            .followSslRedirects(true)
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .build()
    }

    fun init(context: Context) {
        if (::appContext.isInitialized) return
        appContext = context.applicationContext
        scope.launch {
            val baseDir = ensureDownloadDir(appContext)
            // Clean up old temporary export files (> 2 hours) so file managers always had time to copy them
            val exportDir = File(baseDir, "export_tmp")
            if (exportDir.exists()) {
                val cutoff = System.currentTimeMillis() - 2L * 60L * 60L * 1000L
                exportDir.listFiles()?.forEach { f ->
                    if (f.name != ".nomedia" && f.lastModified() < cutoff) {
                        runCatching { f.delete() }
                    }
                }
            }
            val loaded = loadMetadata(appContext).map { entry ->
                if (entry.status == DownloadStatus.DOWNLOADING) {
                    entry.copy(status = DownloadStatus.FAILED, errorMessage = "Прервано при закрытии приложения")
                } else {
                    entry
                }
            }
            _downloads.value = loaded
            saveMetadata(appContext, loaded)
        }
    }

    fun getDownloadDir(context: Context): File = ensureDownloadDir(context)

    private fun ensureDownloadDir(context: Context): File {
        // Internal app-private storage (/data/data/com.kora.app/files/Kora_Private):
        // completely invisible to Gallery, file managers, and USB/MTP on all Android versions.
        val dir = File(context.filesDir, "Kora_Private")
        if (!dir.exists()) dir.mkdirs()
        val nomedia = File(dir, ".nomedia")
        if (!nomedia.exists()) {
            runCatching { nomedia.createNewFile() }
        }
        return dir
    }

    /**
     * Atomically moves a private video into export_tmp (0ms rename on same filesystem, zero extra space)
     * and removes it from the private vault list so user can save it via File Manager without keeping a duplicate.
     * export_tmp is auto-cleaned after 2 hours on next app init.
     */
    fun moveToTempExportAndRemove(entry: DownloadedVideo): File? {
        val ctx = if (::appContext.isInitialized) appContext else return null
        val src = File(entry.filePath)
        if (!src.exists()) return null
        val exportDir = File(ensureDownloadDir(ctx), "export_tmp").apply {
            if (!exists()) mkdirs()
            val nomedia = File(this, ".nomedia")
            if (!nomedia.exists()) runCatching { nomedia.createNewFile() }
        }
        val dst = File(exportDir, src.name)
        if (dst.exists()) runCatching { dst.delete() }
        val moved = runCatching { src.renameTo(dst) }.getOrDefault(false)
        val outFile = if (moved && dst.exists()) {
            dst
        } else {
            runCatching {
                src.copyTo(dst, overwrite = true)
                src.delete()
                dst
            }.getOrNull()
        } ?: return null

        activeJobs.remove(entry.id)?.cancel()
        _downloads.update { list -> list.filterNot { it.id == entry.id } }
        scope.launch { saveMetadata(ctx, _downloads.value) }
        return outFile
    }

    fun startDownload(
        item: MediaItem,
        stream: StreamOption,
        destination: DownloadDestination = DownloadDestination.PRIVATE_STORAGE,
        onExportReady: ((File) -> Unit)? = null
    ): String {
        val ctx = appContext
        val baseDir = ensureDownloadDir(ctx)
        val dir = if (destination == DownloadDestination.FILE_MANAGER) {
            File(baseDir, "export_tmp").apply {
                if (!exists()) mkdirs()
                val nomedia = File(this, ".nomedia")
                if (!nomedia.exists()) runCatching { nomedia.createNewFile() }
            }
        } else {
            baseDir
        }
        val id = UUID.randomUUID().toString()
        val safeTitle = item.title
            .replace(Regex("""[^a-zA-Zа-яА-Я0-9 _-]"""), "")
            .trim()
            .replace(Regex("""\s+"""), "_")
            .take(42)
            .ifBlank { "video" }
        val safeQuality = stream.quality
            .replace(Regex("""[^a-zA-Z0-9]"""), "")
            .take(12)
            .ifBlank { "HD" }
        val ext = if (stream.isHls) "ts" else "mp4"
        val finalFile = File(dir, "${safeTitle}_${safeQuality}_${id.take(6)}.$ext")

        val qualityLabel = if (destination == DownloadDestination.FILE_MANAGER) {
            "${stream.quality} • Проводник"
        } else {
            stream.quality
        }

        val initial = DownloadedVideo(
            id = id,
            sourceId = item.sourceId,
            title = item.title,
            thumbnailUrl = item.thumbnailUrl,
            quality = qualityLabel,
            durationLabel = item.durationLabel,
            filePath = finalFile.absolutePath,
            status = DownloadStatus.DOWNLOADING
        )
        updateEntry(initial)

        val job = scope.launch {
            val partFile = File(dir, "${finalFile.name}.part")
            try {
                val completedFile = downloadSemaphore.withPermit {
                    runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND) }
                    if (stream.isHls || stream.url.contains(".m3u8", ignoreCase = true)) {
                        downloadHls(id, stream, partFile, finalFile)
                    } else {
                        downloadDirectFile(id, stream, partFile, finalFile)
                    }
                }
                if (destination == DownloadDestination.FILE_MANAGER) {
                    // Remove from private downloads list (no duplicate in protected storage), keep temp file for file manager copy
                    val updated = _downloads.value.filterNot { it.id == id }
                    _downloads.value = updated
                    saveMetadata(ctx, updated)
                    withContext(Dispatchers.Main) {
                        onExportReady?.invoke(completedFile)
                    }
                }
            } catch (_: CancellationException) {
                partFile.delete()
                modifyEntry(id) {
                    it.copy(status = DownloadStatus.CANCELLED, errorMessage = "Отменено")
                }
            } catch (t: Throwable) {
                partFile.delete()
                modifyEntry(id) {
                    it.copy(
                        status = DownloadStatus.FAILED,
                        errorMessage = t.message ?: "Ошибка загрузки"
                    )
                }
            } finally {
                activeJobs.remove(id)
            }
        }
        activeJobs[id] = job
        return id
    }

    fun cancelDownload(id: String) {
        activeJobs.remove(id)?.cancel()
        modifyEntry(id) {
            if (it.status == DownloadStatus.DOWNLOADING) {
                it.copy(status = DownloadStatus.CANCELLED, errorMessage = "Отменено")
            } else it
        }
    }

    fun deleteDownload(id: String) {
        activeJobs.remove(id)?.cancel()
        val existing = _downloads.value.firstOrNull { it.id == id }
        if (existing != null) {
            runCatching { File(existing.filePath).delete() }
            runCatching { File("${existing.filePath}.part").delete() }
        }
        val updated = _downloads.value.filterNot { it.id == id }
        _downloads.value = updated
        if (::appContext.isInitialized) {
            scope.launch { saveMetadata(appContext, updated) }
        }
    }

    private fun buildRequest(url: String, headers: Map<String, String>): Request {
        val builder = Request.Builder()
            .url(url)
            .header("User-Agent", HttpClient.DEFAULT_USER_AGENT)
        headers.forEach { (k, v) -> builder.header(k, v) }
        return builder.build()
    }

    private suspend fun downloadDirectFile(
        id: String,
        stream: StreamOption,
        partFile: File,
        finalFile: File
    ): File {
        val req = buildRequest(stream.url, stream.headers)
        downloadClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
            val body = resp.body ?: throw IOException("Пустой ответ сервера")
            val total = body.contentLength()
            var downloaded = 0L
            var chunkBudget = 0L
            var lastNotifyMs = 0L

            body.byteStream().use { input ->
                FileOutputStream(partFile).use { output ->
                    val buffer = ByteArray(32 * 1024)
                    while (true) {
                        if (!scope.isActive || activeJobs[id]?.isCancelled == true) {
                            throw CancellationException()
                        }
                        val read = input.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        chunkBudget += read
                        // Gentle pacing so parallel online video playback never starves on Wi-Fi / VPN
                        if (chunkBudget >= 256 * 1024) {
                            chunkBudget = 0L
                            delay(8)
                        }
                        val now = System.currentTimeMillis()
                        if (now - lastNotifyMs >= 900L) {
                            lastNotifyMs = now
                            val pct = if (total > 0) (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
                            modifyEntry(id, persist = false) {
                                it.copy(downloadedBytes = downloaded, totalBytes = total, progress = pct)
                            }
                        }
                    }
                }
            }

            if (finalFile.exists()) finalFile.delete()
            if (!partFile.renameTo(finalFile)) {
                partFile.copyTo(finalFile, overwrite = true)
                partFile.delete()
            }
            modifyEntry(id, persist = true) {
                it.copy(
                    filePath = finalFile.absolutePath,
                    downloadedBytes = finalFile.length(),
                    totalBytes = finalFile.length(),
                    progress = 1f,
                    status = DownloadStatus.COMPLETED,
                    errorMessage = null
                )
            }
            return finalFile
        }
    }

    private suspend fun downloadHls(
        id: String,
        stream: StreamOption,
        partFile: File,
        finalFile: File
    ): File {
        fun fetchText(url: String): String {
            downloadClient.newCall(buildRequest(url, stream.headers)).execute().use { r ->
                if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
                return r.body?.string().orEmpty()
            }
        }

        var playlistUrl = stream.url
        var playlistText = fetchText(playlistUrl)

        // If master playlist, pick highest-bandwidth variant
        if (playlistText.contains("#EXT-X-STREAM-INF")) {
            val lines = playlistText.lines()
            var bestBandwidth = -1L
            var bestVariant: String? = null
            var i = 0
            while (i < lines.size) {
                val line = lines[i].trim()
                if (line.startsWith("#EXT-X-STREAM-INF")) {
                    val bw = Regex("""BANDWIDTH=(\d+)""").find(line)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
                    val nextUrl = lines.drop(i + 1).firstOrNull { it.isNotBlank() && !it.startsWith("#") }?.trim()
                    if (nextUrl != null && bw >= bestBandwidth) {
                        bestBandwidth = bw
                        bestVariant = resolveRelative(playlistUrl, nextUrl)
                    }
                }
                i++
            }
            if (bestVariant != null) {
                playlistUrl = bestVariant
                playlistText = fetchText(playlistUrl)
            }
        }

        val segmentUrls = mutableListOf<String>()
        var hasMp4Init = false
        for (rawLine in playlistText.lines()) {
            val line = rawLine.trim()
            if (line.startsWith("#EXT-X-MAP:")) {
                val mapUri = Regex("""URI="([^"]+)"""").find(line)?.groupValues?.get(1)
                if (!mapUri.isNullOrBlank()) {
                    hasMp4Init = true
                    segmentUrls.add(resolveRelative(playlistUrl, mapUri))
                }
            } else if (line.isNotBlank() && !line.startsWith("#")) {
                segmentUrls.add(resolveRelative(playlistUrl, line))
            }
        }

        if (segmentUrls.isEmpty()) {
            throw IOException("Не найдены сегменты HLS")
        }

        val targetFile = if (hasMp4Init && finalFile.extension == "ts") {
            File(finalFile.parentFile, finalFile.nameWithoutExtension + ".mp4")
        } else {
            finalFile
        }

        var downloadedBytes = 0L
        var lastNotifyMs = 0L
        val totalSegments = segmentUrls.size
        val buffer = ByteArray(32 * 1024)

        FileOutputStream(partFile).use { output ->
            segmentUrls.forEachIndexed { index, segUrl ->
                if (activeJobs[id]?.isCancelled == true) throw CancellationException()
                downloadClient.newCall(buildRequest(segUrl, stream.headers)).execute().use { resp ->
                    if (!resp.isSuccessful) throw IOException("Ошибка сегмента HTTP ${resp.code}")
                    resp.body?.byteStream()?.use { input ->
                        while (true) {
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            downloadedBytes += read
                        }
                    }
                }
                delay(12)
                val now = System.currentTimeMillis()
                if (now - lastNotifyMs >= 900L || index == totalSegments - 1) {
                    lastNotifyMs = now
                    val pct = ((index + 1).toFloat() / totalSegments.toFloat()).coerceIn(0f, 1f)
                    modifyEntry(id, persist = false) {
                        it.copy(
                            downloadedBytes = downloadedBytes,
                            totalBytes = -1L,
                            progress = pct
                        )
                    }
                }
            }
        }

        if (targetFile.exists()) targetFile.delete()
        if (!partFile.renameTo(targetFile)) {
            partFile.copyTo(targetFile, overwrite = true)
            partFile.delete()
        }
        modifyEntry(id, persist = true) {
            it.copy(
                filePath = targetFile.absolutePath,
                downloadedBytes = targetFile.length(),
                totalBytes = targetFile.length(),
                progress = 1f,
                status = DownloadStatus.COMPLETED,
                errorMessage = null
            )
        }
        return targetFile
    }

    private fun resolveRelative(baseUrl: String, relative: String): String {
        if (relative.startsWith("http://") || relative.startsWith("https://")) return relative
        return runCatching { URI(baseUrl).resolve(relative).toString() }.getOrDefault(relative)
    }

    private fun updateEntry(entry: DownloadedVideo) {
        _downloads.update { list -> listOf(entry) + list.filterNot { it.id == entry.id } }
        if (::appContext.isInitialized) {
            scope.launch { saveMetadata(appContext, _downloads.value) }
        }
    }

    private fun modifyEntry(id: String, persist: Boolean = true, transform: (DownloadedVideo) -> DownloadedVideo) {
        _downloads.update { list ->
            list.map { if (it.id == id) transform(it) else it }
        }
        if (persist && ::appContext.isInitialized) {
            scope.launch { saveMetadata(appContext, _downloads.value) }
        }
    }

    private fun metadataFile(context: Context): File = File(context.filesDir, "kora_downloads.json")

    private fun saveMetadata(context: Context, list: List<DownloadedVideo>) {
        runCatching {
            val arr = JSONArray()
            list.forEach { d ->
                arr.put(
                    JSONObject().apply {
                        put("id", d.id)
                        put("sourceId", d.sourceId)
                        put("title", d.title)
                        put("thumbnailUrl", d.thumbnailUrl)
                        put("quality", d.quality)
                        put("durationLabel", d.durationLabel ?: "")
                        put("filePath", d.filePath)
                        put("downloadedBytes", d.downloadedBytes)
                        put("totalBytes", d.totalBytes)
                        put("progress", d.progress.toDouble())
                        put("status", d.status.name)
                        put("errorMessage", d.errorMessage ?: "")
                        put("createdAtMs", d.createdAtMs)
                    }
                )
            }
            metadataFile(context).writeText(arr.toString())
        }
    }

    private fun loadMetadata(context: Context): List<DownloadedVideo> {
        val file = metadataFile(context)
        if (!file.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(file.readText())
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val status = runCatching { DownloadStatus.valueOf(o.optString("status")) }
                        .getOrDefault(DownloadStatus.FAILED)
                    val path = o.optString("filePath")
                    // Drop completed entries whose file was manually deleted in external file manager
                    if (status == DownloadStatus.COMPLETED && !File(path).exists()) continue
                    add(
                        DownloadedVideo(
                            id = o.optString("id"),
                            sourceId = o.optString("sourceId"),
                            title = o.optString("title"),
                            thumbnailUrl = o.optString("thumbnailUrl"),
                            quality = o.optString("quality"),
                            durationLabel = o.optString("durationLabel").ifBlank { null },
                            filePath = path,
                            downloadedBytes = o.optLong("downloadedBytes", 0L),
                            totalBytes = o.optLong("totalBytes", -1L),
                            progress = o.optDouble("progress", 0.0).toFloat(),
                            status = status,
                            errorMessage = o.optString("errorMessage").ifBlank { null },
                            createdAtMs = o.optLong("createdAtMs", System.currentTimeMillis())
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 Б"
        val kb = bytes / 1024.0
        val mb = kb / 1024.0
        val gb = mb / 1024.0
        return when {
            gb >= 1.0 -> String.format("%.2f ГБ", gb)
            mb >= 1.0 -> String.format("%.1f МБ", mb)
            else -> String.format("%.0f КБ", kb)
        }
    }
}
