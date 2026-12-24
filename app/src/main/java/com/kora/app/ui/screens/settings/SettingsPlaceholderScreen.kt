package com.kora.app.ui.screens.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Pin
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import coil.Coil
import coil.annotation.ExperimentalCoilApi
import com.kora.app.BuildConfig
import com.kora.app.core.i18n.AppLanguage
import com.kora.app.core.i18n.LocalAppLanguage
import com.kora.app.core.i18n.tr
import com.kora.app.core.i18n.trSync
import com.kora.app.core.theme.AccentCrimson
import com.kora.app.core.theme.SurfaceDark
import com.kora.app.core.theme.SurfaceVariantDark
import com.kora.app.core.theme.TextPrimary
import com.kora.app.core.theme.TextSecondary
import com.kora.app.core.ui.InterfaceMode
import com.kora.app.core.ui.TvFocusableCard
import com.kora.app.data.downloads.FileManagerHelper
import com.kora.app.data.downloads.InstalledFileManager
import com.kora.app.data.network.HttpClient
import com.kora.app.data.settings.AppSettings
import com.kora.app.ui.screens.lock.SetPinDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

@Composable
fun SettingsScreen(
    settings: AppSettings,
    biometricAvailable: Boolean,
    isAndroidTv: Boolean = false,
    onSetPin: (String) -> Unit,
    onToggleLock: (Boolean) -> Unit,
    onToggleBiometric: (Boolean) -> Unit,
    onToggleLockOnBackground: (Boolean) -> Unit,
    onToggleSecureScreen: (Boolean) -> Unit,
    onSelectFileManager: (String, String) -> Unit,
    onSelectInterfaceMode: (InterfaceMode) -> Unit,
    onSelectLanguage: (AppLanguage) -> Unit,
    onToggleAlwaysBestQuality: (Boolean) -> Unit,
    onToggleRememberMute: (Boolean) -> Unit,
    onSelectMinDuration: (Int) -> Unit,
    onToggleLanCastReceiver: (Boolean) -> Unit = {},
    onToggleLanCastRequireApproval: (Boolean) -> Unit = {},
    onClearTrustedCastSenders: () -> Unit = {},
    onSuppressNextAutoLock: () -> Unit = {},
    onLockNow: () -> Unit
) {
    val context = LocalContext.current
    val lang = LocalAppLanguage.current
    val scope = rememberCoroutineScope()
    var showSetPinDialog by remember { mutableStateOf(false) }
    var showFileManagerDialog by remember { mutableStateOf(false) }
    var showInterfaceModeDialog by remember { mutableStateOf(false) }
    var showLanguageDialog by remember { mutableStateOf(false) }
    var showDurationDialog by remember { mutableStateOf(false) }

    var cacheBytes by remember { mutableLongStateOf(-1L) }
    var cacheClearedNow by remember { mutableStateOf(false) }
    var isCheckingUpdate by remember { mutableStateOf(false) }
    var updateStatusText by remember { mutableStateOf<String?>(null) }
    var availableUpdate by remember { mutableStateOf<GitHubReleaseInfo?>(null) }

    LaunchedEffect(Unit) {
        cacheBytes = withContext(Dispatchers.IO) { computeDirSize(context.cacheDir) }
    }

    val fileManagerSubtitle = if (settings.defaultFileManagerPackage.isBlank()) {
        tr("Спрашивать каждый раз (CX Проводник, сеть и др.)", "Ask every time (CX Explorer, network shares, etc.)")
    } else {
        tr(
            "По умолчанию: ${settings.defaultFileManagerName.ifBlank { settings.defaultFileManagerPackage }}",
            "Default: ${settings.defaultFileManagerName.ifBlank { settings.defaultFileManagerPackage }}"
        )
    }

    val durationSubtitle = if (settings.minDurationMinutes <= 0) {
        tr("Показывать видео любой длительности", "Show videos of any length")
    } else {
        tr("Скрывать видео короче ${settings.minDurationMinutes} мин", "Hide videos shorter than ${settings.minDurationMinutes} min")
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(tr("Настройки", "Settings"), style = MaterialTheme.typography.headlineMedium, color = TextPrimary)
            Text(
                tr("Безопасность, интерфейс и приватность", "Security, interface & privacy"),
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
                modifier = Modifier.padding(bottom = 8.dp)
            )
        }

        item {
            SettingActionItem(
                title = tr("Язык / Language", "Language"),
                subtitle = settings.language.nativeName,
                icon = Icons.Rounded.Language,
                onClick = { showLanguageDialog = true }
            )
        }

        item {
            SettingActionItem(
                title = tr("Режим интерфейса", "Interface Mode"),
                subtitle = "${settings.interfaceMode.localizedLabel(lang)} — ${settings.interfaceMode.localizedDescription(lang)}",
                icon = Icons.Rounded.Devices,
                onClick = { showInterfaceModeDialog = true }
            )
        }

        item {
            SettingActionItem(
                title = tr("Проводник по умолчанию (Загрузки)", "Default File Manager (Downloads)"),
                subtitle = fileManagerSubtitle,
                icon = Icons.Rounded.FolderOpen,
                onClick = { showFileManagerDialog = true }
            )
        }

        item {
            SettingToggleItem(
                title = tr("Всегда лучшее качество", "Always Best Quality"),
                subtitle = tr("Автоматически запускать 4K / 1440p / 1080p без выбора вручную", "Auto-select 4K / 1440p / 1080p automatically"),
                checked = settings.alwaysBestQuality,
                onCheckedChange = onToggleAlwaysBestQuality
            )
        }

        item {
            SettingActionItem(
                title = tr("Минимальная длительность видео", "Minimum Video Duration"),
                subtitle = durationSubtitle,
                icon = Icons.Rounded.Timer,
                onClick = { showDurationDialog = true }
            )
        }

        item {
            SettingToggleItem(
                title = tr("Запоминать беззвучный режим", "Remember Mute Mode"),
                subtitle = tr(
                    "Сохранять выключенный звук между видео и перезапусками",
                    "Keep muted state across videos and app restarts"
                ),
                checked = settings.rememberMuteState,
                onCheckedChange = onToggleRememberMute
            )
        }

        item {
            SettingToggleItem(
                title = tr("Блокировка входа (PIN / Биометрия)", "App Lock (PIN / Biometrics)"),
                subtitle = if (settings.hasPin) {
                    tr("Запрашивать PIN-код при запуске", "Require PIN on startup")
                } else {
                    tr("Нажмите, чтобы задать 4-значный PIN-код", "Tap to set a 4-digit PIN")
                },
                checked = settings.lockEnabled && settings.hasPin,
                onCheckedChange = { enable ->
                    if (enable && !settings.hasPin) {
                        showSetPinDialog = true
                    } else {
                        onToggleLock(enable)
                    }
                }
            )
        }

        if (settings.hasPin && settings.lockEnabled) {
            if (biometricAvailable) {
                item {
                    SettingToggleItem(
                        title = tr("Вход по биометрии", "Biometric Unlock"),
                        subtitle = tr("Использовать отпечаток пальца или Face ID", "Use fingerprint or Face ID"),
                        checked = settings.biometricEnabled,
                        onCheckedChange = onToggleBiometric
                    )
                }
            }

            item {
                SettingToggleItem(
                    title = tr("Автоблокировка при сворачивании", "Auto-lock in Background"),
                    subtitle = tr("Блокировать приложение при выходе в фон", "Lock app when minimized"),
                    checked = settings.lockOnBackground,
                    onCheckedChange = onToggleLockOnBackground
                )
            }

            item {
                SettingActionItem(
                    title = tr("Сменить PIN-код", "Change PIN"),
                    subtitle = tr("Задать новый 4-значный код", "Set a new 4-digit PIN"),
                    icon = Icons.Rounded.Pin,
                    onClick = { showSetPinDialog = true }
                )
            }
        }

        item {
            SettingToggleItem(
                title = tr("Защита от скриншотов", "Screenshot Protection"),
                subtitle = tr("Скрывать экран в недавних приложениях (FLAG_SECURE)", "Hide screen in recent apps (FLAG_SECURE)"),
                checked = settings.secureScreen,
                onCheckedChange = onToggleSecureScreen
            )
        }

        if (isAndroidTv) {
            item {
                SettingToggleItem(
                    title = tr("Приём трансляций (Kora TV)", "Receive Cast (Kora TV)"),
                    subtitle = tr("Принимать видео по Wi-Fi с телефона Kora", "Accept Wi-Fi cast streams from Kora Phone"),
                    checked = settings.lanCastReceiverEnabled,
                    onCheckedChange = onToggleLanCastReceiver
                )
            }
            if (settings.lanCastReceiverEnabled) {
                item {
                    SettingToggleItem(
                        title = tr("Подтверждать новые устройства", "Confirm New Cast Devices"),
                        subtitle = tr("Спрашивать разрешение при первом подключении по Wi-Fi", "Ask permission on first Wi-Fi connection"),
                        checked = settings.lanCastRequireApproval,
                        onCheckedChange = onToggleLanCastRequireApproval
                    )
                }
                if (settings.trustedCastSenders.isNotEmpty()) {
                    item {
                        SettingActionItem(
                            title = tr("Сбросить доверенные устройства", "Reset Trusted Cast Devices"),
                            subtitle = tr(
                                "Разрешено устройств: ${settings.trustedCastSenders.size}",
                                "Trusted devices: ${settings.trustedCastSenders.size}"
                            ),
                            icon = Icons.Rounded.DeleteSweep,
                            onClick = onClearTrustedCastSenders
                        )
                    }
                }
            }
        }

        item {
            val cacheSubtitle = when {
                cacheClearedNow -> tr("Кэш очищен", "Cache cleared")
                cacheBytes < 0L -> tr("Подсчёт размера...", "Calculating size...")
                else -> tr("Занято: ${formatCacheSize(cacheBytes)}", "Used: ${formatCacheSize(cacheBytes)}")
            }
            SettingActionItem(
                title = tr("Очистить кэш превью", "Clear Preview Cache"),
                subtitle = cacheSubtitle,
                icon = Icons.Rounded.DeleteSweep,
                onClick = {
                    scope.launch {
                        clearPreviewCache(context)
                        cacheBytes = withContext(Dispatchers.IO) { computeDirSize(context.cacheDir) }
                        cacheClearedNow = true
                    }
                }
            )
        }

        item {
            val updateSubtitle = when {
                isCheckingUpdate -> tr("Проверка обновлений...", "Checking for updates...")
                updateStatusText != null -> updateStatusText!!
                else -> tr(
                    "Текущая версия: ${BuildConfig.VERSION_NAME}",
                    "Current version: ${BuildConfig.VERSION_NAME}"
                )
            }
            SettingActionItem(
                title = tr("Проверить обновления", "Check for Updates"),
                subtitle = updateSubtitle,
                icon = Icons.Rounded.SystemUpdate,
                onClick = {
                    if (isCheckingUpdate) return@SettingActionItem
                    isCheckingUpdate = true
                    updateStatusText = null
                    scope.launch {
                        val result = checkLatestGitHubRelease()
                        isCheckingUpdate = false
                        if (result == null) {
                            updateStatusText = trSync(
                                lang,
                                "Не удалось проверить (проверьте интернет)",
                                "Failed to check (check connection)"
                            )
                        } else if (isNewerVersion(result.version, BuildConfig.VERSION_NAME)) {
                            updateStatusText = trSync(
                                lang,
                                "Доступна новая версия: ${result.version}",
                                "New version available: ${result.version}"
                            )
                            availableUpdate = result
                        } else {
                            updateStatusText = trSync(
                                lang,
                                "Установлена последняя версия (${BuildConfig.VERSION_NAME})",
                                "You are up to date (${BuildConfig.VERSION_NAME})"
                            )
                        }
                    }
                }
            )
        }

        item {
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "Kora • ${tr("Версия", "Version")} ${BuildConfig.VERSION_NAME}",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary.copy(alpha = 0.7f),
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp)
            )
        }
    }

    availableUpdate?.let { rel ->
        UpdateAvailableDialog(
            release = rel,
            onSuppressNextAutoLock = onSuppressNextAutoLock,
            onDismiss = { availableUpdate = null }
        )
    }

    if (showLanguageDialog) {
        LanguagePickerDialog(
            currentLanguage = settings.language,
            onDismiss = { showLanguageDialog = false },
            onSelect = { selected ->
                onSelectLanguage(selected)
                showLanguageDialog = false
            }
        )
    }

    if (showSetPinDialog) {
        SetPinDialog(
            onDismiss = { showSetPinDialog = false },
            onPinConfirmed = { newPin ->
                onSetPin(newPin)
                showSetPinDialog = false
            }
        )
    }

    if (showDurationDialog) {
        MinDurationDialog(
            currentMinutes = settings.minDurationMinutes,
            onDismiss = { showDurationDialog = false },
            onSelect = { mins ->
                onSelectMinDuration(mins)
                showDurationDialog = false
            }
        )
    }

    if (showInterfaceModeDialog) {
        InterfaceModeDialog(
            currentMode = settings.interfaceMode,
            onDismiss = { showInterfaceModeDialog = false },
            onSelect = { mode ->
                onSelectInterfaceMode(mode)
                showInterfaceModeDialog = false
            }
        )
    }

    if (showFileManagerDialog) {
        val installedManagers = remember { FileManagerHelper.queryInstalledFileManagers(context) }
        FileManagerPickerDialog(
            currentPackage = settings.defaultFileManagerPackage,
            installedManagers = installedManagers,
            onDismiss = { showFileManagerDialog = false },
            onSelect = { pkg, name ->
                onSelectFileManager(pkg, name)
                showFileManagerDialog = false
            }
        )
    }
}

