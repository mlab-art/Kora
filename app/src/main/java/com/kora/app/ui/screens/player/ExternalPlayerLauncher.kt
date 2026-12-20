package com.kora.app.ui.screens.player

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import com.kora.app.domain.model.MediaItem
import com.kora.app.domain.model.StreamOption

data class InstalledVideoPlayer(
    val packageName: String,
    val appName: String
)

object ExternalPlayerLauncher {

    fun queryInstalledPlayers(context: Context): List<InstalledVideoPlayer> {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(Uri.parse("https://example.com/video.mp4"), "video/*")
        }
        val pm = context.packageManager
        val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
        }

        return resolved
            .mapNotNull { info ->
                val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
                if (pkg == context.packageName) return@mapNotNull null
                val label = info.loadLabel(pm).toString().trim().ifBlank { pkg }
                InstalledVideoPlayer(packageName = pkg, appName = label)
            }
            .distinctBy { it.packageName }
            .sortedBy { it.appName.lowercase() }
    }

    /**
     * Picks the most compatible stream for external TV players (preferring direct MP4 over HLS).
     */
    fun pickBestStreamForExternal(streams: List<StreamOption>): StreamOption {
        val direct1080 = streams.firstOrNull { !it.isHls && it.quality.contains("1080", true) }
        if (direct1080 != null) return direct1080
        val anyDirectMp4 = streams.firstOrNull { !it.isHls }
        if (anyDirectMp4 != null) return anyDirectMp4
        return streams.first()
    }

    fun launch(
        context: Context,
        item: MediaItem,
        stream: StreamOption,
        targetPackage: String? = null
    ): Boolean {
        return runCatching {
            val isVimu = targetPackage?.contains("vimu", ignoreCase = true) == true ||
                targetPackage?.contains("gtvbox", ignoreCase = true) == true

            // ViMu expects video/* even for HLS; other players accept application/vnd.apple.mpegurl or video/*
            val mime = when {
                isVimu -> "video/*"
                stream.isHls -> "application/vnd.apple.mpegurl"
                else -> "video/*"
            }

            val headersBundle = Bundle().apply {
                stream.headers.forEach { (k, v) -> putString(k, v) }
            }
            val headerPairs = stream.headers.flatMap { listOf(it.key, it.value) }.toTypedArray()

            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(Uri.parse(stream.url), mime)
                putExtra("title", item.title)
                putExtra("forcename", item.title) // ViMu title extra
                if (stream.headers.isNotEmpty()) {
                    putExtra("android.media.intent.extra.HTTP_HEADERS", headersBundle)
                    if (isVimu) {
                        putExtra("headers", headersBundle)
                    } else {
                        putExtra("headers", headerPairs)
                    }
                }
                if (!targetPackage.isNullOrBlank()) {
                    setPackage(targetPackage)
                }
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }

            if (!targetPackage.isNullOrBlank()) {
                context.startActivity(intent)
            } else {
                val chooser = Intent.createChooser(intent, "Открыть в плеере").apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(chooser)
            }
            true
        }.getOrDefault(false)
    }
}
