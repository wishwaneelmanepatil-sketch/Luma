package com.victustune.player.data.model

import androidx.compose.runtime.Immutable

@Immutable
enum class LiquidGlassMode(
    val label: String,
    val description: String
) {
    CLEAR(
        label = "Liquid Glass (Clear)",
        description = "Vibrancy, crystal-clear light blur & curved lens refraction (API 33+)"
    ),
    PERFORMANCE(
        label = "Performance Glass",
        description = "Lighter Haze clear blur without lens refraction pass"
    ),
    REDUCE_BLUR(
        label = "Reduce Blur (Solid)",
        description = "Clean matte dark translucent surface with hairline specular rim"
    )
}

@Immutable
enum class GlassRefractionIntensity(
    val label: String,
    val blurScale: Float,
    val refractionScale: Float
) {
    SUBTLE("Subtle", blurScale = 0.78f, refractionScale = 0.65f),
    BALANCED("Balanced", blurScale = 1.0f, refractionScale = 1.0f),
    VIVID("Vivid", blurScale = 1.15f, refractionScale = 1.32f)
}

@Immutable
enum class FluidMotionSpeed(
    val label: String,
    val multiplier: Float
) {
    CALM("Calm", 0.55f),
    NORMAL("Normal", 1.0f),
    DYNAMIC("Dynamic", 1.55f)
}

@Immutable
enum class LyricsFontSizePreset(
    val label: String,
    val activeSp: Float,
    val plainSp: Float,
    val lineHeightSp: Float
) {
    COMPACT("Compact", activeSp = 22f, plainSp = 21f, lineHeightSp = 29f),
    DEFAULT("Default", activeSp = 27f, plainSp = 26f, lineHeightSp = 35f),
    LARGE("Large", activeSp = 32f, plainSp = 30f, lineHeightSp = 41f)
}

@Immutable
enum class LyricsAlignmentOption(val label: String) {
    LEFT("Left"),
    CENTER("Center")
}

@Immutable
enum class WidgetTransparencyMode(
    val label: String,
    val description: String
) {
    ULTRA_CLEAR(
        label = "Ultra Clear",
        description = "18% dark glass letting your wallpaper shine through"
    ),
    BALANCED(
        label = "Balanced",
        description = "34% dark glass for bright or busy wallpapers"
    ),
    POSTER_GLOW(
        label = "Poster Glow",
        description = "Subtle translucent album art glow behind clear glass"
    )
}

@Immutable
data class AccentSwatch(
    val name: String,
    val argb: Long
)

object FallbackAccentSwatches {
    val presets: List<AccentSwatch> = listOf(
        AccentSwatch("Electric Purple", 0xFF7C3AEDL),
        AccentSwatch("Vivid Cyan", 0xFF06B6D4L),
        AccentSwatch("Neon Pink", 0xFFEC4899L),
        AccentSwatch("Cobalt Blue", 0xFF3B82F6L),
        AccentSwatch("Emerald", 0xFF10B981L),
        AccentSwatch("Amber Gold", 0xFFF59E0BL),
        AccentSwatch("Crimson", 0xFFEF4444L)
    )
}

@Immutable
data class AppearancePreferences(
    val liquidGlassMode: LiquidGlassMode = LiquidGlassMode.CLEAR,
    val glassIntensity: GlassRefractionIntensity = GlassRefractionIntensity.BALANCED,
    val dynamicAlbumColors: Boolean = true,
    val fallbackAccentArgb: Long = 0xFF7C3AEDL,
    val fluidBackgroundEnabled: Boolean = true,
    val fluidMotionSpeed: FluidMotionSpeed = FluidMotionSpeed.NORMAL,
    val showDockLabels: Boolean = true,
    val compactMiniPlayer: Boolean = false,
    val hapticFeedbackEnabled: Boolean = true,
    val lyricsDepthBlurEnabled: Boolean = true,
    val lyricsFontSize: LyricsFontSizePreset = LyricsFontSizePreset.DEFAULT,
    val lyricsAlignment: LyricsAlignmentOption = LyricsAlignmentOption.LEFT,
    val widgetTransparencyMode: WidgetTransparencyMode = WidgetTransparencyMode.ULTRA_CLEAR,
    val widgetShowLyrics: Boolean = true
)
