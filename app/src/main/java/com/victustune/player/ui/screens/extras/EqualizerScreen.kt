package com.victustune.player.ui.screens.extras

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.victustune.player.data.audio.SoundStudioSettings
import com.victustune.player.data.audio.SpatialAudioSettings
import com.victustune.player.data.audio.SpatialAudioStatus
import com.victustune.player.data.audio.SpatialPreset
import com.victustune.player.ui.components.LiquidGlassIconButton
import com.victustune.player.ui.components.LocalHazeState
import com.victustune.player.ui.components.LocalLiquidBackdrop
import com.victustune.player.ui.components.LocalLiquidGlassMode
import com.victustune.player.ui.components.PlaybackEnhancementsSection
import com.victustune.player.ui.components.SpatialControlsSection
import com.victustune.player.ui.components.TenBandEqualizerPanel
import com.victustune.player.ui.components.liquidBackdropSource
import com.victustune.player.ui.theme.DarkBackground
import com.victustune.player.ui.theme.ElectricPurple
import com.victustune.player.ui.theme.TextPrimary
import com.victustune.player.ui.theme.VividCyan

/**
 * Full-screen Liquid Glass Audiophile Sound Studio powered by the 32-bit float
 * [EqAudioProcessor] -> [SpatialAudioProcessor] Media3 pipeline.
 */
@Composable
fun EqualizerScreen(
    studioSettings: SoundStudioSettings,
    spatialSettings: SpatialAudioSettings,
    spatialStatus: SpatialAudioStatus,
    accentColor: Color = ElectricPurple,
    onToggleEqEnabled: (Boolean) -> Unit,
    onSelectEqPreset: (String) -> Unit,
    onPreviewEqBands: (List<Float>) -> Unit,
    onCommitEqBands: (List<Float>) -> Unit,
    onResetEqFlat: () -> Unit,
    onToggleLoudnessNormalization: (Boolean) -> Unit,
    onCrossfadeSecondsChange: (Int) -> Unit,
    onToggleCellularDataSaver: (Boolean) -> Unit,
    onToggleSpatialEnabled: (Boolean) -> Unit,
    onSelectSpatialPreset: (SpatialPreset) -> Unit,
    onPreviewCustomSpatial: (Float, Float, Float) -> Unit,
    onCommitCustomSpatial: (Float, Float, Float) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val rootBackdrop = LocalLiquidBackdrop.current as? LayerBackdrop
    val rootHazeState = LocalHazeState.current
    val effectiveGlassMode = LocalLiquidGlassMode.current

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(DarkBackground)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .liquidBackdropSource(
                    backdrop = rootBackdrop,
                    hazeState = rootHazeState,
                    effectiveMode = effectiveGlassMode
                )
                .background(
                    Brush.verticalGradient(
                        listOf(
                            accentColor.copy(alpha = 0.16f),
                            DarkBackground,
                            VividCyan.copy(alpha = 0.08f)
                        )
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp)
                .padding(bottom = 172.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                LiquidGlassIconButton(
                    onClick = onBack,
                    size = 40.dp,
                    useLiveBackdrop = false
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = TextPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Column(modifier = Modifier.padding(start = 6.dp)) {
                    Text(
                        text = "SOUND STUDIO",
                        color = Color.White.copy(alpha = 0.56f),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.2.sp
                    )
                    Text(
                        text = "Audiophile EQ & Spatial Audio",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                }
            }

            TenBandEqualizerPanel(
                studioSettings = studioSettings,
                bitPerfectUsbActive = spatialSettings.bitPerfectUsb,
                accentColor = accentColor,
                onToggleEnabled = onToggleEqEnabled,
                onSelectPreset = onSelectEqPreset,
                onPreviewBands = onPreviewEqBands,
                onCommitBands = onCommitEqBands,
                onResetFlat = onResetEqFlat
            )

            PlaybackEnhancementsSection(
                studioSettings = studioSettings,
                accentColor = accentColor,
                onToggleLoudnessNormalization = onToggleLoudnessNormalization,
                onCrossfadeSecondsChange = onCrossfadeSecondsChange,
                onToggleCellularDataSaver = onToggleCellularDataSaver
            )

            SpatialControlsSection(
                settings = spatialSettings,
                status = spatialStatus,
                accentColor = accentColor,
                onToggleEnabled = onToggleSpatialEnabled,
                onSelectPreset = onSelectSpatialPreset,
                onPreviewCustom = onPreviewCustomSpatial,
                onCommitCustom = onCommitCustomSpatial,
                showRoutingToggles = false,
                showCapabilitiesCard = true
            )

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}
