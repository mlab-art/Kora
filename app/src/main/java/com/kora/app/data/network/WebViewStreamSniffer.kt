package com.kora.app.data.network

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.kora.app.domain.model.StreamOption
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayInputStream
import java.util.Collections

/**
 * Loads a media page in an off-screen WebView and sniffs real .m3u8 / .mp4 stream URLs
 * requested by the page's JavaScript player, plus evaluates DOM <video> sources.
 * Actively blocks ad networks and pre-roll VAST/TrafficJunky video ads so they are never captured.
 */
object WebViewStreamSniffer {

    private val AD_AND_JUNK_PATTERNS = listOf(
        "trafficjunky",
        "tjstatic",
        "exoclick",
        "exosrv",
        "juicyads",
        "tsyndicate",
        "doubleclick",
        "googlesyndication",
        "adserver",
        "adservice",
        "adsystem",
        "adnetwork",
        "preroll",
        "pre-roll",
        "midroll",
        "postroll",
        "/vast",
        "vast.xml",
        "vpaid",
        "clickadu",
        "propellerads",
        "popads",
        "adsterra",
        "hilltopads",
        "plugrush",
        "ero-advertising",
        "realsrv",
        "magsrv",
        "pemsrv",
        "stripcash",
        "bongacash",
        "chaturbate.com/static",
        "stripchat.com/static",
        "/ads/",
        "/ad/",
        "banner",
        "promo",
        "teaser",
        "trailer",
        "commercial",
        "preview",
        "thumb",
        "mediabook",
        "storyboard",
        "sprite"
    )

    internal fun isAdOrJunkUrl(url: String): Boolean {
        val lower = url.lowercase()
        return AD_AND_JUNK_PATTERNS.any { lower.contains(it) }
    }

