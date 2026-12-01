package com.victustune.player.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LiquidGlassConfigTest {

    @Test
    fun `glass refraction intensity scales monotonically from subtle to vivid`() {
        assertTrue(GlassRefractionIntensity.SUBTLE.blurScale < GlassRefractionIntensity.BALANCED.blurScale)
        assertTrue(GlassRefractionIntensity.BALANCED.blurScale < GlassRefractionIntensity.VIVID.blurScale)
        assertTrue(GlassRefractionIntensity.SUBTLE.refractionScale < GlassRefractionIntensity.BALANCED.refractionScale)
        assertTrue(GlassRefractionIntensity.BALANCED.refractionScale < GlassRefractionIntensity.VIVID.refractionScale)
    }

    @Test
    fun `fluid motion speed and lyrics font size presets have sane ordered values`() {
        assertTrue(FluidMotionSpeed.CALM.multiplier < FluidMotionSpeed.NORMAL.multiplier)
        assertTrue(FluidMotionSpeed.NORMAL.multiplier < FluidMotionSpeed.DYNAMIC.multiplier)

        assertTrue(LyricsFontSizePreset.COMPACT.activeSp < LyricsFontSizePreset.DEFAULT.activeSp)
        assertTrue(LyricsFontSizePreset.DEFAULT.activeSp < LyricsFontSizePreset.LARGE.activeSp)
        assertTrue(LyricsFontSizePreset.COMPACT.lineHeightSp < LyricsFontSizePreset.DEFAULT.lineHeightSp)
        assertTrue(LyricsFontSizePreset.DEFAULT.lineHeightSp < LyricsFontSizePreset.LARGE.lineHeightSp)
    }

    @Test
    fun `appearance preferences default to crystal clear dynamic configuration`() {
        val defaults = AppearancePreferences()
        assertEquals(LiquidGlassMode.CLEAR, defaults.liquidGlassMode)
        assertEquals(GlassRefractionIntensity.BALANCED, defaults.glassIntensity)
        assertTrue(defaults.dynamicAlbumColors)
        assertTrue(defaults.fluidBackgroundEnabled)
        assertTrue(defaults.showDockLabels)
        assertTrue(defaults.hapticFeedbackEnabled)
        assertTrue(defaults.lyricsDepthBlurEnabled)
        assertEquals(LyricsAlignmentOption.LEFT, defaults.lyricsAlignment)
        assertTrue(FallbackAccentSwatches.presets.any { it.argb == defaults.fallbackAccentArgb })
    }
}
