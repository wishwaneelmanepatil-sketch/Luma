package com.victustune.player.ui.screens

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Done
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.glance.appwidget.GlanceAppWidgetManager
import com.victustune.player.ui.widget.MusicGlanceWidgetReceiver
import kotlinx.coroutines.launch
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.shapes.Capsule
import com.victustune.player.BuildConfig
import com.victustune.player.R
import com.victustune.player.data.audio.SoundStudioSettings
import com.victustune.player.data.audio.SpatialAudioSettings
import com.victustune.player.data.audio.SpatialAudioStatus
import com.victustune.player.data.audio.SpatialPreset
import com.victustune.player.data.model.*
import com.victustune.player.data.spotify.SpotifyAuthState
import com.victustune.player.ui.components.*
import com.victustune.player.ui.screens.spotify.copyToClipboard
import com.victustune.player.ui.theme.*

private data class BetaTesterEntry(
    val name: String,
    val initials: String
)

private val betaTestersList = listOf(
    BetaTesterEntry("Shubhankar Chadekar", "SC"),
    BetaTesterEntry("Tridip Santra", "TS"),
    BetaTesterEntry("Harshal Harirhar", "HH"),
    BetaTesterEntry("Aryan Waghmare", "AW")
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    accentColor: Color,
    appearancePreferences: AppearancePreferences,
    onSelectLiquidGlassMode: (LiquidGlassMode) -> Unit,
    onSelectGlassIntensity: (GlassRefractionIntensity) -> Unit,
    onToggleDynamicAlbumColors: (Boolean) -> Unit,
    onSelectFallbackAccent: (Long) -> Unit,
    onToggleFluidBackground: (Boolean) -> Unit,
    onSelectFluidMotionSpeed: (FluidMotionSpeed) -> Unit,
    sliderPreferences: SliderPreferences,
    onSelectSliderStyle: (SliderStyle) -> Unit,
    onSelectSliderColorMode: (SliderColorMode) -> Unit,
    onToggleShowSliderThumb: (Boolean) -> Unit,
    onToggleShowDockLabels: (Boolean) -> Unit,
    onToggleCompactMiniPlayer: (Boolean) -> Unit,
    onToggleHapticFeedback: (Boolean) -> Unit,
    onToggleLyricsDepthBlur: (Boolean) -> Unit,
    onSelectLyricsFontSize: (LyricsFontSizePreset) -> Unit,
    onSelectLyricsAlignment: (LyricsAlignmentOption) -> Unit,
    onSelectWidgetTransparencyMode: (WidgetTransparencyMode) -> Unit = {},
    onToggleWidgetShowLyrics: (Boolean) -> Unit = {},
    onWidgetPinMessage: (String) -> Unit = {},
    soundStudioSettings: SoundStudioSettings,
    spatialSettings: SpatialAudioSettings,
    spatialStatus: SpatialAudioStatus,
    onOpenSoundStudio: () -> Unit,
    onToggleSpatialEnabled: (Boolean) -> Unit,
    onSelectSpatialPreset: (SpatialPreset) -> Unit,
    onPreviewCustomSpatial: (Float, Float, Float) -> Unit,
    onCommitCustomSpatial: (Float, Float, Float) -> Unit,
    onToggleAutoBypassSpeaker: (Boolean) -> Unit,
    onToggleBitPerfectUsb: (Boolean) -> Unit,
    onToggleLoudnessNormalization: (Boolean) -> Unit,
    onCrossfadeSecondsChange: (Int) -> Unit,
    onToggleCellularDataSaver: (Boolean) -> Unit,
    currentQuality: AudioQuality,
    onSelectQuality: (AudioQuality) -> Unit,
    downloadQuality: String,
    onSelectDownloadQuality: (String) -> Unit,
    downloadWifiOnly: Boolean,
    onToggleDownloadWifiOnly: (Boolean) -> Unit,
    currentCacheBytes: Long,
    maxCacheSizeMb: Int,
    onSelectMaxCacheSizeMb: (Int) -> Unit,
    offlineAudioBytes: Long,
    offlineArtworkBytes: Long,
    cachedLyricsCount: Int,
    onClearCache: () -> Unit,
    onDeleteAllDownloads: () -> Unit,
    authState: AuthState,
    isSyncingPlaylists: Boolean,
    autoSyncPlaylists: Boolean = true,
    onToggleAutoSyncPlaylists: (Boolean) -> Unit = {},
    lastPlaylistSyncAt: Long = 0L,
    pendingMutationCount: Int = 0,
    onOpenLogin: () -> Unit,
    onSyncPlaylists: () -> Unit,
    onSignOut: () -> Unit,
    onImportPlaylist: () -> Unit,
    onExportFavorites: () -> Unit,
    onExportDownloads: () -> Unit,
    spotifyAuthState: SpotifyAuthState = SpotifyAuthState.LoggedOut,
    spotifyClientId: String = "",
    spotifyRedirectUri: String = "",
    onSaveSpotifyClientId: (String) -> Unit = {},
    onOpenSpotifyConnectLink: () -> Unit = {},
    onOpenSpotifyAccountTab: () -> Unit = {},
    onConnectSpotifyAccount: () -> Unit = {},
    onDisconnectSpotifyAccount: () -> Unit = {},
    onShowToastMessage: (String) -> Unit = {},
    recapPreviewMinutes: Int = 0,
    recapTotalEventsCount: Int = 0,
    recapListeningAge: Int? = null,
    onOpenRecap: () -> Unit = {},
    onClearRecapHistory: () -> Unit = {},
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val effectiveGlassMode = LocalLiquidGlassMode.current
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val density = LocalDensity.current
    var headerHeightPx by remember { mutableIntStateOf(0) }
    val headerTopPadding = with(density) { headerHeightPx.toDp() }.coerceAtLeast(86.dp)

    val ambientColor = Color(0xFF08090D)
    val settingsBackdrop = rememberLayerBackdrop {
        drawRect(ambientColor)
        drawContent()
    }
    val settingsHazeState = rememberLiquidHazeState()
    var showDeleteDownloadsConfirm by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ambientColor)
    ) {
        // Full-bleed dark ambient backdrop with subtle soft radial accent glow
        Box(
            modifier = Modifier
                .fillMaxSize()
                .liquidBackdropSource(
                    backdrop = settingsBackdrop,
                    hazeState = settingsHazeState,
                    effectiveMode = effectiveGlassMode
                )
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawRect(ambientColor)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            accentColor.copy(alpha = 0.22f),
                            accentColor.copy(alpha = 0.06f),
                            Color.Transparent
                        ),
                        center = Offset(size.width * 0.22f, size.height * 0.14f),
                        radius = size.maxDimension * 0.65f
                    )
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            VividCyan.copy(alpha = 0.14f),
                            Color.Transparent
                        ),
                        center = Offset(size.width * 0.85f, size.height * 0.72f),
                        radius = size.maxDimension * 0.55f
                    )
                )
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    top = headerTopPadding + 10.dp,
                    end = 16.dp,
                    bottom = 44.dp
                ),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                item(key = "section_recap_entry") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        LumaRecapEntryBanner(
                            previewMinutes = recapPreviewMinutes,
                            totalEventsCount = recapTotalEventsCount,
                            accentColor = accentColor,
                            onClick = onOpenRecap,
                            listeningAge = recapListeningAge,
                            compact = true,
                            useLiveBackdrop = false
                        )
                        if (recapTotalEventsCount > 0) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End
                            ) {
                                TextButton(
                                    onClick = onClearRecapHistory,
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = "Reset Recap History",
                                        color = TextTertiary,
                                        fontSize = 11.sp
                                    )
                                }
                            }
                        }
                    }
                }

                // =========================================================
                // 1. APPEARANCE & LIQUID GLASS
                // =========================================================
                item(key = "section_appearance") {
                    GlassSettingsSectionCard(
                        title = "Appearance & Liquid Glass",
                        subtitle = "Crystal-clear optics, dynamic palette, motion & dock",
                        accentColor = accentColor
                    ) {
                        SettingsSubLabel("Liquid Glass Mode")
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            LiquidGlassMode.entries.forEach { glassMode ->
                                val isSelected = appearancePreferences.liquidGlassMode == glassMode
                                GlassSelectableCard(
                                    title = glassMode.label,
                                    subtitle = glassMode.description,
                                    selected = isSelected,
                                    accentColor = accentColor,
                                    onClick = { onSelectLiquidGlassMode(glassMode) }
                                )
                            }
                        }

                        SettingsDivider()

                        SettingsSubLabel("Glass Refraction Intensity")
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            GlassRefractionIntensity.entries.forEach { intensity ->
                                LiquidGlassChip(
                                    selected = appearancePreferences.glassIntensity == intensity,
                                    onClick = { onSelectGlassIntensity(intensity) },
                                    label = intensity.label,
                                    accentColor = accentColor,
                                    useLiveBackdrop = false,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        SettingsDivider()

                        GlassSwitchRow(
                            title = "Dynamic Album Art Colors",
                            subtitle = "Adapt accents and ambient glow from the current cover",
                            checked = appearancePreferences.dynamicAlbumColors,
                            accentColor = accentColor,
                            onCheckedChange = onToggleDynamicAlbumColors
                        )

                        Spacer(modifier = Modifier.height(6.dp))
                        SettingsSubLabel(
                            if (appearancePreferences.dynamicAlbumColors) "Fallback Accent Color"
                            else "Theme Accent Color"
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            FallbackAccentSwatches.presets.forEach { swatch ->
                                val swatchColor = Color(swatch.argb)
                                val isSelected = appearancePreferences.fallbackAccentArgb == swatch.argb
                                val ringSize by animateDpAsState(
                                    targetValue = if (isSelected) 36.dp else 30.dp,
                                    animationSpec = spring(stiffness = Spring.StiffnessMedium),
                                    label = "swatchRing"
                                )
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(CircleShape)
                                        .clickable { onSelectFallbackAccent(swatch.argb) },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(ringSize)
                                            .clip(CircleShape)
                                            .background(swatchColor.copy(alpha = if (isSelected) 0.92f else 0.72f))
                                            .border(
                                                width = if (isSelected) 2.dp else 0.75.dp,
                                                color = if (isSelected) Color.White else Color.White.copy(alpha = 0.25f),
                                                shape = CircleShape
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (isSelected) {
                                            Icon(
                                                imageVector = Icons.Default.Done,
                                                contentDescription = swatch.name,
                                                tint = Color.White,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        SettingsDivider()

                        GlassSwitchRow(
                            title = "Fluid Moving Poster Background",
                            subtitle = "Apple Music-style swirling artwork motion in Now Playing",
                            checked = appearancePreferences.fluidBackgroundEnabled,
                            accentColor = accentColor,
                            onCheckedChange = onToggleFluidBackground
                        )

                        if (appearancePreferences.fluidBackgroundEnabled) {
                            Spacer(modifier = Modifier.height(6.dp))
                            SettingsSubLabel("Fluid Motion Speed")
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                FluidMotionSpeed.entries.forEach { speed ->
                                    LiquidGlassChip(
                                        selected = appearancePreferences.fluidMotionSpeed == speed,
                                        onClick = { onSelectFluidMotionSpeed(speed) },
                                        label = speed.label,
                                        accentColor = accentColor,
                                        useLiveBackdrop = false,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }

                        SettingsDivider()

                        SettingsSubLabel("Now Playing Progress Slider Style")
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            SliderStyle.entries.forEach { style ->
                                val isSelected = sliderPreferences.style == style
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(
                                            if (isSelected) accentColor.copy(alpha = 0.12f)
                                            else Color.Black.copy(alpha = 0.20f)
                                        )
                                        .border(
                                            width = if (isSelected) 0.9.dp else 0.7.dp,
                                            color = if (isSelected) accentColor.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.14f),
                                            shape = RoundedCornerShape(14.dp)
                                        )
                                        .clickable { onSelectSliderStyle(style) }
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = style.label,
                                            style = MaterialTheme.typography.bodyMedium.copy(
                                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium
                                            ),
                                            color = if (isSelected) TextPrimary else TextSecondary
                                        )
                                        if (isSelected) {
                                            Text(
                                                text = "Active",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = accentColor
                                            )
                                        }
                                    }
                                    val previewColor = if (sliderPreferences.colorMode == SliderColorMode.MONOCHROME) Color.White else accentColor
                                    SliderStylePreview(
                                        style = style,
                                        accentColor = previewColor,
                                        showThumb = sliderPreferences.showThumb
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))
                        SettingsSubLabel("Slider Tint")
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            SliderColorMode.entries.forEach { mode ->
                                LiquidGlassChip(
                                    selected = sliderPreferences.colorMode == mode,
                                    onClick = { onSelectSliderColorMode(mode) },
                                    label = if (mode == SliderColorMode.DYNAMIC) "Dynamic Accent" else "Pure White",
                                    accentColor = accentColor,
                                    useLiveBackdrop = false,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(6.dp))
                        GlassSwitchRow(
                            title = "Show Slider Thumb Handle",
                            subtitle = "Draggable handle on Squiggly & Minimal sliders",
                            checked = sliderPreferences.showThumb,
                            accentColor = accentColor,
                            onCheckedChange = onToggleShowSliderThumb
                        )

                        SettingsDivider()

                        SettingsSubLabel("Dock & Navigation Customization")
                        GlassSwitchRow(
                            title = "Show Dock Tab Labels",
                            subtitle = "Display tab titles beneath Liquid Dock icons",
                            checked = appearancePreferences.showDockLabels,
                            accentColor = accentColor,
                            onCheckedChange = onToggleShowDockLabels
                        )
                        GlassSwitchRow(
                            title = "Compact Mini-Player",
                            subtitle = "Slimmer floating player bar above the dock",
                            checked = appearancePreferences.compactMiniPlayer,
                            accentColor = accentColor,
                            onCheckedChange = onToggleCompactMiniPlayer
                        )
                        GlassSwitchRow(
                            title = "Haptic Feedback",
                            subtitle = "Tactile response on buttons, sliders & dock scrub",
                            checked = appearancePreferences.hapticFeedbackEnabled,
                            accentColor = accentColor,
                            onCheckedChange = onToggleHapticFeedback
                        )

                        SettingsDivider()

                        SettingsSubLabel("Home Screen Widget")
                        Text(
                            text = "Widget Transparency",
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                            color = TextPrimary,
                            modifier = Modifier.padding(bottom = 6.dp)
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            WidgetTransparencyMode.entries.forEach { mode ->
                                LiquidGlassChip(
                                    selected = appearancePreferences.widgetTransparencyMode == mode,
                                    onClick = { onSelectWidgetTransparencyMode(mode) },
                                    label = mode.label,
                                    accentColor = accentColor,
                                    useLiveBackdrop = false,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = appearancePreferences.widgetTransparencyMode.description,
                            style = MaterialTheme.typography.labelSmall,
                            color = TextTertiary
                        )

                        Spacer(modifier = Modifier.height(10.dp))
                        GlassSwitchRow(
                            title = "Show Live Lyrics on Widget",
                            subtitle = "Sync active lyric lines on 4×2 & tall home screen widgets",
                            checked = appearancePreferences.widgetShowLyrics,
                            accentColor = accentColor,
                            onCheckedChange = onToggleWidgetShowLyrics
                        )

                        Spacer(modifier = Modifier.height(10.dp))
                        LiquidGlassButton(
                            onClick = {
                                coroutineScope.launch {
                                    val pinned = runCatching {
                                        GlanceAppWidgetManager(context).requestPinGlanceAppWidget(
                                            receiver = MusicGlanceWidgetReceiver::class.java
                                        )
                                    }.getOrDefault(false)
                                    if (!pinned) {
                                        onWidgetPinMessage(
                                            "In-app pinning isn't supported by this launcher — add Luma from your home screen widget picker."
                                        )
                                    }
                                }
                            },
                            text = "Add Widget to Home Screen",
                            isPrimary = true,
                            accentColor = accentColor,
                            useLiveBackdrop = false,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                // =========================================================
                // 2. LYRICS CUSTOMIZATION
                // =========================================================
                item(key = "section_lyrics") {
                    GlassSettingsSectionCard(
                        title = "Lyrics Customization",
                        subtitle = "Typography, alignment & depth-of-field blur",
                        accentColor = accentColor
                    ) {
                        GlassSwitchRow(
                            title = "Active-Clear / Inactive-Blurred Depth",
                            subtitle = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                "Razor-sharp active lyric with depth blur on surrounding lines"
                            } else {
                                "Requires Android 12+ (uses focus opacity on this device)"
                            },
                            checked = appearancePreferences.lyricsDepthBlurEnabled,
                            accentColor = accentColor,
                            onCheckedChange = onToggleLyricsDepthBlur
                        )

                        SettingsDivider()

                        SettingsSubLabel("Lyrics Font Size")
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            LyricsFontSizePreset.entries.forEach { preset ->
                                LiquidGlassChip(
                                    selected = appearancePreferences.lyricsFontSize == preset,
                                    onClick = { onSelectLyricsFontSize(preset) },
                                    label = preset.label,
                                    accentColor = accentColor,
                                    useLiveBackdrop = false,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        SettingsDivider()

                        SettingsSubLabel("Lyrics Alignment")
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            LyricsAlignmentOption.entries.forEach { alignOpt ->
                                LiquidGlassChip(
                                    selected = appearancePreferences.lyricsAlignment == alignOpt,
                                    onClick = { onSelectLyricsAlignment(alignOpt) },
                                    label = alignOpt.label,
                                    accentColor = accentColor,
                                    useLiveBackdrop = false,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }

                // =========================================================
                // 3. AUDIO & SOUND STUDIO
                // =========================================================
                item(key = "section_audio") {
                    GlassSettingsSectionCard(
                        title = "Audio & Sound Studio",
                        subtitle = "32-bit float EQ, Spatial DSP, Loudness & Stream fidelity",
                        accentColor = accentColor
                    ) {
                        // Direct Entry Row to Full Sound Studio
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(accentColor.copy(alpha = 0.12f))
                                .border(
                                    width = 0.85.dp,
                                    brush = Brush.verticalGradient(
                                        listOf(
                                            accentColor.copy(alpha = 0.60f),
                                            Color.White.copy(alpha = 0.12f),
                                            accentColor.copy(alpha = 0.35f)
                                        )
                                    ),
                                    shape = RoundedCornerShape(16.dp)
                                )
                                .clickable(onClick = onOpenSoundStudio)
                                .padding(horizontal = 14.dp, vertical = 14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Open Sound Studio",
                                    color = Color.White,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = "10-Band 32-bit Float EQ & Headphone AutoEQ • Active: ${soundStudioSettings.eqSettings.activePresetName}",
                                    color = Color.White.copy(alpha = 0.72f),
                                    fontSize = 12.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = "Open Sound Studio",
                                tint = Color.White
                            )
                        }

                        SettingsDivider()

                        SpatialControlsSection(
                            settings = spatialSettings,
                            status = spatialStatus,
                            accentColor = accentColor,
                            onToggleEnabled = onToggleSpatialEnabled,
                            onSelectPreset = onSelectSpatialPreset,
                            onPreviewCustom = onPreviewCustomSpatial,
                            onCommitCustom = onCommitCustomSpatial,
                            showRoutingToggles = true,
                            onToggleAutoBypassSpeaker = onToggleAutoBypassSpeaker,
                            onToggleBitPerfectUsb = onToggleBitPerfectUsb,
                            showCapabilitiesCard = true
                        )

                        SettingsDivider()

                        PlaybackEnhancementsSection(
                            studioSettings = soundStudioSettings,
                            accentColor = accentColor,
                            onToggleLoudnessNormalization = onToggleLoudnessNormalization,
                            onCrossfadeSecondsChange = onCrossfadeSecondsChange,
                            onToggleCellularDataSaver = onToggleCellularDataSaver
                        )

                        SettingsDivider()

                        SettingsSubLabel("Audio Quality Profile")
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            AudioQuality.entries.forEach { quality ->
                                val selected = quality == currentQuality
                                val desc = when (quality) {
                                    AudioQuality.AUTO -> "Auto-detect best fidelity based on network"
                                    AudioQuality.HIGH -> "Highest bitrate (160–256 kbps Opus / AAC)"
                                    AudioQuality.MEDIUM -> "Balanced standard quality (~128 kbps)"
                                    AudioQuality.LOW -> "Minimal bandwidth data saver (~50 kbps)"
                                }
                                GlassSelectableCard(
                                    title = quality.name,
                                    subtitle = desc,
                                    selected = selected,
                                    accentColor = VividCyan,
                                    onClick = { onSelectQuality(quality) }
                                )
                            }
                        }
                    }
                }

                // =========================================================
                // 4. LIBRARY, DOWNLOADS & ACCOUNTS
                // =========================================================
                item(key = "section_library_accounts") {
                    GlassSettingsSectionCard(
                        title = "Library, Downloads & Accounts",
                        subtitle = "Offline storage, playlist sync & CSV/M3U8 transfer",
                        accentColor = VividCyan
                    ) {
                        GlassSwitchRow(
                            title = "Download Over Wi-Fi Only",
                            subtitle = "Prevent cellular data usage when saving offline playlists",
                            checked = downloadWifiOnly,
                            accentColor = VividCyan,
                            onCheckedChange = onToggleDownloadWifiOnly
                        )

                        Spacer(modifier = Modifier.height(6.dp))
                        SettingsSubLabel("Download Quality")
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf("High", "Medium", "Low").forEach { q ->
                                LiquidGlassChip(
                                    selected = q.equals(downloadQuality, ignoreCase = true),
                                    onClick = { onSelectDownloadQuality(q) },
                                    label = q,
                                    accentColor = VividCyan,
                                    useLiveBackdrop = false,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        SettingsDivider()

                        SettingsSubLabel("Storage Breakdown")
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color.Black.copy(alpha = 0.20f))
                                .border(0.7.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(14.dp))
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            StorageStatRow("Downloaded Audio", formatSettingsBytes(offlineAudioBytes))
                            StorageStatRow("Offline Artwork", formatSettingsBytes(offlineArtworkBytes))
                            StorageStatRow("Stream Cache", formatSettingsBytes(currentCacheBytes))
                            StorageStatRow("Cached Lyrics", "$cachedLyricsCount tracks")
                        }

                        Spacer(modifier = Modifier.height(8.dp))
                        SettingsSubLabel("Stream Cache Limit")
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(256, 512, 1024).forEach { sizeMb ->
                                LiquidGlassChip(
                                    selected = sizeMb == maxCacheSizeMb,
                                    onClick = { onSelectMaxCacheSizeMb(sizeMb) },
                                    label = if (sizeMb >= 1024) "1 GB" else "$sizeMb MB",
                                    accentColor = VividCyan,
                                    useLiveBackdrop = false,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            LiquidGlassButton(
                                onClick = onClearCache,
                                text = "Clear Cache",
                                isPrimary = false,
                                accentColor = VividCyan,
                                useLiveBackdrop = false,
                                modifier = Modifier.weight(1f)
                            )
                            LiquidGlassButton(
                                onClick = { showDeleteDownloadsConfirm = true },
                                text = "Clear Downloads",
                                leadingIcon = Icons.Default.Delete,
                                leadingIconTint = Color(0xFFFF6B6B),
                                textColor = Color(0xFFFF6B6B),
                                isPrimary = false,
                                accentColor = Color(0xFFFF6B6B),
                                useLiveBackdrop = false,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Text(
                            text = "Clear Cache only clears temporary stream buffers and never deletes downloaded playlists or songs.",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextTertiary,
                            modifier = Modifier.padding(top = 6.dp)
                        )

                        SettingsDivider()

                        SettingsSubLabel("YouTube Music Account")
                        when (authState) {
                            is AuthState.LoggedOut -> {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text(
                                        text = "Sign in to sync your personal YouTube Music library and playlists.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextSecondary
                                    )
                                    LiquidGlassButton(
                                        onClick = onOpenLogin,
                                        text = "Sign In with YouTube Music",
                                        leadingIcon = Icons.Default.AccountCircle,
                                        isPrimary = true,
                                        accentColor = ElectricPurple,
                                        useLiveBackdrop = false,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                            is AuthState.LoggedIn -> {
                                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        if (!authState.profile.avatarUrl.isNullOrEmpty()) {
                                            AsyncImage(
                                                model = authState.profile.avatarUrl,
                                                contentDescription = authState.profile.name,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier
                                                    .size(44.dp)
                                                    .clip(CircleShape)
                                            )
                                        } else {
                                            Box(
                                                modifier = Modifier
                                                    .size(44.dp)
                                                    .clip(CircleShape)
                                                    .background(accentColor.copy(alpha = 0.25f))
                                                    .border(0.75.dp, Color.White.copy(alpha = 0.25f), CircleShape),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = authState.profile.name.take(1).uppercase(),
                                                    fontWeight = FontWeight.Bold,
                                                    color = Color.White,
                                                    fontSize = 18.sp
                                                )
                                            }
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = authState.profile.name,
                                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                                                color = TextPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            if (authState.profile.handle.isNotEmpty()) {
                                                Text(
                                                    text = authState.profile.handle,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = TextSecondary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        LiquidGlassButton(
                                            onClick = onSyncPlaylists,
                                            enabled = !isSyncingPlaylists,
                                            isLoading = isSyncingPlaylists,
                                            text = if (isSyncingPlaylists) "Syncing..." else "Sync Now",
                                            leadingIcon = if (!isSyncingPlaylists) VictusIcons.Sync else null,
                                            leadingIconTint = VividCyan,
                                            isPrimary = false,
                                            accentColor = VividCyan,
                                            useLiveBackdrop = false,
                                            modifier = Modifier.weight(1f)
                                        )
                                        LiquidGlassButton(
                                            onClick = onSignOut,
                                            text = "Sign Out",
                                            textColor = Color(0xFFFF6B6B),
                                            accentColor = Color(0xFFFF6B6B),
                                            useLiveBackdrop = false,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }

                                    GlassSwitchRow(
                                        title = "Auto-Sync YouTube Music Playlists",
                                        subtitle = "Sync playlists on startup and flush offline edits automatically",
                                        checked = autoSyncPlaylists,
                                        accentColor = VividCyan,
                                        onCheckedChange = onToggleAutoSyncPlaylists
                                    )

                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(Color.Black.copy(alpha = 0.20f))
                                            .border(0.7.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(12.dp))
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "Last synced: ${formatPlaylistSyncTimestamp(lastPlaylistSyncAt)}",
                                            color = TextSecondary,
                                            fontSize = 11.5.sp
                                        )
                                        if (pendingMutationCount > 0) {
                                            Text(
                                                text = "$pendingMutationCount pending",
                                                color = Color(0xFFFBBF24),
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    }
                                }
                            }
                            is AuthState.Expired -> {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = "Session expired — sign in again to refresh cloud playlists.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color(0xFFFF6B6B)
                                    )
                                    LiquidGlassButton(
                                        onClick = onOpenLogin,
                                        text = "Sign In Again",
                                        isPrimary = true,
                                        accentColor = Color(0xFFFF6B6B),
                                        useLiveBackdrop = false,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                            is AuthState.Checking -> {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = VividCyan
                                    )
                                    Text("Validating session...", color = TextSecondary, fontSize = 13.sp)
                                }
                            }
                        }

                        SettingsDivider()

                        SettingsSubLabel("Spotify")
                        SpotifySettingsSection(
                            spotifyAuthState = spotifyAuthState,
                            spotifyClientId = spotifyClientId,
                            spotifyRedirectUri = spotifyRedirectUri,
                            onSaveSpotifyClientId = onSaveSpotifyClientId,
                            onOpenSpotifyConnectLink = onOpenSpotifyConnectLink,
                            onOpenSpotifyAccountTab = onOpenSpotifyAccountTab,
                            onConnectSpotifyAccount = onConnectSpotifyAccount,
                            onDisconnectSpotifyAccount = onDisconnectSpotifyAccount,
                            onCopyRedirectUri = {
                                if (spotifyRedirectUri.isNotBlank()) {
                                    copyToClipboard(context, "Spotify Redirect URI", spotifyRedirectUri)
                                    onShowToastMessage("Spotify Redirect URI copied")
                                }
                            }
                        )

                        SettingsDivider()

                        SettingsSubLabel("Playlist Import & Export")
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            LiquidGlassButton(
                                onClick = onImportPlaylist,
                                text = "Import CSV/M3U8",
                                leadingIcon = VictusIcons.ImportPlaylist,
                                leadingIconTint = VividCyan,
                                fontSize = 12.sp,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                                useLiveBackdrop = false,
                                modifier = Modifier.weight(1f)
                            )
                            LiquidGlassButton(
                                onClick = onExportFavorites,
                                text = "Export Favorites",
                                leadingIcon = VictusIcons.ExportPlaylist,
                                leadingIconTint = accentColor,
                                fontSize = 12.sp,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                                useLiveBackdrop = false,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        LiquidGlassButton(
                            onClick = onExportDownloads,
                            text = "Export Offline Downloads",
                            leadingIcon = VictusIcons.ExportPlaylist,
                            leadingIconTint = TextPrimary,
                            fontSize = 12.sp,
                            useLiveBackdrop = false,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                // =========================================================
                // 5. ABOUT & CONTRIBUTIONS SECTION
                // =========================================================
                item(key = "section_about") {
                    GlassSettingsSectionCard(
                        title = "About",
                        subtitle = "App identity, engineering & contributors",
                        accentColor = accentColor
                    ) {
                        // App Identity Header Card
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color.Black.copy(alpha = 0.20f))
                                .border(
                                    width = 0.75.dp,
                                    brush = Brush.verticalGradient(
                                        listOf(
                                            Color.White.copy(alpha = 0.34f),
                                            Color.White.copy(alpha = 0.06f),
                                            Color.White.copy(alpha = 0.16f)
                                        )
                                    ),
                                    shape = RoundedCornerShape(16.dp)
                                )
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            // Clear glass rounded icon frame displaying Luma app icon
                            Box(
                                modifier = Modifier
                                    .size(58.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(Color.Black.copy(alpha = 0.24f))
                                    .border(
                                        width = 0.8.dp,
                                        brush = Brush.verticalGradient(
                                            listOf(
                                                Color.White.copy(alpha = 0.42f),
                                                Color.White.copy(alpha = 0.08f),
                                                accentColor.copy(alpha = 0.35f)
                                            )
                                        ),
                                        shape = RoundedCornerShape(16.dp)
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Image(
                                    painter = painterResource(id = R.drawable.ic_luma_logo),
                                    contentDescription = "Luma",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }

                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = "Luma",
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                                        color = Color.White
                                    )
                                    Box(
                                        modifier = Modifier
                                            .clip(Capsule())
                                            .background(accentColor.copy(alpha = 0.18f))
                                            .border(0.7.dp, accentColor.copy(alpha = 0.45f), Capsule())
                                            .padding(horizontal = 8.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = "v${BuildConfig.VERSION_NAME}",
                                            color = Color.White,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(
                                    text = "Crystal-clear Liquid Glass audiophile player powered by Media3 & 32-bit DSP",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        // Developer Credit Card
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color.Black.copy(alpha = 0.20f))
                                .border(0.75.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(14.dp))
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(CircleShape)
                                        .background(accentColor.copy(alpha = 0.18f))
                                        .border(0.75.dp, Color.White.copy(alpha = 0.28f), CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "V",
                                        color = Color.White,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 15.sp
                                    )
                                }
                                Column {
                                    Text(
                                        text = "Developer",
                                        fontSize = 11.sp,
                                        color = TextTertiary,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Text(
                                        text = "Vishwaneel",
                                        fontSize = 15.sp,
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }

                        SettingsDivider()

                        // Contributions -> Beta Testers Subsection
                        Text(
                            text = "Contributions",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = Color.White
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Beta Testers",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = VividCyan
                        )
                        Spacer(modifier = Modifier.height(10.dp))

                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            betaTestersList.chunked(2).forEach { rowTesters ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    rowTesters.forEach { tester ->
                                        Row(
                                            modifier = Modifier
                                                .weight(1f)
                                                .clip(RoundedCornerShape(14.dp))
                                                .background(Color.Black.copy(alpha = 0.20f))
                                                .border(
                                                    width = 0.75.dp,
                                                    brush = Brush.verticalGradient(
                                                        listOf(
                                                            Color.White.copy(alpha = 0.26f),
                                                            Color.White.copy(alpha = 0.05f),
                                                            Color.White.copy(alpha = 0.14f)
                                                        )
                                                    ),
                                                    shape = RoundedCornerShape(14.dp)
                                                )
                                                .padding(horizontal = 10.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(9.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(32.dp)
                                                    .clip(CircleShape)
                                                    .background(Color.Black.copy(alpha = 0.24f))
                                                    .border(
                                                        width = 0.75.dp,
                                                        color = Color.White.copy(alpha = 0.30f),
                                                        shape = CircleShape
                                                    ),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = tester.initials,
                                                    color = Color.White,
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                            Text(
                                                text = tester.name,
                                                color = TextPrimary,
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                                lineHeight = 15.sp,
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                    }
                                    if (rowTesters.size == 1) {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Floating Crystal-Clear Liquid Glass Top Header Bar (outside liquidBackdropSource)
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp)
                .onSizeChanged { headerHeightPx = it.height }
        ) {
            LiquidGlassSurface(
                modifier = Modifier.fillMaxWidth(),
                shape = remember { Capsule() },
                tintColor = Color.Unspecified,
                tintAlpha = 0f,
                blurRadius = 6.dp,
                refractionHeight = 16.dp,
                refractionAmount = 32.dp,
                surfaceLiftAlpha = 0.10f,
                elevation = 12.dp,
                backdrop = settingsBackdrop,
                hazeState = settingsHazeState
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LiquidGlassIconButton(
                        onClick = onBack,
                        size = 40.dp,
                        useLiveBackdrop = true,
                        backdrop = settingsBackdrop,
                        hazeState = settingsHazeState
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    Spacer(modifier = Modifier.width(12.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Settings",
                            style = TextStyle(
                                fontSize = 18.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White,
                                shadow = Shadow(Color.Black.copy(alpha = 0.55f), blurRadius = 4f)
                            )
                        )
                        Text(
                            text = "Liquid Glass · Audio · Library · About",
                            style = TextStyle(
                                fontSize = 11.sp,
                                color = Color.White.copy(alpha = 0.72f),
                                shadow = Shadow(Color.Black.copy(alpha = 0.45f), blurRadius = 3f)
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }

    if (showDeleteDownloadsConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteDownloadsConfirm = false },
            containerColor = DarkSurface,
            title = { Text("Clear Standalone Downloads?", color = TextPrimary) },
            text = {
                Text(
                    text = "This removes all individually downloaded songs from offline storage. Tracks inside Downloaded Playlists remain preserved.",
                    color = TextSecondary
                )
            },
            confirmButton = {
                LiquidGlassButton(
                    onClick = {
                        showDeleteDownloadsConfirm = false
                        onDeleteAllDownloads()
                    },
                    text = "Clear All",
                    isPrimary = true,
                    accentColor = Color(0xFFEF4444),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    minHeight = 36.dp,
                    useLiveBackdrop = false
                )
            },
            dismissButton = {
                LiquidGlassButton(
                    onClick = { showDeleteDownloadsConfirm = false },
                    text = "Cancel",
                    textColor = TextSecondary,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    minHeight = 36.dp,
                    useLiveBackdrop = false
                )
            }
        )
    }
}

@Composable
private fun GlassSettingsSectionCard(
    title: String,
    subtitle: String,
    accentColor: Color,
    content: @Composable ColumnScope.() -> Unit
) {
    val cardShape = remember { RoundedCornerShape(22.dp) }
    val rimBrush = remember(accentColor) {
        Brush.verticalGradient(
            listOf(
                Color.White.copy(alpha = 0.30f),
                Color.White.copy(alpha = 0.05f),
                Color.White.copy(alpha = 0.14f)
            )
        )
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(Color.Black.copy(alpha = 0.22f))
            .border(width = 0.75.dp, brush = rimBrush, shape = cardShape)
            .padding(16.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = Color.White
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary
        )
        Spacer(modifier = Modifier.height(14.dp))
        content()
    }
}

@Composable
private fun GlassSelectableCard(
    title: String,
    subtitle: String,
    selected: Boolean,
    accentColor: Color,
    onClick: () -> Unit
) {
    val hapticsEnabled = LocalHapticsEnabled.current
    val haptic = LocalHapticFeedback.current
    val cardShape = remember { RoundedCornerShape(14.dp) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(
                if (selected) accentColor.copy(alpha = 0.12f)
                else Color.Black.copy(alpha = 0.18f)
            )
            .border(
                width = if (selected) 0.9.dp else 0.7.dp,
                color = if (selected) accentColor.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.14f),
                shape = cardShape
            )
            .clickable {
                if (hapticsEnabled) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
                onClick()
            }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                ),
                color = if (selected) TextPrimary else TextSecondary
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = TextTertiary
            )
        }
        if (selected) {
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "Active",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = accentColor
            )
        }
    }
}

@Composable
private fun GlassSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    accentColor: Color,
    onCheckedChange: (Boolean) -> Unit
) {
    val hapticsEnabled = LocalHapticsEnabled.current
    val haptic = LocalHapticFeedback.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = TextPrimary
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = TextTertiary
            )
        }
        GlassSwitch(
            checked = checked,
            accentColor = accentColor,
            onCheckedChange = { next ->
                if (hapticsEnabled) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
                onCheckedChange(next)
            }
        )
    }
}

@Composable
private fun GlassSwitch(
    checked: Boolean,
    accentColor: Color,
    onCheckedChange: (Boolean) -> Unit
) {
    val trackColor by animateColorAsState(
        targetValue = if (checked) accentColor.copy(alpha = 0.28f) else Color.Black.copy(alpha = 0.28f),
        animationSpec = tween(200),
        label = "glassSwitchTrack"
    )
    val rimColor by animateColorAsState(
        targetValue = if (checked) accentColor.copy(alpha = 0.72f) else Color.White.copy(alpha = 0.22f),
        animationSpec = tween(200),
        label = "glassSwitchRim"
    )
    val thumbOffsetX by animateDpAsState(
        targetValue = if (checked) 20.dp else 2.dp,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "glassSwitchThumb"
    )
    val interactionSource = remember { MutableInteractionSource() }

    Box(
        modifier = Modifier
            .size(width = 48.dp, height = 28.dp)
            .clip(Capsule())
            .background(trackColor)
            .border(width = 0.85.dp, color = rimColor, shape = Capsule())
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = { onCheckedChange(!checked) }
            ),
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .offset(x = thumbOffsetX)
                .size(22.dp)
                .clip(CircleShape)
                .background(if (checked) Color.White else Color.White.copy(alpha = 0.78f))
                .border(0.7.dp, Color.White.copy(alpha = 0.55f), CircleShape)
        )
    }
}

@Composable
private fun SettingsSubLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
        color = VividCyan,
        modifier = Modifier.padding(bottom = 8.dp)
    )
}

@Composable
private fun SettingsDivider() {
    HorizontalDivider(
        color = Color.White.copy(alpha = 0.08f),
        thickness = 0.75.dp,
        modifier = Modifier.padding(vertical = 12.dp)
    )
}

@Composable
private fun StorageStatRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary
        )
        Text(
            text = value,
            style = TabularNumericStyle.copy(fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold),
            color = TextPrimary
        )
    }
}

private fun formatSettingsBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 MB"
    val mb = bytes.toDouble() / (1024 * 1024)
    return when {
        mb < 1.0 -> "%.1f KB".format(bytes.toDouble() / 1024)
        mb >= 1024.0 -> "%.2f GB".format(mb / 1024.0)
        else -> "%.1f MB".format(mb)
    }
}

private fun formatPlaylistSyncTimestamp(timestampMs: Long): String {
    if (timestampMs <= 0L) return "Never"
    val diffMs = (System.currentTimeMillis() - timestampMs).coerceAtLeast(0L)
    val mins = diffMs / 60_000L
    val hours = mins / 60L
    val days = hours / 24L
    return when {
        mins < 1L -> "Just now"
        mins < 60L -> "${mins}m ago"
        hours < 24L -> "${hours}h ago"
        else -> "${days}d ago"
    }
}

@Composable
private fun SpotifySettingsSection(
    spotifyAuthState: SpotifyAuthState,
    spotifyClientId: String,
    spotifyRedirectUri: String,
    onSaveSpotifyClientId: (String) -> Unit,
    onOpenSpotifyConnectLink: () -> Unit,
    onOpenSpotifyAccountTab: () -> Unit,
    onConnectSpotifyAccount: () -> Unit,
    onDisconnectSpotifyAccount: () -> Unit,
    onCopyRedirectUri: () -> Unit
) {
    val spotifyGreen = Color(0xFF1DB954)
    var showClientIdConfig by remember { mutableStateOf(false) }
    var clientIdInput by remember(spotifyClientId) { mutableStateOf(spotifyClientId) }

    when (spotifyAuthState) {
        is SpotifyAuthState.Connected -> {
            val profile = spotifyAuthState.profile
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (!profile?.avatarUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = profile?.avatarUrl,
                            contentDescription = profile?.displayName,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(42.dp)
                                .clip(CircleShape)
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(CircleShape)
                                .background(spotifyGreen.copy(alpha = 0.24f))
                                .border(0.75.dp, spotifyGreen.copy(alpha = 0.50f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = (profile?.displayName?.take(1) ?: "S").uppercase(),
                                fontWeight = FontWeight.Bold,
                                color = spotifyGreen,
                                fontSize = 17.sp
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = profile?.displayName ?: "Spotify Account",
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Connected • OAuth PKCE",
                            style = MaterialTheme.typography.bodySmall,
                            color = spotifyGreen
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    LiquidGlassButton(
                        onClick = onOpenSpotifyAccountTab,
                        text = "Sync Playlists",
                        leadingIcon = VictusIcons.Sync,
                        leadingIconTint = spotifyGreen,
                        accentColor = spotifyGreen,
                        fontSize = 12.sp,
                        useLiveBackdrop = false,
                        modifier = Modifier.weight(1f)
                    )
                    LiquidGlassButton(
                        onClick = onDisconnectSpotifyAccount,
                        text = "Disconnect",
                        textColor = Color(0xFFFF6B6B),
                        accentColor = Color(0xFFFF6B6B),
                        fontSize = 12.sp,
                        useLiveBackdrop = false,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        is SpotifyAuthState.LoggedOut,
        is SpotifyAuthState.Connecting -> {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Import public Spotify playlists with a link, or connect your Spotify account for private playlists & Liked Songs.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    LiquidGlassButton(
                        onClick = onOpenSpotifyConnectLink,
                        text = "Import via Link",
                        leadingIcon = VictusIcons.ImportPlaylist,
                        leadingIconTint = spotifyGreen,
                        accentColor = spotifyGreen,
                        fontSize = 12.sp,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 9.dp),
                        useLiveBackdrop = false,
                        modifier = Modifier.weight(1f)
                    )
                    LiquidGlassButton(
                        onClick = {
                            if (spotifyClientId.isNotBlank()) {
                                onConnectSpotifyAccount()
                            } else {
                                onOpenSpotifyAccountTab()
                            }
                        },
                        text = "Connect Spotify",
                        isPrimary = true,
                        accentColor = spotifyGreen,
                        fontSize = 12.sp,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 9.dp),
                        useLiveBackdrop = false,
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { showClientIdConfig = !showClientIdConfig }
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (spotifyClientId.isBlank()) {
                            "Configure Spotify Client ID & Redirect URI"
                        } else {
                            "Client ID configured • Tap to edit"
                        },
                        fontSize = 12.sp,
                        color = VividCyan,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = if (showClientIdConfig) "Hide" else "Setup",
                        fontSize = 11.5.sp,
                        color = TextSecondary
                    )
                }

                if (showClientIdConfig) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.Black.copy(alpha = 0.22f))
                            .border(0.7.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(12.dp))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Redirect URI (add in Spotify Developer Dashboard):",
                            fontSize = 11.5.sp,
                            color = TextSecondary
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = spotifyRedirectUri,
                                fontSize = 11.sp,
                                color = VividCyan,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            LiquidGlassButton(
                                onClick = onCopyRedirectUri,
                                text = "Copy",
                                accentColor = VividCyan,
                                fontSize = 11.sp,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp),
                                minHeight = 28.dp,
                                useLiveBackdrop = false
                            )
                        }
                        OutlinedTextField(
                            value = clientIdInput,
                            onValueChange = { clientIdInput = it },
                            label = { Text("Spotify Client ID", color = TextSecondary, fontSize = 12.sp) },
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = spotifyGreen,
                                unfocusedBorderColor = Color.White.copy(alpha = 0.16f),
                                focusedTextColor = TextPrimary,
                                unfocusedTextColor = TextPrimary,
                                cursorColor = spotifyGreen
                            ),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        LiquidGlassButton(
                            onClick = { onSaveSpotifyClientId(clientIdInput) },
                            text = "Save Client ID",
                            enabled = clientIdInput.trim().isNotBlank(),
                            accentColor = spotifyGreen,
                            fontSize = 12.sp,
                            minHeight = 34.dp,
                            useLiveBackdrop = false,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    }
}
