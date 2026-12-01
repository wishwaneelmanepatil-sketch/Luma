package com.victustune.player.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FluidArtworkProcessingTest {

    @Test
    fun applyStackBlurPreservesSolidColorAndForcesOpaqueAlpha() {
        val w = 24
        val h = 24
        val solidColor = (0x80 shl 24) or (0x4A shl 16) or (0x90 shl 8) or 0xE2
        val pixels = IntArray(w * h) { solidColor }

        applyStackBlur(pixels, w, h, radius = 6)

        val expected = (0xFF shl 24) or (0x4A shl 16) or (0x90 shl 8) or 0xE2
        for (p in pixels) {
            assertEquals(expected, p)
        }
    }

    @Test
    fun applyStackBlurSmoothsHighContrastCheckerboard() {
        val w = 32
        val h = 32
        val white = (0xFF shl 24) or 0xFFFFFF
        val black = (0xFF shl 24) or 0x000000
        val pixels = IntArray(w * h) { idx ->
            val x = idx % w
            val y = idx / w
            if ((x + y) % 2 == 0) white else black
        }

        applyStackBlur(pixels, w, h, radius = 8)

        val centerPixel = pixels[(h / 2) * w + (w / 2)]
        val r = (centerPixel ushr 16) and 0xFF
        val g = (centerPixel ushr 8) and 0xFF
        val b = centerPixel and 0xFF
        assertTrue("Expected smoothed midtone red channel, got $r", r in 115..140)
        assertTrue("Expected smoothed midtone green channel, got $g", g in 115..140)
        assertTrue("Expected smoothed midtone blue channel, got $b", b in 115..140)
    }

    @Test
    fun computeAverageLuminanceAndAdaptiveScrimProtectWhiteCovers() {
        val darkPixels = IntArray(100) { (0xFF shl 24) or (20 shl 16) or (15 shl 8) or 35 }
        val darkLum = computeAverageLuminance(darkPixels)
        val darkScrim = computeScrimAlphas(darkLum)
        assertEquals(0.14f, darkScrim.centerAlpha, 0.005f)
        assertEquals(0.28f, darkScrim.edgeAlpha, 0.005f)

        val whitePixels = IntArray(100) { (0xFF shl 24) or (250 shl 16) or (250 shl 8) or 250 }
        val whiteLum = computeAverageLuminance(whitePixels)
        val whiteScrim = computeScrimAlphas(whiteLum)
        assertTrue("Bright cover average luminance should exceed 0.9, got $whiteLum", whiteLum > 0.9f)
        assertEquals(0.32f, whiteScrim.centerAlpha, 0.005f)
        assertEquals(0.44f, whiteScrim.edgeAlpha, 0.005f)
    }
}