@Composable
private fun LanguagePickerDialog(
    currentLanguage: AppLanguage,
    onDismiss: () -> Unit,
    onSelect: (AppLanguage) -> Unit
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
                .widthIn(max = 380.dp)
                .fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = tr("Язык приложения", "App Language"),
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary
                )
                AppLanguage.entries.forEachIndexed { idx, language ->
                    PlayerOptionRow(
                        title = language.nativeName,
                        subtitle = if (language == AppLanguage.RU) "Русский интерфейс" else "English interface",
                        selected = currentLanguage == language,
                        modifier = if (idx == 0) Modifier.focusRequester(firstFocus) else Modifier,
                        onClick = { onSelect(language) }
                    )
                }
            }
        }
    }
}

@Composable
private fun InterfaceModeDialog(
    currentMode: InterfaceMode,
    onDismiss: () -> Unit,
    onSelect: (InterfaceMode) -> Unit
) {
    val lang = LocalAppLanguage.current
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
                .widthIn(max = 420.dp)
                .fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = tr("Режим интерфейса", "Interface Mode"),
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary
                )
                Text(
                    text = tr(
                        "Полезно для Android TV приставок на AOSP, которые система определяет как планшет",
                        "Useful for AOSP TV boxes that Android detects as tablets"
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
                InterfaceMode.entries.forEachIndexed { idx, mode ->
                    PlayerOptionRow(
                        title = mode.localizedLabel(lang),
                        subtitle = mode.localizedDescription(lang),
                        selected = currentMode == mode,
                        modifier = if (idx == 0) Modifier.focusRequester(firstFocus) else Modifier,
                        onClick = { onSelect(mode) }
                    )
                }
            }
        }
    }
}

