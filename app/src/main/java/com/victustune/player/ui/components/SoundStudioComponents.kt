package com.victustune.player.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.victustune.player.data.audio.EqPresetCategory
import com.victustune.player.data.audio.EqPresetProfile
import com.victustune.player.data.audio.EqPresets
import com.victustune.player.data.audio.SoundStudioSettings
import com.victustune.player.ui.theme.DesignTokens
import com.victustune.player.ui.theme.TabularNumericStyle
import com.victustune.player.ui.theme.TextPrimary
import com.victustune.player.ui.theme.TextSecondary
import com.victustune.player.ui.theme.TextTertiary
import com.victustune.player.ui.theme.VictusIcons
import com.victustune.player.ui.theme.VividCyan
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.exp
import kotlin.math.roundToInt

private val SHORT_BAND_LABELS = listOf(
    "31", "62", "125", "250", "500", "1k", "2k", "4k", "8k", "16k"
)

/**
 * Interactive 32-bit float 10-band Equalizer Studio panel with live Bezier response curve,
 * general audiophile presets, searchable Headphone AutoEQ profiles, and haptic 0 dB detents.
 */
@Composable
fun TenBandEqualizerPanel(
    studioSettings: SoundStudioSettings,
    bitPerfectUsbActive: Boolean,
    accentColor: Color,
    onToggleEnabled: (Boolean) -> Unit,
    onSelectPreset: (String) -> Unit,
    onPreviewBands: (List<Float>) -> Unit,
    onCommitBands: (List<Float>) -> Unit,
    onResetFlat: () -> Unit,
    modifier: Modifier = Modifier
) {
    val eq = studioSettings.eqSettings
    val haptic = LocalHapticFeedback.current
    var showAutoEqPicker by remember { mutableStateOf(false) }

    val draftBands = remember { mutableStateListOf<Float>().apply { addAll(eq.bandsDb) } }
    LaunchedEffect(eq.bandsDb, eq.presetId) {
        draftBands.clear()
        draftBands.addAll(eq.bandsDb)
    }

    val activeProfile = remember(eq.presetId) { EqPresets.findById(eq.presetId) }
    val selectedAutoEq = activeProfile?.takeIf { it.category == EqPresetCategory.HEADPHONE_AUTOEQ }
    val maxPositiveDb = draftBands.maxOfOrNull { it }?.coerceAtLeast(0f) ?: 0f

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Master EQ Header & Anti-Clipping Pre-Amp Indicator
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
                    text = "32-bit 10-Band Equalizer",
                    color = TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                )
                val statusText = when {
                    bitPerfectUsbActive -> "Bypassed • Bit-Perfect USB active"
                    eq.enabled -> buildString {
                        append(eq.activePresetName)
                        if (maxPositiveDb > 0.05f) {
                            append(String.format(Locale.US, " • Pre-amp -%.1f dB", maxPositiveDb))
                        }
                    }
                    else -> "Off • Flat passthrough"
                }
                Text(
                    text = statusText,
                    color = if (eq.enabled && !bitPerfectUsbActive) accentColor else TextTertiary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (eq.enabled && (maxPositiveDb > 0.05f || draftBands.any { abs(it) > 0.05f })) {
                LiquidGlassButton(
                    onClick = {
                        draftBands.clear()
                        draftBands.addAll(EqPresets.FLAT_BANDS)
                        onResetFlat()
                    },
                    text = "Flat",
                    leadingIcon = Icons.Default.Refresh,
                    leadingIconTint = TextSecondary,
                    textColor = TextSecondary,
                    fontSize = 12.sp,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp),
                    minHeight = 30.dp,
                    useLiveBackdrop = false
                )
            }

            Switch(
                checked = eq.enabled,
                onCheckedChange = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onToggleEnabled(it)
                },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.White,
                    checkedTrackColor = accentColor
                )
            )
        }

        // Smooth Bezier Frequency-Response Curve Preview
        EqResponseCurveCanvas(
            bandsDb = draftBands.toList(),
            accentColor = accentColor,
            enabled = eq.enabled && !bitPerfectUsbActive
        )

        // Headphone Model (AutoEQ) Searchable Picker Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(
                    if (selectedAutoEq != null) accentColor.copy(alpha = 0.14f)
                    else Color.White.copy(alpha = 0.05f)
                )
                .border(
                    width = 0.75.dp,
                    color = if (selectedAutoEq != null) accentColor.copy(alpha = 0.55f)
                    else Color.White.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(14.dp)
                )
                .clickable {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    showAutoEqPicker = true
                }
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = VictusIcons.SpatialAudio,
                    contentDescription = null,
                    tint = if (selectedAutoEq != null) accentColor else TextSecondary,
                    modifier = Modifier.size(20.dp)
                )
                Column {
                    Text(
                        text = "Headphone Model (AutoEQ)",
                        color = Color.White.copy(alpha = 0.62f),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp
                    )
                    Text(
                        text = selectedAutoEq?.name ?: "Browse built-in earbuds & headphones...",
                        color = if (selectedAutoEq != null) Color.White else TextSecondary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Icon(
                imageVector = Icons.Default.KeyboardArrowDown,
                contentDescription = "Select headphone AutoEQ profile",
                tint = TextSecondary
            )
        }

        // General Sound Profile Chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            EqPresets.generalProfiles.forEach { profile ->
                val selected = eq.presetId == profile.id
                LiquidGlassChip(
                    selected = selected,
                    onClick = { onSelectPreset(profile.id) },
                    label = profile.name,
                    accentColor = accentColor,
                    useLiveBackdrop = false
                )
            }
        }

        // 10-Band Vertical Faders (-12 dB to +12 dB)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(Color.White.copy(alpha = 0.04f))
                .border(0.75.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(16.dp))
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 10.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            for (bandIdx in 0 until EqPresets.BAND_COUNT) {
                val bandDb = draftBands.getOrElse(bandIdx) { 0f }
                Column(
                    modifier = Modifier.widthIn(min = 34.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    val valueLabel = if (abs(bandDb) < 0.05f) {
                        "0.0"
                    } else {
                        String.format(Locale.US, "%+.1f", bandDb)
                    }
                    Text(
                        text = valueLabel,
                        style = TabularNumericStyle,
                        color = if (eq.enabled && abs(bandDb) >= 0.05f) accentColor else TextTertiary,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    VerticalEqFader(
                        valueDb = bandDb,
                        accentColor = accentColor,
                        enabled = true,
                        onValueChange = { nextDb ->
                            if (bandIdx in draftBands.indices) {
                                val prevDb = draftBands[bandIdx]
                                val snapped = if (abs(nextDb) < 0.40f && abs(prevDb) >= 0.40f) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    0f
                                } else if ((prevDb < 0f && nextDb > 0f) || (prevDb > 0f && nextDb < 0f)) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    nextDb
                                } else {
                                    nextDb
                                }
                                draftBands[bandIdx] = (snapped * 2f).roundToInt() / 2f
                                onPreviewBands(draftBands.toList())
                            }
                        },
                        onValueChangeFinished = {
                            onCommitBands(draftBands.toList())
                        }
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    Text(
                        text = SHORT_BAND_LABELS[bandIdx],
                        color = if (eq.enabled) TextSecondary else TextTertiary,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }
        }
    }

    if (showAutoEqPicker) {
        HeadphoneAutoEqPickerSheet(
            selectedPresetId = eq.presetId,
            accentColor = accentColor,
            onSelectProfile = { profile ->
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onSelectPreset(profile.id)
                showAutoEqPicker = false
            },
            onDismiss = { showAutoEqPicker = false }
        )
    }
}

