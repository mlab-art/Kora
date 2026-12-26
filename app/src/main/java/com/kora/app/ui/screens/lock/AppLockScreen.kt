package com.kora.app.ui.screens.lock

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.kora.app.core.i18n.LocalAppLanguage
import com.kora.app.core.i18n.tr
import com.kora.app.core.i18n.trSync
import com.kora.app.core.theme.AccentCrimson
import com.kora.app.core.theme.BackgroundDark
import com.kora.app.core.theme.SurfaceDark
import com.kora.app.core.theme.SurfaceVariantDark
import com.kora.app.core.theme.TextPrimary
import com.kora.app.core.theme.TextSecondary
import com.kora.app.core.ui.TvFocusableCard

private const val PIN_LENGTH = 4

@Composable
fun AppLockScreen(
    canUseBiometric: Boolean,
    autoTriggerBiometric: Boolean = true,
    onVerifyPin: (String) -> Boolean,
    onUnlocked: () -> Unit,
    onRequestBiometric: () -> Unit
) {
    val lang = LocalAppLanguage.current
    var enteredPin by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(canUseBiometric, autoTriggerBiometric) {
        if (canUseBiometric && autoTriggerBiometric) {
            onRequestBiometric()
        }
    }

    // Consume Back while locked so underlying KoraRoot / VideoPlayerScreen never receive it
    BackHandler(enabled = true) { }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(BackgroundDark)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { }
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        PinPadContent(
            title = tr("Kora заблокирована", "Kora Locked"),
            subtitle = errorMessage ?: tr("Введите 4-значный PIN-код", "Enter 4-digit PIN"),
            isError = errorMessage != null,
            pinLength = enteredPin.length,
            showBiometricKey = canUseBiometric,
            cancelLabel = null,
            onDigit = { digit ->
                errorMessage = null
                if (enteredPin.length < PIN_LENGTH) {
                    val next = enteredPin + digit
                    enteredPin = next
                    if (next.length == PIN_LENGTH) {
                        if (onVerifyPin(next)) {
                            onUnlocked()
                        } else {
                            errorMessage = trSync(lang, "Неверный PIN-код. Попробуйте ещё раз", "Wrong PIN. Please try again")
                            enteredPin = ""
                        }
                    }
                }
            },
            onBackspace = {
                errorMessage = null
                if (enteredPin.isNotEmpty()) {
                    enteredPin = enteredPin.dropLast(1)
                }
            },
            onBiometricOrCancel = onRequestBiometric
        )
    }
}

@Composable
fun SetPinDialog(
    onDismiss: () -> Unit,
    onPinConfirmed: (String) -> Unit
) {
    var firstPin by remember { mutableStateOf<String?>(null) }
    var currentPin by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val title = if (firstPin == null) "Задайте PIN-код" else "Повторите PIN-код"
    val subtitle = errorMessage ?: if (firstPin == null) {
        "Введите 4 цифры для защиты входа"
    } else {
        "Введите те же 4 цифры для подтверждения"
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = SurfaceDark,
            tonalElevation = 8.dp,
            modifier = Modifier
                .padding(20.dp)
                .widthIn(max = 380.dp)
                .fillMaxWidth()
        ) {
            Box(modifier = Modifier.padding(22.dp)) {
                PinPadContent(
                    title = title,
                    subtitle = subtitle,
                    isError = errorMessage != null,
                    pinLength = currentPin.length,
                    showBiometricKey = false,
                    cancelLabel = "Отмена",
                    onDigit = { digit ->
                        errorMessage = null
                        if (currentPin.length < PIN_LENGTH) {
                            val next = currentPin + digit
                            currentPin = next
                            if (next.length == PIN_LENGTH) {
                                val saved = firstPin
                                if (saved == null) {
                                    firstPin = next
                                    currentPin = ""
                                } else if (saved == next) {
                                    onPinConfirmed(next)
                                } else {
                                    errorMessage = "PIN-коды не совпали. Попробуйте заново"
                                    firstPin = null
                                    currentPin = ""
                                }
                            }
                        }
                    },
                    onBackspace = {
                        errorMessage = null
                        if (currentPin.isNotEmpty()) {
                            currentPin = currentPin.dropLast(1)
                        }
                    },
                    onBiometricOrCancel = onDismiss
                )
            }
        }
    }
}