@Composable
private fun FileManagerPickerDialog(
    currentPackage: String,
    installedManagers: List<InstalledFileManager>,
    onDismiss: () -> Unit,
    onSelect: (packageName: String, appName: String) -> Unit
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
                .widthIn(max = 420.dp)
                .fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Проводник по умолчанию",
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary
                )
                Text(
                    text = "Выберите проводник (например, CX Проводник), чтобы сохранять скачанные видео в нужную папку или на сетевой диск (SMB/FTP/NAS)",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )

                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    item {
                        val isAsk = currentPackage.isBlank()
                        TvFocusableCard(
                            onClick = { onSelect("", "") },
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(firstFocus),
                            containerColor = if (isAsk) AccentCrimson.copy(alpha = 0.24f) else SurfaceVariantDark,
                            focusedBorderColor = AccentCrimson,
                            cornerRadius = 12.dp,
                            scaleOnFocus = false
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Спрашивать каждый раз", color = TextPrimary, style = MaterialTheme.typography.titleSmall)
                                if (isAsk) {
                                    Icon(Icons.Rounded.Check, contentDescription = null, tint = AccentCrimson, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }

                    if (installedManagers.isEmpty()) {
                        item {
                            Text(
                                text = "Сторонние проводники не найдены. Установите, например, CX Проводник.",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                                modifier = Modifier.padding(vertical = 6.dp)
                            )
                        }
                    } else {
                        items(installedManagers, key = { it.packageName }) { fm ->
                            val isSelected = currentPackage == fm.packageName
                            TvFocusableCard(
                                onClick = { onSelect(fm.packageName, fm.label) },
                                modifier = Modifier.fillMaxWidth(),
                                containerColor = if (isSelected) AccentCrimson.copy(alpha = 0.24f) else SurfaceVariantDark,
                                focusedBorderColor = AccentCrimson,
                                cornerRadius = 12.dp,
                                scaleOnFocus = false
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(fm.label, color = TextPrimary, style = MaterialTheme.typography.titleSmall)
                                        Text(fm.packageName, color = TextSecondary, style = MaterialTheme.typography.labelSmall)
                                    }
                                    if (isSelected) {
                                        Icon(Icons.Rounded.Check, contentDescription = null, tint = AccentCrimson, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MinDurationDialog(
    currentMinutes: Int,
    onDismiss: () -> Unit,
    onSelect: (Int) -> Unit
) {
    val options = listOf(0, 3, 5, 10, 15, 20, 30)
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
                .widthIn(max = 380.dp)
                .fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Text("Минимальная длительность", style = MaterialTheme.typography.titleLarge, color = TextPrimary)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Короткие видео будут автоматически скрыты на всех видео-сайтах",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
                Spacer(Modifier.height(14.dp))

                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(options.size) { idx ->
                        val mins = options[idx]
                        val label = if (mins == 0) "Все видео (без фильтра)" else "От $mins мин"
                        PlayerOptionRow(
                            title = label,
                            subtitle = if (mins == 0) "Показывать все ролики" else "Отсекать короче $mins минут",
                            selected = currentMinutes == mins,
                            modifier = if (idx == 0) Modifier.focusRequester(firstFocus) else Modifier,
                            onClick = { onSelect(mins) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayerOptionRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    TvFocusableCard(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        containerColor = if (selected) AccentCrimson.copy(alpha = 0.24f) else SurfaceVariantDark,
        focusedBorderColor = AccentCrimson,
        cornerRadius = 12.dp,
        scaleOnFocus = false
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                Text(subtitle, style = MaterialTheme.typography.labelMedium, color = TextSecondary)
            }
            if (selected) {
                Icon(Icons.Rounded.Check, contentDescription = null, tint = AccentCrimson, modifier = Modifier.size(20.dp))
            }
        }
    }
}

@Composable
private fun SettingToggleItem(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    TvFocusableCard(
        onClick = { onCheckedChange(!checked) },
        modifier = Modifier.fillMaxWidth(),
        containerColor = SurfaceVariantDark,
        focusedBorderColor = AccentCrimson,
        cornerRadius = 16.dp,
        scaleOnFocus = false
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 12.dp)
            ) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
            }
            Switch(checked = checked, onCheckedChange = onCheckedChange)
        }
    }
}

@Composable
private fun SettingActionItem(
    title: String,
    subtitle: String,
    icon: ImageVector,
    onClick: () -> Unit
) {
    TvFocusableCard(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        containerColor = SurfaceVariantDark,
        focusedBorderColor = AccentCrimson,
        cornerRadius = 16.dp,
        scaleOnFocus = false
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 12.dp)
            ) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
            }
            Icon(icon, contentDescription = null, tint = AccentCrimson)
        }
    }
}