@Composable
fun EqResponseCurveCanvas(
    bandsDb: List<Float>,
    accentColor: Color,
    enabled: Boolean,
    modifier: Modifier = Modifier
) {
    val lineColor = if (enabled) accentColor else TextTertiary.copy(alpha = 0.65f)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(92.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(alpha = 0.04f))
            .border(0.75.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(14.dp))
            .padding(horizontal = 10.dp, vertical = 10.dp)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            if (w <= 0f || h <= 0f) return@Canvas

            val midY = h * 0.5f
            val gridColor = Color.White.copy(alpha = 0.10f)
            // +12dB, 0dB, -12dB horizontal guides
            drawLine(gridColor, Offset(0f, 0f), Offset(w, 0f), strokeWidth = 1f)
            drawLine(Color.White.copy(alpha = 0.22f), Offset(0f, midY), Offset(w, midY), strokeWidth = 1.2f)
            drawLine(gridColor, Offset(0f, h), Offset(w, h), strokeWidth = 1f)

            val minLog = ln(20.0)
            val maxLog = ln(20_000.0)
            val steps = 44
            val pts = ArrayList<Offset>(steps + 1)

            for (i in 0..steps) {
                val frac = i.toFloat() / steps.toFloat()
                val freq = exp(minLog + frac * (maxLog - minLog))
                val db = EqPresets.evaluateCurveDbAtFrequency(freq, bandsDb)
                val y = (midY - (db / 14f) * (h * 0.45f)).coerceIn(2f, h - 2f)
                pts.add(Offset(frac * w, y))
            }

            if (pts.size >= 2) {
                val strokePath = Path().apply {
                    moveTo(pts.first().x, pts.first().y)
                    for (i in 1 until pts.size) {
                        val prev = pts[i - 1]
                        val curr = pts[i]
                        val midX = (prev.x + curr.x) * 0.5f
                        val midPtY = (prev.y + curr.y) * 0.5f
                        quadraticTo(prev.x, prev.y, midX, midPtY)
                    }
                    lineTo(pts.last().x, pts.last().y)
                }

                val fillPath = Path().apply {
                    addPath(strokePath)
                    lineTo(w, midY)
                    lineTo(0f, midY)
                    close()
                }

                drawPath(
                    path = fillPath,
                    brush = Brush.verticalGradient(
                        0f to lineColor.copy(alpha = 0.28f),
                        0.5f to lineColor.copy(alpha = 0.06f),
                        1f to lineColor.copy(alpha = 0.22f)
                    )
                )
                drawPath(
                    path = strokePath,
                    color = lineColor,
                    style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                )
            }
        }
    }
}