    @SuppressLint("SetJavaScriptEnabled")
    suspend fun sniffStreams(
        context: Context,
        pageUrl: String,
        timeoutMs: Long = 12_000L
    ): List<StreamOption> = withContext(Dispatchers.Main) {
        val found = Collections.synchronizedList(mutableListOf<StreamOption>())
        val firstMatch = CompletableDeferred<Unit>()

        val cookieManager = CookieManager.getInstance()
        cookieManager.setAcceptCookie(true)
        if (pageUrl.contains("pornhub", ignoreCase = true)) {
            cookieManager.setCookie("https://www.pornhub.com", "accessAgeDisclaimerPH=1; path=/")
        }

        val desktopUa =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"

        val webView = WebView(context.applicationContext)
        try {
            // Give WebView a real viewport size so React/IntersectionObserver players actually initialize!
            webView.layout(0, 0, 1280, 720)
            webView.settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                mediaPlaybackRequiresUserGesture = false
                mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                userAgentString = desktopUa
                loadsImagesAutomatically = false
                blockNetworkImage = true
            }

            fun registerUrl(reqUrl: String, origin: String?) {
                val lower = reqUrl.lowercase()
                if (isAdOrJunkUrl(lower)) return
                val isM3u8 = lower.contains(".m3u8")
                val isMp4 = lower.contains(".mp4")

                if (isM3u8 || isMp4) {
                    val quality = detectQualityFromUrl(reqUrl, isM3u8)
                    val headers = buildMap {
                        put("User-Agent", desktopUa)
                        put("Referer", pageUrl)
                        if (!origin.isNullOrBlank()) put("Origin", origin)
                    }
                    synchronized(found) {
                        if (found.none { it.url == reqUrl }) {
                            found.add(
                                StreamOption(
                                    quality = quality,
                                    url = reqUrl,
                                    isHls = isM3u8,
                                    headers = headers
                                )
                            )
                        }
                    }
                    if (!firstMatch.isCompleted) {
                        firstMatch.complete(Unit)
                    }
                }
            }

            webView.webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(
                    view: WebView?,
                    request: WebResourceRequest?
                ): WebResourceResponse? {
                    val reqUrl = request?.url?.toString().orEmpty()
                    if (isAdOrJunkUrl(reqUrl)) {
                        return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
                    }
                    registerUrl(reqUrl, request?.requestHeaders?.get("Origin"))
                    return super.shouldInterceptRequest(view, request)
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    // Auto-pass age gates & extract <video> / flashvars / xplayerSettings URLs if present
                    val js = """
                        (function() {
                            try {
                                var btns = document.querySelectorAll('button, a');
                                for (var i = 0; i < btns.length; i++) {
                                    var t = (btns[i].innerText || '').toLowerCase();
                                    if (t.indexOf('18') !== -1 && (t.indexOf('enter') !== -1 || t.indexOf('older') !== -1 || t.indexOf('agree') !== -1)) {
                                        btns[i].click();
                                        break;
                                    }
                                }
                                var urls = [];
                                if (window.html5player) {
                                    if (window.html5player.url_hls) urls.push(window.html5player.url_hls);
                                    if (window.html5player.url_high) urls.push(window.html5player.url_high);
                                    if (window.html5player.url_low) urls.push(window.html5player.url_low);
                                }
                                // PornHub flashvars_* mediaDefinitions
                                for (var k in window) {
                                    if (k.indexOf('flashvars_') === 0 && window[k] && window[k].mediaDefinitions) {
                                        var defs = window[k].mediaDefinitions;
                                        for (var d = 0; d < defs.length; d++) {
                                            var vu = defs[d] && defs[d].videoUrl;
                                            if (vu && vu.indexOf('http') === 0 && vu.indexOf('get_media') === -1) {
                                                urls.push(vu);
                                            }
                                        }
                                    }
                                }
                                // xHamster window.initials.xplayerSettings
                                if (window.initials && window.initials.xplayerSettings && window.initials.xplayerSettings.sources) {
                                    var src = window.initials.xplayerSettings.sources;
                                    if (src.hls && src.hls.h264 && src.hls.h264.url) urls.push(src.hls.h264.url);
                                    if (src.standard && src.standard.h264) {
                                        var arr = src.standard.h264;
                                        for (var x = 0; x < arr.length; x++) {
                                            if (arr[x] && arr[x].url) urls.push(arr[x].url);
                                        }
                                    }
                                }
                                var vids = document.querySelectorAll('video, video source');
                                for (var j = 0; j < vids.length; j++) {
                                    var s = vids[j].currentSrc || vids[j].src;
                                    if (s && s.indexOf('http') === 0) urls.push(s);
                                }
                                if (urls.length === 0) {
                                    var playBtn = document.querySelector('.big-button, #html5video .play, .play-button');
                                    if (playBtn) playBtn.click();
                                }
                                return urls.join('||');
                            } catch (e) { return ''; }
                        })();
                    """.trimIndent()
                    view?.evaluateJavascript(js) { res ->
                        val cleaned = res?.trim('"').orEmpty()
                        if (cleaned.isNotBlank()) {
                            cleaned.split("||").forEach { candidate ->
                                registerUrl(candidate.replace("\\/", "/"), null)
                            }
                        }
                    }
                }
            }

            webView.loadUrl(pageUrl)

            val matched = withTimeoutOrNull(timeoutMs) {
                firstMatch.await()
                true
            } ?: false

            if (matched) {
                kotlinx.coroutines.delay(1500)
            }
        } finally {
            webView.stopLoading()
            webView.destroy()
        }

        found.sortedByDescending { JsonUtils.qualityRank(it.quality, it.isHls) }
    }

    private fun detectQualityFromUrl(url: String, isHls: Boolean): String {
        val lower = url.lowercase()
        return when {
            lower.contains("2160") || lower.contains("4k") -> if (isHls) "4K (HLS)" else "4K"
            lower.contains("1080") -> if (isHls) "1080p (HLS)" else "1080p"
            lower.contains("720") -> if (isHls) "720p (HLS)" else "720p"
            lower.contains("480") -> if (isHls) "480p (HLS)" else "480p"
            lower.contains("360") -> if (isHls) "360p (HLS)" else "360p"
            isHls -> "Auto (HLS)"
            else -> "HD"
        }
    }
}