private data class GitHubReleaseInfo(
    val version: String,
    val htmlUrl: String,
    val apkDownloadUrl: String?
)

@Composable
private fun UpdateAvailableDialog(
    release: GitHubReleaseInfo,
    onSuppressNextAutoLock: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val lang = LocalAppLanguage.current
    val scope = rememberCoroutineScope()
    val firstFocus = remember { FocusRequester() }
    var isDownloading by remember { mutableStateOf(false) }
    var downloadProgress by remember { mutableFloatStateOf(0f) }
    var downloadedBytes by remember { mutableLongStateOf(0L) }
    var totalBytes by remember { mutableLongStateOf(-1L) }
    var downloadedApk by remember { mutableStateOf<File?>(null) }
    var needsInstallPermission by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        runCatching { firstFocus.requestFocus() }
    }

    fun triggerInstall(apkFile: File) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            needsInstallPermission = true
            onSuppressNextAutoLock()
            runCatching {
                val permIntent = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${context.packageName}")
                ).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(permIntent)
            }
            return
        }
        needsInstallPermission = false
        onSuppressNextAutoLock()
        runCatching {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(installIntent)
            onDismiss()
        }.onFailure { err ->
            errorMsg = err.message ?: trSync(lang, "Не удалось запустить установку", "Failed to start installer")
        }
    }

    Dialog(onDismissRequest = { if (!isDownloading) onDismiss() }) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = SurfaceDark,
            tonalElevation = 8.dp,
            modifier = Modifier
                .widthIn(max = 420.dp)
                .fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = tr("Доступно обновление", "Update Available"),
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary
                )
                Text(
                    text = tr(
                        "Вышла новая версия Kora ${release.version} (установлена ${BuildConfig.VERSION_NAME}).",
                        "A new version Kora ${release.version} is available (installed: ${BuildConfig.VERSION_NAME})."
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )

                if (isDownloading) {
                    val pct = (downloadProgress * 100f).toInt().coerceIn(0, 100)
                    val sizeLine = if (totalBytes > 0L) {
                        "${formatCacheSize(downloadedBytes)} / ${formatCacheSize(totalBytes)} ($pct%)"
                    } else {
                        formatCacheSize(downloadedBytes)
                    }
                    Text(
                        text = tr("Загрузка обновления: $sizeLine", "Downloading update: $sizeLine"),
                        style = MaterialTheme.typography.labelMedium,
                        color = AccentCrimson
                    )
                    if (totalBytes > 0L) {
                        LinearProgressIndicator(
                            progress = { downloadProgress.coerceIn(0f, 1f) },
                            color = AccentCrimson,
                            trackColor = SurfaceVariantDark,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                        )
                    } else {
                        LinearProgressIndicator(
                            color = AccentCrimson,
                            trackColor = SurfaceVariantDark,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                        )
                    }
                } else if (needsInstallPermission) {
                    Text(
                        text = tr(
                            "Разрешите установку приложений из Kora в открывшихся настройках, затем нажмите «Установить».",
                            "Allow installing apps from Kora in Settings, then tap Install."
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = AccentCrimson
                    )
                } else if (errorMsg != null) {
                    Text(
                        text = errorMsg!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = AccentCrimson
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TvFocusableCard(
                        onClick = { if (!isDownloading) onDismiss() },
                        modifier = Modifier.weight(1f),
                        containerColor = SurfaceVariantDark,
                        focusedBorderColor = AccentCrimson,
                        cornerRadius = 12.dp,
                        scaleOnFocus = false
                    ) {
                        Text(
                            text = tr("Позже", "Later"),
                            style = MaterialTheme.typography.labelLarge,
                            color = TextPrimary,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 12.dp)
                        )
                    }
                    TvFocusableCard(
                        onClick = {
                            if (isDownloading) return@TvFocusableCard
                            val readyApk = downloadedApk
                            if (readyApk != null && readyApk.exists()) {
                                triggerInstall(readyApk)
                                return@TvFocusableCard
                            }
                            val apkUrl = release.apkDownloadUrl
                            if (apkUrl.isNullOrBlank()) {
                                onSuppressNextAutoLock()
                                runCatching {
                                    context.startActivity(
                                        Intent(Intent.ACTION_VIEW, Uri.parse(release.htmlUrl)).apply {
                                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        }
                                    )
                                }
                                onDismiss()
                                return@TvFocusableCard
                            }
                            isDownloading = true
                            errorMsg = null
                            downloadProgress = 0f
                            downloadedBytes = 0L
                            totalBytes = -1L
                            scope.launch {
                                val file = downloadUpdateApk(
                                    context = context,
                                    url = apkUrl,
                                    version = release.version,
                                    onProgress = { dl, total ->
                                        downloadedBytes = dl
                                        totalBytes = total
                                        if (total > 0L) {
                                            downloadProgress = (dl.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                                        }
                                    }
                                )
                                isDownloading = false
                                if (file != null && file.exists()) {
                                    downloadedApk = file
                                    triggerInstall(file)
                                } else {
                                    errorMsg = trSync(
                                        lang,
                                        "Не удалось скачать обновление. Попробуйте ещё раз.",
                                        "Failed to download update. Please try again."
                                    )
                                }
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .focusRequester(firstFocus),
                        containerColor = AccentCrimson,
                        focusedBorderColor = Color.White,
                        cornerRadius = 12.dp,
                        scaleOnFocus = false
                    ) {
                        Text(
                            text = when {
                                isDownloading -> tr("Загрузка...", "Downloading...")
                                downloadedApk != null -> tr("Установить", "Install")
                                else -> tr("Обновить", "Update")
                            },
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 12.dp)
                        )
                    }
                }
            }
        }
    }
}