@Composable
private fun VerticalEqFader(
    valueDb: Float,
    accentColor: Color,
    enabled: Boolean,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit
) {
    var heightPx by remember { mutableFloatStateOf(1f) }
    var activeValue by remember { mutableFloatStateOf(valueDb) }
    LaunchedEffect(valueDb) { activeValue = valueDb }

    Box(
        modifier = Modifier
            .width(34.dp)
            .height(142.dp)
            .pointerInput(enabled) {
                detectTapGestures { offset ->
                    val h = size.height.toFloat().coerceAtLeast(1f)
                    val norm = 1f - (offset.y / h).coerceIn(0f, 1f)
                    val db = EqPresets.MIN_GAIN_DB + norm * (EqPresets.MAX_GAIN_DB - EqPresets.MIN_GAIN_DB)
                    val finalDb = if (abs(db) < 0.55f) 0f else db
                    onValueChange(finalDb)
                    onValueChangeFinished()
                }
            }
            .pointerInput(enabled) {
                detectVerticalDragGestures(
                    onDragStart = { offset ->
                        val h = size.height.toFloat().coerceAtLeast(1f)
                        val norm = 1f - (offset.y / h).coerceIn(0f, 1f)
                        val db = EqPresets.MIN_GAIN_DB + norm * (EqPresets.MAX_GAIN_DB - EqPresets.MIN_GAIN_DB)
                        activeValue = db
                        onValueChange(db)
                    },
                    onVerticalDrag = { _, dragAmount ->
                        val h = heightPx.coerceAtLeast(1f)
                        val dbDelta = (-dragAmount / h) * (EqPresets.MAX_GAIN_DB - EqPresets.MIN_GAIN_DB)
                        val next = (activeValue + dbDelta).coerceIn(EqPresets.MIN_GAIN_DB, EqPresets.MAX_GAIN_DB)
                        activeValue = next
                        onValueChange(next)
                    },
                    onDragEnd = { onValueChangeFinished() },
                    onDragCancel = { onValueChangeFinished() }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            heightPx = size.height
            val cx = size.width * 0.5f
            val padY = 9.dp.toPx()
            val usableH = (size.height - padY * 2f).coerceAtLeast(1f)
            val zeroY = padY + usableH * 0.5f
            val frac = ((valueDb - EqPresets.MIN_GAIN_DB) / (EqPresets.MAX_GAIN_DB - EqPresets.MIN_GAIN_DB)).coerceIn(0f, 1f)
            val thumbY = padY + (1f - frac) * usableH

            // Background track
            drawLine(
                color = Color.White.copy(alpha = 0.14f),
                start = Offset(cx, padY),
                end = Offset(cx, padY + usableH),
                strokeWidth = 3.5.dp.toPx(),
                cap = StrokeCap.Round
            )

            // Center 0 dB tick mark
            drawLine(
                color = Color.White.copy(alpha = 0.28f),
                start = Offset(cx - 7.dp.toPx(), zeroY),
                end = Offset(cx + 7.dp.toPx(), zeroY),
                strokeWidth = 1.dp.toPx()
            )

            // Active fill from 0 dB center toward thumb
            if (abs(thumbY - zeroY) > 1f) {
                drawLine(
                    color = accentColor,
                    start = Offset(cx, zeroY),
                    end = Offset(cx, thumbY),
                    strokeWidth = 3.5.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }

            // Thumb glow & cap
            drawCircle(
                color = accentColor.copy(alpha = 0.30f),
                radius = 9.dp.toPx(),
                center = Offset(cx, thumbY)
            )
            drawCircle(
                color = Color.White,
                radius = 5.5.dp.toPx(),
                center = Offset(cx, thumbY)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HeadphoneAutoEqPickerSheet(
    selectedPresetId: String,
    accentColor: Color,
    onSelectProfile: (EqPresetProfile) -> Unit,
    onDismiss: () -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    val filtered = remember(searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) EqPresets.headphoneProfiles
        else EqPresets.headphoneProfiles.filter {
            it.name.lowercase().contains(q) || it.subtitle.lowercase().contains(q)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Color.Transparent,
        dragHandle = null
    ) {
        val sheetShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        LiquidGlassSurface(
            modifier = Modifier.fillMaxWidth(),
            shape = sheetShape,
            tintColor = accentColor,
            tintAlpha = 0.04f,
            blurRadius = 6.dp,
            surfaceLiftAlpha = 0.14f,
            elevation = 14.dp,
            backdrop = null,
            hazeState = null
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Box(
                        modifier = Modifier
                            .size(width = 38.dp, height = 4.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.28f))
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "HEADPHONE AUTOEQ",
                            color = Color.White.copy(alpha = 0.56f),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.2.sp
                        )
                        Text(
                            text = "Select Earbuds or Headphones",
                            color = Color.White,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    LiquidGlassIconButton(
                        onClick = onDismiss,
                        size = 36.dp,
                        useLiveBackdrop = false
                    ) {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = "Close",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = {
                        Text("Search AirPods, Sony, Galaxy Buds, IEM...", color = TextTertiary, fontSize = 13.sp)
                    },
                    leadingIcon = {
                        Icon(Icons.Default.Search, contentDescription = null, tint = TextSecondary)
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = accentColor,
                        unfocusedBorderColor = Color.White.copy(alpha = 0.16f),
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(340.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(filtered, key = { it.id }) { profile ->
                        val isSelected = profile.id == selectedPresetId
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    if (isSelected) accentColor.copy(alpha = 0.18f)
                                    else Color.White.copy(alpha = 0.05f)
                                )
                                .border(
                                    width = 0.75.dp,
                                    color = if (isSelected) accentColor else Color.White.copy(alpha = 0.10f),
                                    shape = RoundedCornerShape(14.dp)
                                )
                                .clickable { onSelectProfile(profile) }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = profile.name,
                                    color = Color.White,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = profile.subtitle,
                                    color = TextTertiary,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Default.Done,
                                    contentDescription = "Applied",
                                    tint = VividCyan,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Shared Playback Enhancements controls (Loudness Normalization, Smooth Crossfade 0..12s,
 * Best Available vs Cellular Data Saver stream quality), used in Sound Studio & Settings.
 */
@Composable
fun PlaybackEnhancementsSection(
    studioSettings: SoundStudioSettings,
    accentColor: Color,
    onToggleLoudnessNormalization: (Boolean) -> Unit,
    onCrossfadeSecondsChange: (Int) -> Unit,
    onToggleCellularDataSaver: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    var draftCrossfade by remember(studioSettings.crossfadeSeconds) {
        mutableFloatStateOf(studioSettings.crossfadeSeconds.toFloat())
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White.copy(alpha = 0.04f))
            .border(0.75.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(16.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Loudness Normalization Toggle
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Loudness Normalization",
                    color = TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "Keeps volume consistent across songs (-14 LUFS & ReplayGain)",
                    color = TextTertiary,
                    fontSize = 11.sp
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Switch(
                checked = studioSettings.loudnessNormalizationEnabled,
                onCheckedChange = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onToggleLoudnessNormalization(it)
                },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.White,
                    checkedTrackColor = VividCyan
                )
            )
        }

        // 2. Smooth Equal-Power Crossfade Slider (0..12s)
        Column(modifier = Modifier.fillMaxWidth()) {
            val sec = draftCrossfade.roundToInt().coerceIn(0, 12)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Smooth Crossfade",
                    color = TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = if (sec == 0) "Off (Gapless)" else "${sec}s Equal-Power",
                    style = TabularNumericStyle,
                    color = if (sec > 0) accentColor else TextTertiary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Slider(
                value = draftCrossfade,
                onValueChange = { next ->
                    val rounded = next.roundToInt().coerceIn(0, 12).toFloat()
                    if (rounded != draftCrossfade) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                    draftCrossfade = rounded
                },
                onValueChangeFinished = {
                    onCrossfadeSecondsChange(draftCrossfade.roundToInt().coerceIn(0, 12))
                },
                valueRange = 0f..12f,
                steps = 11,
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

        // 3. Stream Quality Selector (Best Available vs Cellular Data Saver)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = "YouTube Music Stream Quality",
                color = TextPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val isBest = !studioSettings.cellularDataSaver
                LiquidGlassChip(
                    selected = isBest,
                    onClick = { onToggleCellularDataSaver(false) },
                    label = "Best Available",
                    accentColor = VividCyan,
                    useLiveBackdrop = false,
                    modifier = Modifier.weight(1f)
                )
                LiquidGlassChip(
                    selected = !isBest,
                    onClick = { onToggleCellularDataSaver(true) },
                    label = "Cellular Data Saver",
                    accentColor = accentColor,
                    useLiveBackdrop = false,
                    modifier = Modifier.weight(1f)
                )
            }
            Text(
                text = if (studioSettings.cellularDataSaver) {
                    "Steps down to ~128 kbps Opus only while on metered cellular data"
                } else {
                    "Automatically selects highest bitrate Opus (up to 256 kbps) / AAC"
                },
                color = TextTertiary,
                fontSize = 11.sp
            )
        }
    }
}
