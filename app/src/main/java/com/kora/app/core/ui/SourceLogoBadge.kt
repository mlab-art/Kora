package com.kora.app.core.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.imageLoader
import coil.memory.MemoryCache
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.size.Precision
import coil.size.Scale
import com.kora.app.domain.model.MediaSource
import java.net.URI

/**
 * Preloads all source favicons into Coil's RAM + Disk cache during app launch / PIN lock screen
 * so that icons appear instantaneously on the very first frame with zero flicker.
 */
object SourceFaviconPreloader {
    fun faviconUrlFor(baseUrl: String): String {
        val domain = runCatching {
            URI(baseUrl).host?.removePrefix("www.")?.lowercase()
        }.getOrNull().orEmpty()
        return if (domain.isNotBlank()) {
            "https://www.google.com/s2/favicons?domain=$domain&sz=256"
        } else {
            ""
        }
    }

    fun prefetchAll(context: Context, sources: List<MediaSource>) {
        val appCtx = context.applicationContext
        val loader = appCtx.imageLoader
        sources.forEach { src ->
            val url = faviconUrlFor(src.baseUrl)
            if (url.isNotBlank()) {
                val req = ImageRequest.Builder(appCtx)
                    .data(url)
                    .memoryCacheKey(url)
                    .diskCacheKey(url)
                    .memoryCachePolicy(CachePolicy.ENABLED)
                    .diskCachePolicy(CachePolicy.ENABLED)
                    .size(256, 256)
                    .scale(Scale.FILL)
                    .precision(Precision.EXACT)
                    .build()
                loader.enqueue(req)
            }
        }
    }
}

/**
 * GitHub-safe browser-style dynamic favicon loader (Variant A):
 * Zero bundled third-party brand images in the repository.
 * Reads synchronously from Coil's preloaded MemoryCache on frame 1 for instant rendering,
 * seamlessly falling back to a crisp color-matched monogram when offline.
 */
@Composable
fun SourceLogoBadge(
    source: MediaSource,
    size: Dp = 44.dp,
    cornerRadius: Dp = 12.dp,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val shape = RoundedCornerShape(cornerRadius)
    val accent = Color(source.accentHex)

    val faviconUrl = remember(source.baseUrl) {
        SourceFaviconPreloader.faviconUrlFor(source.baseUrl)
    }

    val isInRamCache = remember(faviconUrl) {
        faviconUrl.isNotBlank() &&
            context.imageLoader.memoryCache?.get(MemoryCache.Key(faviconUrl)) != null
    }
    var faviconLoaded by remember(faviconUrl) { mutableStateOf(isInRamCache) }

    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(
                if (faviconLoaded) {
                    Brush.linearGradient(
                        listOf(
                            Color(0xFF1A1C24),
                            Color(0xFF12141B)
                        )
                    )
                } else {
                    Brush.linearGradient(
                        listOf(
                            accent,
                            accent.copy(alpha = 0.72f)
                        )
                    )
                }
            )
            .border(
                width = 1.dp,
                color = if (faviconLoaded) accent.copy(alpha = 0.45f) else Color.White.copy(alpha = 0.22f),
                shape = shape
            ),
        contentAlignment = Alignment.Center
    ) {
        // Fallback monogram (only shown if favicon is not yet cached or offline)
        if (!faviconLoaded) {
            Text(
                text = source.shortBadge,
                color = Color.White,
                fontWeight = FontWeight.Black,
                fontSize = if (size <= 36.dp) 13.sp else 15.sp
            )
        }

        if (faviconUrl.isNotBlank()) {
            val request = remember(faviconUrl) {
                ImageRequest.Builder(context)
                    .data(faviconUrl)
                    .memoryCacheKey(faviconUrl)
                    .diskCacheKey(faviconUrl)
                    .memoryCachePolicy(CachePolicy.ENABLED)
                    .diskCachePolicy(CachePolicy.ENABLED)
                    .size(256, 256)
                    .scale(Scale.FILL)
                    .precision(Precision.EXACT)
                    .crossfade(false)
                    .build()
            }
            val visualScale = if (source.id == "crocotube") 1.16f else 1f
            AsyncImage(
                model = request,
                contentDescription = source.name,
                contentScale = ContentScale.Crop,
                onSuccess = { faviconLoaded = true },
                onError = { faviconLoaded = false },
                modifier = Modifier
                    .fillMaxSize()
                    .scale(visualScale)
                    .clip(shape)
            )
        }
    }
}
