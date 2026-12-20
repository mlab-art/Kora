package com.kora.app.core.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kora.app.core.theme.FocusBorder
import com.kora.app.core.theme.SurfaceVariantDark

/**
 * Unified card that provides crisp D-Pad focus feedback (scale + glowing border) on Android TV
 * while keeping smooth touch ripple on phones and tablets.
 */
@Composable
fun TvFocusableCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = SurfaceVariantDark,
    focusedBorderColor: Color = FocusBorder,
    unfocusedBorderColor: Color = Color.White.copy(alpha = 0.08f),
    cornerRadius: Dp = 18.dp,
    scaleOnFocus: Boolean = true,
    content: @Composable BoxScope.(isFocused: Boolean) -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isFocused && scaleOnFocus) 1.045f else 1f,
        label = "tvCardScale"
    )

    Surface(
        onClick = onClick,
        modifier = modifier
            .scale(scale)
            .focusable(interactionSource = interactionSource),
        shape = RoundedCornerShape(cornerRadius),
        color = containerColor,
        border = BorderStroke(
            width = if (isFocused) 2.5.dp else 1.dp,
            color = if (isFocused) focusedBorderColor else unfocusedBorderColor
        ),
        shadowElevation = if (isFocused) 12.dp else 2.dp,
        interactionSource = interactionSource
    ) {
        Box {
            content(isFocused)
        }
    }
}
