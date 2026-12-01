package com.victustune.player.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.victustune.player.data.audio.SpatialActiveMode
import com.victustune.player.data.audio.SpatialAudioSettings
import com.victustune.player.data.audio.SpatialAudioStatus
import com.victustune.player.data.audio.SpatialPreset
import com.victustune.player.ui.theme.DesignTokens
import com.victustune.player.ui.theme.TabularNumericStyle
import com.victustune.player.ui.theme.TextPrimary
import com.victustune.player.ui.theme.TextSecondary
import com.victustune.player.ui.theme.TextTertiary
import com.victustune.player.ui.theme.VividCyan
import kotlin.math.roundToInt

/**
 * Shared reusable Spatial Audio preset selector + live custom tuning sliders + device capability card,
 * styled cleanly with translucent rimmed cards for Settings and the Now Playing Spatial Sheet.
 */
@Composable
fun SpatialControlsSection(
    settings: SpatialAudioSettings,
    status: SpatialAudioStatus,
    accentColor: Color,
    onToggleEnabled: (Boolean) -> Unit,
    onSelectPreset: (SpatialPreset) -> Unit,
    onPreviewCustom: (width: Float, crossfeed: Float, roomDepth: Float) -> Unit,
    onCommitCustom: (width: Float, crossfeed: Float, roomDepth: Float) -> Unit,
    showRoutingToggles: Boolean = false,
    onToggleAutoBypassSpeaker: ((Boolean) -> Unit)? = null,
    onToggleBitPerfectUsb: ((Boolean) -> Unit)? = null,
    showCapabilitiesCard: Boolean = true,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current

    var draftWidth by remember { mutableFloatStateOf(settings.width) }
    var draftCrossfeed by remember { mutableFloatStateOf(settings.crossfeed) }
    var draftRoomDepth by remember { mutableFloatStateOf(settings.roomDepth) }

    LaunchedEffect(settings.width, settings.crossfeed, settings.roomDepth, settings.preset) {
        draftWidth = settings.width
        draftCrossfeed = settings.crossfeed
        draftRoomDepth = settings.roomDepth
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Master Spatial Audio Switch Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(Color.White.copy(alpha = 0.05f))
                .border(0.75.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(14.dp))
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Spatial Audio Engine",
                    color = TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = when (status.activeMode) {
                        SpatialActiveMode.NATIVE_MULTICHANNEL -> "Hardware Spatializer (${status.activeBadgeLabel ?: "Multichannel"})"
                        SpatialActiveMode.STEREO_DSP_32BIT -> "Active • ${settings.preset.label} (32-bit Float DSP)"
                        SpatialActiveMode.BYPASSED -> "Bypassed • ${status.bypassReason ?: "Direct output"}"
                        SpatialActiveMode.OFF -> "Direct unprocessed playback"
                    },
                    color = if (status.activeMode == SpatialActiveMode.STEREO_DSP_32BIT ||
                        status.activeMode == SpatialActiveMode.NATIVE_MULTICHANNEL
                    ) {
                        VividCyan
                    } else {
                        TextTertiary
                    },
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Switch(
                checked = settings.enabled,
                onCheckedChange = { enabled ->
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onToggleEnabled(enabled)
                },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.White,
                    checkedTrackColor = VividCyan
                )
            )
        }

        // 1-Tap Presets Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SpatialPreset.entries.forEach { preset ->
                val selected = if (!settings.enabled) {
                    preset == SpatialPreset.OFF
                } else {
                    settings.preset == preset
                }
                LiquidGlassChip(
                    selected = selected,
                    onClick = { onSelectPreset(preset) },
                    label = preset.label,
                    accentColor = VividCyan,
                    useLiveBackdrop = false
                )
            }
        }

        // Expandable Custom / Fine-Tuning Sliders
        AnimatedVisibility(
            visible = settings.enabled && settings.preset != SpatialPreset.OFF,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.White.copy(alpha = 0.04f))
                    .border(0.75.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SpatialParameterSlider(
                    label = "Soundstage Width",
                    value = draftWidth,
                    accentColor = VividCyan,
                    onValueChange = { next ->
                        draftWidth = next
                        onPreviewCustom(draftWidth, draftCrossfeed, draftRoomDepth)
                    },
                    onValueChangeFinished = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onCommitCustom(draftWidth, draftCrossfeed, draftRoomDepth)
                    }
                )
                SpatialParameterSlider(
                    label = "Binaural Crossfeed (BS2B)",
                    value = draftCrossfeed,
                    accentColor = accentColor,
                    onValueChange = { next ->
                        draftCrossfeed = next
                        onPreviewCustom(draftWidth, draftCrossfeed, draftRoomDepth)
                    },
                    onValueChangeFinished = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onCommitCustom(draftWidth, draftCrossfeed, draftRoomDepth)
                    }
                )
                SpatialParameterSlider(
                    label = "Room Early Reflections",
                    value = draftRoomDepth,
                    accentColor = VividCyan,
                    onValueChange = { next ->
                        draftRoomDepth = next
                        onPreviewCustom(draftWidth, draftCrossfeed, draftRoomDepth)
                    },
                    onValueChangeFinished = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onCommitCustom(draftWidth, draftCrossfeed, draftRoomDepth)
                    }
                )
            }
        }

        if (showRoutingToggles && onToggleAutoBypassSpeaker != null && onToggleBitPerfectUsb != null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.White.copy(alpha = 0.04f))
                    .border(0.75.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Auto-bypass on phone speaker",
                            color = TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = "Preserve natural speaker voicing until headphones/BT connect",
                            color = TextTertiary,
                            fontSize = 11.sp
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Switch(
                        checked = settings.autoBypassOnSpeaker,
                        onCheckedChange = onToggleAutoBypassSpeaker,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = VividCyan
                        )
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Bit-Perfect USB DAC Mode",
                            color = TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = "Automatically bypasses stereo DSP so external DAC PCM stays untouched",
                            color = TextTertiary,
                            fontSize = 11.sp
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Switch(
                        checked = settings.bitPerfectUsb,
                        onCheckedChange = onToggleBitPerfectUsb,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = VividCyan
                        )
                    )
                }
            }
        }

        if (showCapabilitiesCard) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.White.copy(alpha = 0.04f))
                    .border(0.75.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "DEVICE SPATIAL CAPABILITIES",
                    color = Color.White.copy(alpha = 0.56f),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.2.sp
                )
                CapabilityStatusRow(
                    label = "Output Device",
                    value = buildString {
                        append(status.connectedOutputType)
                        if (!status.connectedOutputName.isNullOrBlank()) {
                            append(" (${status.connectedOutputName})")
                        }
                    },
                    highlighted = status.connectedOutputType != "Speaker"
                )
                CapabilityStatusRow(
                    label = "Android 13+ Spatializer",
                    value = when {
                        !status.isNativeSpatializerSupported -> "Not Supported on Device"
                        status.isNativeSpatializerEnabled -> "Supported & Active"
                        else -> "Supported (Disabled in OS)"
                    },
                    highlighted = status.isNativeSpatializerEnabled
                )
                CapabilityStatusRow(
                    label = "Head Tracking",
                    value = if (status.isHeadTrackingAvailable) "Available" else "Unavailable",
                    highlighted = status.isHeadTrackingAvailable
                )
                CapabilityStatusRow(
                    label = "Stereo Engine",
                    value = when (status.activeMode) {
                        SpatialActiveMode.STEREO_DSP_32BIT -> "32-bit Float DSP"
                        SpatialActiveMode.NATIVE_MULTICHANNEL -> "Native Hardware Passthrough"
                        SpatialActiveMode.BYPASSED -> "Bypassed (${status.bypassReason ?: "Auto"})"
                        SpatialActiveMode.OFF -> "Off"
                    },
                    highlighted = status.activeMode == SpatialActiveMode.STEREO_DSP_32BIT ||
                        status.activeMode == SpatialActiveMode.NATIVE_MULTICHANNEL
                )
            }
        }
    }
}

@Composable
private fun SpatialParameterSlider(
    label: String,
    value: Float,
    accentColor: Color,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                color = TextSecondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = "${(value * 100f).roundToInt()}%",
                style = TabularNumericStyle,
                color = TextPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
        Slider(
            value = value.coerceIn(0f, 1f),
            onValueChange = onValueChange,
            onValueChangeFinished = onValueChangeFinished,
            colors = SliderDefaults.colors(
                thumbColor = Color.White,
                activeTrackColor = accentColor,
                inactiveTrackColor = Color.White.copy(alpha = 0.16f)
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
        )
    }
}

@Composable
private fun CapabilityStatusRow(
    label: String,
    value: String,
    highlighted: Boolean
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = DesignTokens.TextSecondary,
            fontSize = 12.sp
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(start = 12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(if (highlighted) VividCyan else Color.White.copy(alpha = 0.30f))
            )
            Text(
                text = value,
                color = if (highlighted) Color.White else TextTertiary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
