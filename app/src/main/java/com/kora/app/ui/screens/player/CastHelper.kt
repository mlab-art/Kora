package com.kora.app.ui.screens.player

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import com.kora.app.data.provider.BuiltInSources
import com.kora.app.data.provider.ProviderRegistry
import com.kora.app.domain.model.MediaItem
import com.kora.app.domain.model.StreamOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object CastHelper {

    /**
     * Opens Samsung Smart View (if present) or Android's native Cast / Wireless Display screen picker.
     */
    fun openSystemCastSettings(
        context: Context,
        onBeforeLaunch: () -> Unit = {}
    ): Boolean {
        onBeforeLaunch()
        val pm = context.packageManager
        val samsungSmartView = pm.getLaunchIntentForPackage("com.samsung.android.smartmirroring")
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        val intents = buildList {
            if (samsungSmartView != null) add(samsungSmartView)
            add(Intent(Settings.ACTION_CAST_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            add(Intent("android.settings.WIFI_DISPLAY_SETTINGS").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            add(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        for (intent in intents) {
            val started = runCatching {
                context.startActivity(intent)
                true
            }.getOrDefault(false)
            if (started) return true
        }
        Toast.makeText(context, "Не удалось открыть настройки трансляции", Toast.LENGTH_SHORT).show()
        return false
    }

    /**
     * Routes the video stream through Kora's built-in LocalStreamProxy (injecting Referer/Origin/UA,
     * Stripchat Mouflon decoding, and fMP4->MPEG-TS remuxing for live cams) and launches VLC,
     * Web Video Caster, BubbleUPnP, MX Player, etc. with zero HTTP 403 / format errors!
     */
    suspend fun castStreamUrl(
        context: Context,
        item: MediaItem,
        stream: StreamOption,
        onBeforeLaunch: () -> Unit = {}
    ): Boolean {
        val localIp = withContext(Dispatchers.IO) {
            DlnaCastManager.getLocalWifiIp(context) ?: "127.0.0.1"
        }

        val effectiveStream = withContext(Dispatchers.IO) {
            if (item.isLive && item.pageUrl.startsWith("http")) {
                val src = BuiltInSources.all.firstOrNull { it.id == item.sourceId }
                val fresh = if (src != null) {
                    runCatching { ProviderRegistry.getProvider(context, src).resolveStreams(item) }.getOrNull()
                } else null
                fresh?.firstOrNull { !it.isWebEmbed } ?: stream
            } else {
                stream
            }
        }

        val proxyInfo = withContext(Dispatchers.IO) {
            LocalStreamProxy.registerStream(
                stream = effectiveStream,
                localWifiIp = localIp,
                preferNativeHls = !item.isLive,
                context = context,
                item = item
            )
        }
        val targetUrl = proxyInfo?.proxyUrl ?: effectiveStream.url

        val intent = Intent(Intent.ACTION_VIEW).apply {
            // Always use video/* so Android chooser lists VLC, Web Video Caster, BubbleUPnP, MX Player, etc.
            setDataAndType(Uri.parse(targetUrl), "video/*")
            putExtra("title", item.title)
            putExtra(Intent.EXTRA_TITLE, item.title)
            // Force VLC & other external players (even in Miracast secondary-display mode)
            // to replace the currently playing video and start the new stream immediately!
            putExtra("from_start", true)
            putExtra("position", 0L)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        return runCatching {
            onBeforeLaunch()
            context.startActivity(
                Intent.createChooser(intent, "Транслировать видео через…")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            true
        }.getOrElse {
            openSystemCastSettings(context, onBeforeLaunch)
        }
    }
}
