package com.kora.app.ui.screens.downloads

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DownloadForOffline
import androidx.compose.material.icons.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import coil.compose.AsyncImage
import com.kora.app.core.theme.AccentAmber
import com.kora.app.core.i18n.tr
import com.kora.app.core.theme.AccentCrimson
import com.kora.app.core.theme.AccentCyan
import com.kora.app.core.theme.BackgroundDark
import com.kora.app.core.theme.SurfaceDark
import com.kora.app.core.theme.SurfaceVariantDark
import com.kora.app.core.theme.TextPrimary
import com.kora.app.core.theme.TextSecondary
import com.kora.app.core.ui.TvFocusableCard
import com.kora.app.data.downloads.DownloadStatus
import com.kora.app.data.downloads.DownloadedVideo
import com.kora.app.data.downloads.FileManagerHelper
import com.kora.app.data.downloads.VideoDownloadManager
import com.kora.app.data.settings.AppSettings
import java.io.File

@Composable
fun DownloadsScreen(
    settings: AppSettings,
    onPlayOffline: (DownloadedVideo) -> Unit,
    onSuppressNextAutoLock: () -> Unit
) {
    val context = LocalContext.current
    val isCompactPhone = LocalConfiguration.current.screenWidthDp < 600
    val downloads by VideoDownloadManager.downloads.collectAsState()
    var selectedForActions by remember { mutableStateOf<DownloadedVideo?>(null) }
    var selectedForExport by remember { mutableStateOf<DownloadedVideo?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BackgroundDark)
            .padding(horizontal = if (isCompactPhone) 16.dp else 24.dp, vertical = 18.dp)
    ) {
        // Header
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = tr("Загрузки", "Downloads"),
                style = MaterialTheme.typography.headlineMedium,
                color = TextPrimary,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = tr("Защищённое хранилище", "Private vault"),
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(Modifier.height(16.dp))

        if (downloads.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Rounded.DownloadForOffline,
                        contentDescription = null,
                        tint = AccentCyan,
                        modifier = Modifier.size(56.dp)
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = tr("Пока нет загруженных видео", "No downloaded videos yet"),
                        style = MaterialTheme.typography.titleLarge,
                        color = TextPrimary
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = tr(
                            "Откройте любое видео и нажмите «Скачать» в плеере — файлы сохранятся в приватную папку и будут доступны офлайн и через проводник",
                            "Open any video and tap Download in the player — files will be saved privately for offline playback or exported via File Manager"
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                        modifier = Modifier.widthIn(max = 520.dp)
                    )
                }
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(downloads, key = { it.id }) { item ->
                    DownloadItemRow(
                        item = item,
                        isCompactPhone = isCompactPhone,
                        onOpen = {
                            if (item.status == DownloadStatus.COMPLETED) {
                                onPlayOffline(item)
                            } else {
                                selectedForActions = item
                            }
                        },
                        onExport = {
                            selectedForExport = item
                        },
                        onCancelOrDelete = {
                            if (item.status == DownloadStatus.DOWNLOADING) {
                                VideoDownloadManager.cancelDownload(item.id)
                            } else {
                                VideoDownloadManager.deleteDownload(item.id)
                            }
                        },
                        onShowActions = { selectedForActions = item }
                    )
                }
            }
        }
    }

    selectedForActions?.let { entry ->
        DownloadActionsDialog(
            entry = entry,
            fileManagerName = settings.defaultFileManagerName.ifBlank { "проводник" },
            onPlay = {
                selectedForActions = null
                onPlayOffline(entry)
            },
            onExport = {
                selectedForActions = null
                selectedForExport = entry
            },
            onDelete = {
                selectedForActions = null
                if (entry.status == DownloadStatus.DOWNLOADING) {
                    VideoDownloadManager.cancelDownload(entry.id)
                } else {
                    VideoDownloadManager.deleteDownload(entry.id)
                }
            },
            onDismiss = { selectedForActions = null }
        )
    }

    selectedForExport?.let { entry ->
        ExportModeDialog(
            entry = entry,
            onCopy = {
                selectedForExport = null
                FileManagerHelper.exportToFileManager(
                    context = context,
                    file = File(entry.filePath),
                    preferredPackage = settings.defaultFileManagerPackage,
                    onBeforeLaunch = onSuppressNextAutoLock
                )
            },
            onMoveAndDelete = {
                selectedForExport = null
                val tempFile = VideoDownloadManager.moveToTempExportAndRemove(entry)
                if (tempFile != null) {
                    FileManagerHelper.exportToFileManager(
                        context = context,
                        file = tempFile,
                        preferredPackage = settings.defaultFileManagerPackage,
                        onBeforeLaunch = onSuppressNextAutoLock
                    )
                }
            },
            onDismiss = { selectedForExport = null }
        )
    }
}

