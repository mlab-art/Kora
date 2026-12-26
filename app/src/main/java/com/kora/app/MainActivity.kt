package com.kora.app

import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Display
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.fragment.app.FragmentActivity
import com.kora.app.core.i18n.AppLanguage
import com.kora.app.core.i18n.LocalAppLanguage
import com.kora.app.core.security.BiometricHelper
import com.kora.app.core.theme.BackgroundDark
import com.kora.app.core.theme.KoraTheme
import com.kora.app.core.ui.SourceFaviconPreloader
import com.kora.app.data.provider.BuiltInSources
import com.kora.app.data.settings.AppSettings
import com.kora.app.ui.navigation.KoraRoot
import com.kora.app.ui.screens.lock.AppLockScreen

class MainActivity : FragmentActivity() {

    private var unlockedSession by mutableStateOf(false)
    private var hasUnlockedOnce by mutableStateOf(false)
    private var isActivityResumed by mutableStateOf(false)
    private var skipNextBackgroundLock = false
    private var latestSettings: AppSettings = AppSettings()
    private var privacyShieldView: View? = null
    private var displayManager: DisplayManager? = null
    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = refreshSecureFlag()
        override fun onDisplayRemoved(displayId: Int) = refreshSecureFlag()
        override fun onDisplayChanged(displayId: Int) = refreshSecureFlag()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        displayManager = getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
        displayManager?.registerDisplayListener(displayListener, Handler(Looper.getMainLooper()))
        // Default to FLAG_SECURE until persisted settings are loaded, unless Miracast/Smart View is already active
        refreshSecureFlag(forceSecure = true)

        // Preload all source favicons into Coil RAM + Disk cache while user unlocks PIN screen
        SourceFaviconPreloader.prefetchAll(this, BuiltInSources.all)

        val app = application as KoraApp
        val settingsRepo = app.settingsRepository
        val biometricAvailable = BiometricHelper.isBiometricAvailable(this)

