package com.kora.app.core.theme

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

// =====================================================================
// Kora Unified Palette — "Midnight Graphite & Coral Glass"
// =====================================================================
val BackgroundDark = Color(0xFF0D0E12)        // Deep obsidian-graphite canvas
val SurfaceDark = Color(0xFF15161D)           // Smoked graphite surface (rails, sheets, dialogs)
val SurfaceVariantDark = Color(0xFF1E202A)    // Elevated graphite card / pill surface

val AccentCrimson = Color(0xFFFF2D55)         // Signature Coral-Rose accent
val AccentCoralSoft = Color(0x33FF2D55)       // Soft Coral-Rose tint for active states
val AccentAmber = Color(0xFFFFB340)           // Warm Gold (favorites star)
val AccentCyan = Color(0xFFFF2D55)            // Unified to Coral-Rose for visual consistency

val TextPrimary = Color(0xFFF4F5F8)           // Crisp off-white
val TextSecondary = Color(0xFF9497A6)         // Neutral cool-graphite secondary text
val FocusBorder = Color(0xFFFFFFFF)
val LiveBadgeRed = Color(0xFFFF2D55)

// Unified Smoked Liquid Glass tokens (no washed-out light gray!)
val GlassOverlayBg = Color(0xFF15161D).copy(alpha = 0.84f)
val GlassSubtleBorder = Color.White.copy(alpha = 0.09f)

val GlassSheenBrush = Brush.verticalGradient(
    listOf(
        Color.White.copy(alpha = 0.08f),
        Color.White.copy(alpha = 0.015f)
    )
)

val GlassRimBrush = Brush.verticalGradient(
    listOf(
        Color.White.copy(alpha = 0.26f),
        Color.White.copy(alpha = 0.06f)
    )
)
