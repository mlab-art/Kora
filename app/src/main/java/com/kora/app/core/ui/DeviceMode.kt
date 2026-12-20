package com.kora.app.core.ui

import android.app.UiModeManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import com.kora.app.core.i18n.AppLanguage

enum class InterfaceMode(
    val label: String,
    val labelEn: String,
    val description: String,
    val descriptionEn: String
) {
    AUTO(
        "Авто",
        "Auto",
        "Определять автоматически (ТВ / телефон / планшет)",
        "Detect automatically (TV / phone / tablet)"
    ),
    TV(
        "Android TV (пульт)",
        "Android TV (Remote)",
        "Для ТВ-приставок, в том числе на AOSP без Leanback",
        "For TV boxes, including AOSP boxes without Leanback"
    ),
    MOBILE(
        "Телефон / Планшет",
        "Phone / Tablet",
        "Сенсорное управление и мобильный плеер",
        "Touch controls and mobile player layout"
    );

    fun localizedLabel(lang: AppLanguage): String = if (lang == AppLanguage.EN) labelEn else label
    fun localizedDescription(lang: AppLanguage): String = if (lang == AppLanguage.EN) descriptionEn else description
}

val LocalInterfaceMode = compositionLocalOf { InterfaceMode.AUTO }

@Suppress("DEPRECATION")
fun Context.isAndroidTv(): Boolean {
    val uiModeManager = getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
    val isTvMode = uiModeManager?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION
    val hasLeanback = packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
    val hasTelevision = packageManager.hasSystemFeature(PackageManager.FEATURE_TELEVISION)
    val noTouchscreen = !packageManager.hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN)
    val dpadNoTouch = resources.configuration.navigation == Configuration.NAVIGATION_DPAD &&
        resources.configuration.touchscreen == Configuration.TOUCHSCREEN_NOTOUCH
    return isTvMode || hasLeanback || hasTelevision || noTouchscreen || dpadNoTouch
}

@Composable
fun rememberIsAndroidTv(): Boolean {
    val context = LocalContext.current
    val overrideMode = LocalInterfaceMode.current
    return remember(context, overrideMode) {
        when (overrideMode) {
            InterfaceMode.TV -> true
            InterfaceMode.MOBILE -> false
            InterfaceMode.AUTO -> context.isAndroidTv()
        }
    }
}

@Composable
fun rememberIsTvOrWide(): Boolean {
    val context = LocalContext.current
    val config = LocalConfiguration.current
    val overrideMode = LocalInterfaceMode.current
    return remember(context, config.screenWidthDp, overrideMode) {
        when (overrideMode) {
            InterfaceMode.TV -> true
            InterfaceMode.MOBILE -> false
            InterfaceMode.AUTO -> context.isAndroidTv() || config.screenWidthDp >= 720
        }
    }
}

@Composable
fun rememberAdaptiveColumns(
    isTv: Boolean,
    phonePreferredColumns: Int = 2,
    tvColumns: Int = 4
): Int {
    val widthDp = LocalConfiguration.current.screenWidthDp
    return remember(isTv, widthDp, phonePreferredColumns, tvColumns) {
        when {
            isTv -> tvColumns
            widthDp >= 900 -> 4
            widthDp >= 600 -> 3
            else -> phonePreferredColumns.coerceIn(2, 3)
        }
    }
}