private suspend fun downloadUpdateApk(
    context: Context,
    url: String,
    version: String,
    onProgress: (Long, Long) -> Unit
): File? = withContext(Dispatchers.IO) {
    runCatching {
        val updatesDir = File(context.cacheDir, "updates").apply { if (!exists()) mkdirs() }
        // Clean older cached update APKs first
        updatesDir.listFiles()?.forEach { runCatching { it.delete() } }
        val safeVer = version.replace(Regex("[^0-9A-Za-z._-]"), "_")
        val outFile = File(updatesDir, "Kora-$safeVer.apk")

        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "Kora/${BuildConfig.VERSION_NAME}")
            .build()
        HttpClient.client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@runCatching null
            val body = resp.body ?: return@runCatching null
            val total = body.contentLength()
            var downloaded = 0L
            val buf = ByteArray(32 * 1024)
            body.byteStream().use { input ->
                FileOutputStream(outFile).use { output ->
                    var lastReport = 0L
                    while (true) {
                        val read = input.read(buf)
                        if (read <= 0) break
                        output.write(buf, 0, read)
                        downloaded += read
                        val now = System.currentTimeMillis()
                        if (now - lastReport >= 120L) {
                            lastReport = now
                            withContext(Dispatchers.Main) { onProgress(downloaded, total) }
                        }
                    }
                    output.flush()
                }
            }
            withContext(Dispatchers.Main) { onProgress(downloaded, total) }
            if (outFile.exists() && outFile.length() > 100_000L) outFile else null
        }
    }.getOrNull()
}