@Composable
private fun DownloadItemRow(
    item: DownloadedVideo,
    isCompactPhone: Boolean,
    onOpen: () -> Unit,
    onExport: () -> Unit,
    onCancelOrDelete: () -> Unit,
    onShowActions: () -> Unit
) {
    if (isCompactPhone) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(SurfaceDark)
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            TvFocusableCard(
                onClick = onOpen,
                modifier = Modifier.fillMaxWidth(),
                containerColor = SurfaceVariantDark,
                focusedBorderColor = AccentCrimson,
                cornerRadius = 12.dp,
                scaleOnFocus = false
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    DownloadThumbBox(item = item, widthDp = 112, heightDp = 64)
                    Spacer(Modifier.width(12.dp))
                    DownloadInfoColumn(item = item, modifier = Modifier.weight(1f))
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (item.status == DownloadStatus.COMPLETED) {
                    TvFocusableCard(
                        onClick = onExport,
                        modifier = Modifier.weight(1f),
                        containerColor = SurfaceVariantDark,
                        focusedBorderColor = AccentCyan,
                        cornerRadius = 12.dp,
                        scaleOnFocus = false
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DriveFileMove,
                                contentDescription = tr("Сохранить в…", "Export"),
                                tint = AccentCyan,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = tr("Сохранить в…", "Export…"),
                                style = MaterialTheme.typography.labelLarge,
                                color = TextPrimary,
                                maxLines = 1
                            )
                        }
                    }
                }

                TvFocusableCard(
                    onClick = onCancelOrDelete,
                    modifier = Modifier.weight(if (item.status == DownloadStatus.COMPLETED) 0.72f else 1f),
                    containerColor = SurfaceVariantDark,
                    focusedBorderColor = AccentCrimson,
                    cornerRadius = 12.dp,
                    scaleOnFocus = false
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = if (item.status == DownloadStatus.DOWNLOADING) Icons.Rounded.Close else Icons.Rounded.Delete,
                            contentDescription = if (item.status == DownloadStatus.DOWNLOADING) tr("Отменить", "Cancel") else tr("Удалить", "Delete"),
                            tint = AccentCrimson,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (item.status == DownloadStatus.DOWNLOADING) tr("Отменить", "Cancel") else tr("Удалить", "Delete"),
                            style = MaterialTheme.typography.labelLarge,
                            color = AccentCrimson,
                            maxLines = 1
                        )
                    }
                }
            }
        }
        return
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(SurfaceDark)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Main clickable card area (Play offline / Open actions)
        TvFocusableCard(
            onClick = onOpen,
            modifier = Modifier.weight(1f),
            containerColor = SurfaceVariantDark,
            focusedBorderColor = AccentCrimson,
            cornerRadius = 12.dp,
            scaleOnFocus = false
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                DownloadThumbBox(item = item, widthDp = 128, heightDp = 74)
                Spacer(Modifier.width(12.dp))
                DownloadInfoColumn(item = item, modifier = Modifier.weight(1f))
            }
        }

        // Right-side quick action buttons (TV D-Pad focusable)
        if (item.status == DownloadStatus.COMPLETED) {
            TvFocusableCard(
                onClick = onExport,
                containerColor = SurfaceVariantDark,
                focusedBorderColor = AccentCyan,
                cornerRadius = 12.dp,
                scaleOnFocus = false
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DriveFileMove,
                        contentDescription = tr("Сохранить в…", "Export"),
                        tint = AccentCyan,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = tr("Сохранить в…", "Export…"),
                        style = MaterialTheme.typography.labelLarge,
                        color = TextPrimary
                    )
                }
            }
        }

        TvFocusableCard(
            onClick = onCancelOrDelete,
            containerColor = SurfaceVariantDark,
            focusedBorderColor = AccentCrimson,
            cornerRadius = 12.dp,
            scaleOnFocus = false
        ) {
            Box(
                modifier = Modifier.padding(14.dp),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (item.status == DownloadStatus.DOWNLOADING) Icons.Rounded.Close else Icons.Rounded.Delete,
                    contentDescription = if (item.status == DownloadStatus.DOWNLOADING) tr("Отменить", "Cancel") else tr("Удалить", "Delete"),
                    tint = AccentCrimson,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun DownloadThumbBox(
    item: DownloadedVideo,
    widthDp: Int,
    heightDp: Int
) {
    Box(
        modifier = Modifier
            .size(width = widthDp.dp, height = heightDp.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF141722))
    ) {
        if (item.thumbnailUrl.isNotBlank()) {
            AsyncImage(
                model = item.thumbnailUrl,
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
        if (item.status == DownloadStatus.COMPLETED) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(32.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.Black.copy(alpha = 0.6f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(5.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(Color.Black.copy(alpha = 0.72f))
                .padding(horizontal = 5.dp, vertical = 2.dp)
        ) {
            Text(
                text = item.quality,
                color = Color.White,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun DownloadInfoColumn(
    item: DownloadedVideo,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Text(
            text = item.title,
            style = MaterialTheme.typography.titleSmall,
            color = TextPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(6.dp))

        when (item.status) {
            DownloadStatus.DOWNLOADING -> {
                val pctInt = (item.progress * 100).toInt().coerceIn(0, 100)
                val sizeText = if (item.totalBytes > 0) {
                    "${VideoDownloadManager.formatBytes(item.downloadedBytes)} / ${VideoDownloadManager.formatBytes(item.totalBytes)} ($pctInt%)"
                } else {
                    "${VideoDownloadManager.formatBytes(item.downloadedBytes)} ($pctInt%)"
                }
                Text(
                    text = "${tr("Скачивание", "Downloading")} • $sizeText",
                    style = MaterialTheme.typography.labelMedium,
                    color = AccentCyan,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = { item.progress.coerceIn(0f, 1f) },
                    color = AccentCyan,
                    trackColor = Color.White.copy(alpha = 0.14f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(3.dp))
                )
            }
            DownloadStatus.COMPLETED -> {
                val sizeStr = VideoDownloadManager.formatBytes(
                    File(item.filePath).length().takeIf { it > 0 } ?: item.downloadedBytes
                )
                val dur = item.durationLabel?.let { " • $it" }.orEmpty()
                Text(
                    text = "${tr("Готово", "Ready")} • $sizeStr$dur",
                    style = MaterialTheme.typography.labelMedium,
                    color = Color(0xFF4ADE80),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            DownloadStatus.FAILED -> {
                Text(
                    text = "${tr("Ошибка", "Error")}: ${item.errorMessage ?: tr("не удалось скачать", "download failed")}",
                    style = MaterialTheme.typography.labelMedium,
                    color = AccentCrimson,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            DownloadStatus.CANCELLED -> {
                Text(
                    text = tr("Отменено", "Cancelled"),
                    style = MaterialTheme.typography.labelMedium,
                    color = AccentAmber
                )
            }
        }
    }
}

@Composable
private fun DownloadActionsDialog(
    entry: DownloadedVideo,
    fileManagerName: String,
    onPlay: () -> Unit,
    onExport: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(60)
        runCatching { firstFocus.requestFocus() }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = SurfaceDark,
            tonalElevation = 8.dp,
            modifier = Modifier
                .widthIn(max = 380.dp)
                .fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = entry.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                if (entry.status == DownloadStatus.COMPLETED) {
                    TvFocusableCard(
                        onClick = onPlay,
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(firstFocus),
                        containerColor = AccentCrimson.copy(alpha = 0.2f),
                        focusedBorderColor = AccentCrimson,
                        cornerRadius = 12.dp,
                        scaleOnFocus = false
                    ) {
                        Text(
                            text = "Смотреть офлайн",
                            color = TextPrimary,
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                        )
                    }

                    TvFocusableCard(
                        onClick = onExport,
                        modifier = Modifier.fillMaxWidth(),
                        containerColor = SurfaceVariantDark,
                        focusedBorderColor = AccentCyan,
                        cornerRadius = 12.dp,
                        scaleOnFocus = false
                    ) {
                        Text(
                            text = "Сохранить в папку / сеть ($fileManagerName)",
                            color = TextPrimary,
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                        )
                    }
                }

                TvFocusableCard(
                    onClick = onDelete,
                    modifier = Modifier
                        .fillMaxWidth()
                        .let { if (entry.status != DownloadStatus.COMPLETED) it.focusRequester(firstFocus) else it },
                    containerColor = SurfaceVariantDark,
                    focusedBorderColor = AccentCrimson,
                    cornerRadius = 12.dp,
                    scaleOnFocus = false
                ) {
                    Text(
                        text = if (entry.status == DownloadStatus.DOWNLOADING) "Отменить загрузку" else "Удалить файл",
                        color = AccentCrimson,
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                    )
                }

                TvFocusableCard(
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = SurfaceVariantDark,
                    focusedBorderColor = AccentCyan,
                    cornerRadius = 12.dp,
                    scaleOnFocus = false
                ) {
                    Text(
                        text = "Закрыть",
                        color = TextSecondary,
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ExportModeDialog(
    entry: DownloadedVideo,
    onCopy: () -> Unit,
    onMoveAndDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        runCatching { firstFocus.requestFocus() }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = SurfaceDark,
            tonalElevation = 8.dp,
            modifier = Modifier
                .widthIn(max = 440.dp)
                .fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = tr("Экспорт в файловый менеджер", "Export to File Manager"),
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary
                )
                Text(
                    text = entry.title,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                TvFocusableCard(
                    onClick = onCopy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(firstFocus),
                    containerColor = SurfaceVariantDark,
                    focusedBorderColor = AccentCyan,
                    cornerRadius = 12.dp,
                    scaleOnFocus = false
                ) {
                    Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                        Text(
                            text = tr("Скопировать в проводник", "Copy to File Manager"),
                            color = TextPrimary,
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = tr("Оставить копию в защищённом хранилище Kora", "Keep a copy in Kora private vault"),
                            color = TextSecondary,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }

                TvFocusableCard(
                    onClick = onMoveAndDelete,
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = SurfaceVariantDark,
                    focusedBorderColor = AccentCrimson,
                    cornerRadius = 12.dp,
                    scaleOnFocus = false
                ) {
                    Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                        Text(
                            text = tr("Переместить и удалить из приватной папки", "Move & delete from private vault"),
                            color = AccentCrimson,
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = tr("Освободить место в Kora после передачи в проводник", "Free up space in Kora after handing off to File Manager"),
                            color = TextSecondary,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }

                TvFocusableCard(
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = SurfaceVariantDark,
                    focusedBorderColor = AccentCyan,
                    cornerRadius = 12.dp,
                    scaleOnFocus = false
                ) {
                    Text(
                        text = tr("Отмена", "Cancel"),
                        color = TextSecondary,
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                    )
                }
            }
        }
    }
}