@Composable
private fun PinPadContent(
    title: String,
    subtitle: String,
    isError: Boolean,
    pinLength: Int,
    showBiometricKey: Boolean,
    cancelLabel: String?,
    onDigit: (String) -> Unit,
    onBackspace: () -> Unit,
    onBiometricOrCancel: () -> Unit
) {
    val firstDigitFocus = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        runCatching { firstDigitFocus.requestFocus() }
    }

    Column(
        modifier = Modifier
            .widthIn(max = 340.dp)
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown) {
                    val digit = when (event.key) {
                        Key.Zero, Key.NumPad0 -> "0"
                        Key.One, Key.NumPad1 -> "1"
                        Key.Two, Key.NumPad2 -> "2"
                        Key.Three, Key.NumPad3 -> "3"
                        Key.Four, Key.NumPad4 -> "4"
                        Key.Five, Key.NumPad5 -> "5"
                        Key.Six, Key.NumPad6 -> "6"
                        Key.Seven, Key.NumPad7 -> "7"
                        Key.Eight, Key.NumPad8 -> "8"
                        Key.Nine, Key.NumPad9 -> "9"
                        else -> null
                    }
                    when {
                        digit != null -> {
                            onDigit(digit)
                            true
                        }
                        event.key == Key.Backspace || event.key == Key.Delete -> {
                            onBackspace()
                            true
                        }
                        else -> false
                    }
                } else {
                    false
                }
            },
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(52.dp)
                .clip(CircleShape)
                .background(AccentCrimson.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Lock,
                contentDescription = null,
                tint = AccentCrimson,
                modifier = Modifier.size(26.dp)
            )
        }

        Spacer(Modifier.height(12.dp))

        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = TextPrimary,
            textAlign = TextAlign.Center
        )

        Spacer(Modifier.height(4.dp))

        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = if (isError) AccentCrimson else TextSecondary,
            textAlign = TextAlign.Center
        )

        Spacer(Modifier.height(18.dp))

        Row(
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            repeat(PIN_LENGTH) { index ->
                val filled = index < pinLength
                Box(
                    modifier = Modifier
                        .size(16.dp)
                        .clip(CircleShape)
                        .background(
                            if (filled) AccentCrimson else Color.White.copy(alpha = 0.18f)
                        )
                )
            }
        }

        Spacer(Modifier.height(22.dp))

        val rows = listOf(
            listOf("1", "2", "3"),
            listOf("4", "5", "6"),
            listOf("7", "8", "9")
        )

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            rows.forEachIndexed { rowIndex, digits ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    digits.forEachIndexed { colIndex, digit ->
                        val mod = if (rowIndex == 0 && colIndex == 0) {
                            Modifier
                                .weight(1f)
                                .height(58.dp)
                                .focusRequester(firstDigitFocus)
                        } else {
                            Modifier
                                .weight(1f)
                                .height(58.dp)
                        }
                        TvFocusableCard(
                            onClick = { onDigit(digit) },
                            modifier = mod,
                            containerColor = SurfaceVariantDark,
                            focusedBorderColor = AccentCrimson,
                            cornerRadius = 16.dp
                        ) {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = digit,
                                    fontSize = 22.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = TextPrimary
                                )
                            }
                        }
                    }
                }
            }

            // Bottom row: [Biometric / Cancel / Empty] [0] [Backspace]
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (showBiometricKey) {
                    TvFocusableCard(
                        onClick = onBiometricOrCancel,
                        modifier = Modifier
                            .weight(1f)
                            .height(58.dp),
                        containerColor = AccentCrimson.copy(alpha = 0.18f),
                        focusedBorderColor = AccentCrimson,
                        cornerRadius = 16.dp
                    ) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Fingerprint,
                                contentDescription = "Биометрия",
                                tint = AccentCrimson,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }
                } else if (cancelLabel != null) {
                    TvFocusableCard(
                        onClick = onBiometricOrCancel,
                        modifier = Modifier
                            .weight(1f)
                            .height(58.dp),
                        containerColor = Color.White.copy(alpha = 0.06f),
                        focusedBorderColor = Color.White,
                        cornerRadius = 16.dp
                    ) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = cancelLabel,
                                style = MaterialTheme.typography.labelMedium,
                                color = TextSecondary
                            )
                        }
                    }
                } else {
                    Spacer(Modifier.weight(1f))
                }

                TvFocusableCard(
                    onClick = { onDigit("0") },
                    modifier = Modifier
                        .weight(1f)
                        .height(58.dp),
                    containerColor = SurfaceVariantDark,
                    focusedBorderColor = AccentCrimson,
                    cornerRadius = 16.dp
                ) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "0",
                            fontSize = 22.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TextPrimary
                        )
                    }
                }

                TvFocusableCard(
                    onClick = onBackspace,
                    modifier = Modifier
                        .weight(1f)
                        .height(58.dp),
                    containerColor = Color.White.copy(alpha = 0.06f),
                    focusedBorderColor = Color.White,
                    cornerRadius = 16.dp
                ) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Backspace,
                            contentDescription = "Стереть",
                            tint = TextPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
        }
    }
}