        setContent {
            val settingsNullable by app.settingsState.collectAsState()

            LaunchedEffect(settingsNullable) {
                if (settingsNullable != null) {
                    latestSettings = settingsNullable!!
                    refreshSecureFlag()
                    if (settingsNullable!!.customSources.isNotEmpty()) {
                        SourceFaviconPreloader.prefetchAll(this@MainActivity, settingsNullable!!.customSources)
                    }
                }
            }

            CompositionLocalProvider(
                LocalAppLanguage provides (settingsNullable?.language ?: AppLanguage.RU)
            ) {
            KoraTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = BackgroundDark) {
                    val settings = settingsNullable
                    if (settings == null) {
                        // Hold a clean dark shield while DataStore loads — never flash content
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(BackgroundDark)
                        )
                    } else {
                        val requiresLock = settings.lockEnabled && settings.hasPin
                        val isCurrentlyLocked = requiresLock && !unlockedSession
                        LaunchedEffect(requiresLock) {
                            if (!requiresLock) {
                                hasUnlockedOnce = true
                            }
                        }
                        // Hide the native privacy shield only AFTER Compose has rendered
                        // the lock screen (or unlocked content) to the surface — 0 frames leaked!
                        LaunchedEffect(isCurrentlyLocked) {
                            withFrameNanos { }
                            withFrameNanos { }
                            privacyShieldView?.visibility = View.GONE
                        }
                        Box(modifier = Modifier.fillMaxSize()) {
                            if (hasUnlockedOnce || !requiresLock) {
                                KoraRoot(
                                    settings = settings,
                                    settingsRepository = settingsRepo,
                                    biometricAvailable = biometricAvailable,
                                    onLockNow = {
                                        if (settings.lockEnabled && settings.hasPin) {
                                            unlockedSession = false
                                        }
                                    },
                                    onSuppressNextAutoLock = {
                                        skipNextBackgroundLock = true
                                    }
                                )
                            }
                            if (isCurrentlyLocked) {
                                AppLockScreen(
                                    canUseBiometric = biometricAvailable && settings.biometricEnabled,
                                    autoTriggerBiometric = isActivityResumed,
                                    onVerifyPin = { pin -> settingsRepo.verifyPin(pin, settings.pinHash) },
                                    onUnlocked = {
                                        hasUnlockedOnce = true
                                        unlockedSession = true
                                    },
                                    onRequestBiometric = {
                                        val isEn = settings.language == AppLanguage.EN
                                        BiometricHelper.authenticate(
                                            activity = this@MainActivity,
                                            title = if (isEn) "Unlock Kora" else "Вход в Kora",
                                            subtitle = if (isEn) "Confirm your identity with biometrics" else "Подтвердите личность с помощью биометрии",
                                            negativeText = if (isEn) "Use PIN" else "Ввести PIN",
                                            onSuccess = {
                                                hasUnlockedOnce = true
                                                unlockedSession = true
                                            }
                                        )
                                    }
                                )
                            }
                        }
                    }
                }
            }
            }
        }

        // Native opaque shield layered above ComposeView so minimizing / resuming
        // NEVER flashes a single stale frame of video or catalog before AppLockScreen renders.
        val shield = View(this).apply {
            setBackgroundColor(BackgroundDark.toArgb())
            visibility = View.GONE
            isClickable = true
            isFocusable = true
        }
        (findViewById<ViewGroup>(android.R.id.content))?.addView(
            shield,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        privacyShieldView = shield
    }

    private fun shouldAutoLockOnBackground(): Boolean {
        return !isChangingConfigurations &&
            latestSettings.lockEnabled &&
            latestSettings.hasPin &&
            latestSettings.lockOnBackground
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        isActivityResumed = false
        if (!skipNextBackgroundLock && shouldAutoLockOnBackground()) {
            // Engage lock & native shield BEFORE the activity pauses/freezes its surface
            unlockedSession = false
            privacyShieldView?.apply {
                visibility = View.VISIBLE
                bringToFront()
            }
        }
    }

    override fun onPause() {
        isActivityResumed = false
        super.onPause()
    }

    override fun onStop() {
        super.onStop()
        isActivityResumed = false
        if (skipNextBackgroundLock) {
            skipNextBackgroundLock = false
            return
        }
        if (shouldAutoLockOnBackground()) {
            unlockedSession = false
            privacyShieldView?.apply {
                visibility = View.VISIBLE
                bringToFront()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        isActivityResumed = true
        val requiresLock = latestSettings.lockEnabled && latestSettings.hasPin
        if (!requiresLock || unlockedSession) {
            privacyShieldView?.visibility = View.GONE
        } else if (privacyShieldView?.visibility == View.VISIBLE) {
            // Ensure shield stays on top until Compose commits AppLockScreen frames
            privacyShieldView?.bringToFront()
            privacyShieldView?.postDelayed({
                privacyShieldView?.visibility = View.GONE
            }, 120L)
        }
    }

    override fun onDestroy() {
        displayManager?.unregisterDisplayListener(displayListener)
        super.onDestroy()
    }

    private fun hasActiveExternalDisplay(): Boolean {
        val dm = displayManager ?: return false
        return dm.displays.any { d ->
            d.displayId != Display.DEFAULT_DISPLAY &&
                d.state != Display.STATE_OFF &&
                (d.flags and Display.FLAG_PRESENTATION) != 0
        }
    }

    private fun refreshSecureFlag(forceSecure: Boolean = false) {
        val wantSecure = if (forceSecure) true else latestSettings.secureScreen
        // Automatically suspend FLAG_SECURE while Miracast / Smart View / HDMI external display is active
        // so screen mirroring never shows a black screen, then restore it the instant mirroring ends.
        val effectiveSecure = wantSecure && !hasActiveExternalDisplay()
        applySecureFlag(effectiveSecure)
    }

    private fun applySecureFlag(enabled: Boolean) {
        if (enabled) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }
}