private suspend fun checkLatestGitHubRelease(): GitHubReleaseInfo? = withContext(Dispatchers.IO) {
    runCatching {
        val raw = HttpClient.fetchString(
            url = "https://api.github.com/repos/mlab-art/Kora/releases/latest",
            headers = mapOf(
                "Accept" to "application/vnd.github+json",
                "User-Agent" to "Kora/${BuildConfig.VERSION_NAME}"
            )
        )
        val json = JSONObject(raw)
        val tag = json.optString("tag_name").trim().removePrefix("v").removePrefix("V")
        val htmlUrl = json.optString("html_url").ifBlank { "https://github.com/mlab-art/Kora/releases/latest" }
        if (tag.isBlank()) return@runCatching null

        var apkUrl: String? = null
        val assets = json.optJSONArray("assets")
        if (assets != null) {
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val name = asset.optString("name")
                val dl = asset.optString("browser_download_url")
                if (name.endsWith(".apk", ignoreCase = true) && dl.startsWith("http")) {
                    apkUrl = dl
                    break
                }
            }
        }
        GitHubReleaseInfo(version = tag, htmlUrl = htmlUrl, apkDownloadUrl = apkUrl)
    }.getOrNull()
}

private fun isNewerVersion(remote: String, local: String): Boolean {
    val rParts = remote.split('.').map { it.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
    val lParts = local.split('.').map { it.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
    val maxLen = maxOf(rParts.size, lParts.size)
    for (i in 0 until maxLen) {
        val rv = rParts.getOrElse(i) { 0 }
        val lv = lParts.getOrElse(i) { 0 }
        if (rv != lv) return rv > lv
    }
    return false
}

private fun computeDirSize(dir: File?): Long {
    if (dir == null || !dir.exists()) return 0L
    var total = 0L
    dir.walkTopDown().forEach { file ->
        if (file.isFile) total += file.length()
    }
    return total
}

@OptIn(ExperimentalCoilApi::class)
private suspend fun clearPreviewCache(context: Context) = withContext(Dispatchers.IO) {
    runCatching {
        val loader = Coil.imageLoader(context)
        loader.memoryCache?.clear()
        loader.diskCache?.clear()
    }
    runCatching {
        context.cacheDir?.listFiles()?.forEach { child ->
            child.deleteRecursively()
        }
    }
}

private fun formatCacheSize(bytes: Long): String {
    if (bytes <= 0L) return "0 MB"
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb < 0.1) {
        val kb = (bytes / 1024.0).coerceAtLeast(1.0)
        String.format(Locale.US, "%.0f KB", kb)
    } else {
        String.format(Locale.US, "%.1f MB", mb)
    }
}
