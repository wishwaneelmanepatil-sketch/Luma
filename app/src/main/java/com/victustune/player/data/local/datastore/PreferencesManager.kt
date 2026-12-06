package com.victustune.player.data.local.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import com.victustune.player.data.audio.EqPresets
import com.victustune.player.data.audio.EqSettings
import com.victustune.player.data.audio.SoundStudioSettings
import com.victustune.player.data.audio.SpatialAudioSettings
import com.victustune.player.data.audio.SpatialPreset
import com.victustune.player.data.model.AppearancePreferences
import com.victustune.player.data.model.AudioQuality
import com.victustune.player.data.model.FluidMotionSpeed
import com.victustune.player.data.model.GlassRefractionIntensity
import com.victustune.player.data.model.LiquidGlassMode
import com.victustune.player.data.model.LyricsAlignmentOption
import com.victustune.player.data.model.LyricsFontSizePreset
import com.victustune.player.data.model.RepeatMode
import com.victustune.player.data.model.SliderColorMode
import com.victustune.player.data.model.SliderPreferences
import com.victustune.player.data.model.SliderStyle
import com.victustune.player.data.model.WidgetTransparencyMode
import com.victustune.player.ui.widget.MusicWidgetUpdater
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "victustune_settings")

enum class SortOption {
    TITLE,
    ARTIST,
    DATE_ADDED,
    DURATION
}

class PreferencesManager(private val context: Context) {

    private object PreferencesKeys {
        val SHUFFLE = booleanPreferencesKey("shuffle_mode")
        val REPEAT = stringPreferencesKey("repeat_mode")
        val SORT_OPTION = stringPreferencesKey("sort_option")
        val EQ_ENABLED = booleanPreferencesKey("eq_enabled")
        val EQ_PRESET = stringPreferencesKey("eq_preset")
        val EQ_BANDS = stringPreferencesKey("eq_bands")
        val SLEEP_TIMER_END = longPreferencesKey("sleep_timer_end")
        val AUDIO_QUALITY = stringPreferencesKey("audio_quality")
        val MAX_CACHE_SIZE_MB = intPreferencesKey("max_cache_size_mb")
        val DOWNLOAD_QUALITY = stringPreferencesKey("download_quality")
        val DOWNLOAD_WIFI_ONLY = booleanPreferencesKey("download_wifi_only")
        val SLIDER_STYLE = stringPreferencesKey("slider_style")
        val SLIDER_COLOR_MODE = stringPreferencesKey("slider_color_mode")
        val SHOW_SLIDER_THUMB = booleanPreferencesKey("show_slider_thumb")
        val LIQUID_GLASS_MODE = stringPreferencesKey("liquid_glass_mode")
        val SPATIAL_ENABLED = booleanPreferencesKey("spatial_enabled")
        val SPATIAL_PRESET = stringPreferencesKey("spatial_preset")
        val SPATIAL_WIDTH = floatPreferencesKey("spatial_width")
        val SPATIAL_CROSSFEED = floatPreferencesKey("spatial_crossfeed")
        val SPATIAL_ROOM_DEPTH = floatPreferencesKey("spatial_room_depth")
        val SPATIAL_AUTO_BYPASS_SPEAKER = booleanPreferencesKey("spatial_auto_bypass_speaker")
        val SPATIAL_BIT_PERFECT_USB = booleanPreferencesKey("spatial_bit_perfect_usb")
        val EQ_10_ENABLED = booleanPreferencesKey("eq10_enabled")
        val EQ_10_PRESET_ID = stringPreferencesKey("eq10_preset_id")
        val EQ_10_BANDS = stringPreferencesKey("eq10_bands")
        val LOUDNESS_NORM_ENABLED = booleanPreferencesKey("loudness_norm_enabled")
        val CROSSFADE_SECONDS = intPreferencesKey("crossfade_seconds")
        val CELLULAR_DATA_SAVER = booleanPreferencesKey("cellular_data_saver")
        val GLASS_INTENSITY = stringPreferencesKey("glass_intensity")
        val DYNAMIC_ALBUM_COLORS = booleanPreferencesKey("dynamic_album_colors")
        val FALLBACK_ACCENT_ARGB = longPreferencesKey("fallback_accent_argb")
        val FLUID_BG_ENABLED = booleanPreferencesKey("fluid_bg_enabled")
        val FLUID_MOTION_SPEED = stringPreferencesKey("fluid_motion_speed")
        val SHOW_DOCK_LABELS = booleanPreferencesKey("show_dock_labels")
        val COMPACT_MINI_PLAYER = booleanPreferencesKey("compact_mini_player")
        val HAPTIC_FEEDBACK_ENABLED = booleanPreferencesKey("haptic_feedback_enabled")
        val LYRICS_DEPTH_BLUR = booleanPreferencesKey("lyrics_depth_blur")
        val LYRICS_FONT_SIZE = stringPreferencesKey("lyrics_font_size")
        val LYRICS_ALIGNMENT = stringPreferencesKey("lyrics_alignment")
        val WIDGET_TRANSPARENCY_MODE = stringPreferencesKey("widget_transparency_mode")
        val WIDGET_SHOW_LYRICS = booleanPreferencesKey("widget_show_lyrics")
        val AUTO_SYNC_PLAYLISTS = booleanPreferencesKey("auto_sync_playlists")
        val LAST_PLAYLIST_SYNC_AT = longPreferencesKey("last_playlist_sync_at")
    }

    val downloadQualityFlow: Flow<String> = context.dataStore.data.map { preferences ->
        preferences[PreferencesKeys.DOWNLOAD_QUALITY] ?: "High"
    }

    suspend fun setDownloadQuality(quality: String) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.DOWNLOAD_QUALITY] = quality
        }
    }

    val downloadWifiOnlyFlow: Flow<Boolean> = context.dataStore.data.map { preferences ->
        preferences[PreferencesKeys.DOWNLOAD_WIFI_ONLY] ?: false
    }

    suspend fun setDownloadWifiOnly(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.DOWNLOAD_WIFI_ONLY] = enabled
        }
    }

    val audioQualityFlow: Flow<AudioQuality> = context.dataStore.data.map { preferences ->
        val name = preferences[PreferencesKeys.AUDIO_QUALITY] ?: AudioQuality.AUTO.name
        try {
            AudioQuality.valueOf(name)
        } catch (e: Exception) {
            AudioQuality.AUTO
        }
    }

    suspend fun setAudioQuality(quality: AudioQuality) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.AUDIO_QUALITY] = quality.name
        }
    }

    val maxCacheSizeMbFlow: Flow<Int> = context.dataStore.data.map { preferences ->
        preferences[PreferencesKeys.MAX_CACHE_SIZE_MB] ?: 512
    }

    suspend fun setMaxCacheSizeMb(sizeMb: Int) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.MAX_CACHE_SIZE_MB] = sizeMb
        }
    }

    val shuffleFlow: Flow<Boolean> = context.dataStore.data.map { preferences ->
        preferences[PreferencesKeys.SHUFFLE] ?: false
    }

    suspend fun setShuffle(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.SHUFFLE] = enabled
        }
    }

    val repeatModeFlow: Flow<RepeatMode> = context.dataStore.data.map { preferences ->
        val name = preferences[PreferencesKeys.REPEAT] ?: RepeatMode.OFF.name
        try {
            RepeatMode.valueOf(name)
        } catch (e: Exception) {
            RepeatMode.OFF
        }
    }

    suspend fun setRepeatMode(mode: RepeatMode) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.REPEAT] = mode.name
        }
    }

    val sortOptionFlow: Flow<SortOption> = context.dataStore.data.map { preferences ->
        val name = preferences[PreferencesKeys.SORT_OPTION] ?: SortOption.TITLE.name
        try {
            SortOption.valueOf(name)
        } catch (e: Exception) {
            SortOption.TITLE
        }
    }

    suspend fun setSortOption(option: SortOption) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.SORT_OPTION] = option.name
        }
    }

    val equalizerEnabledFlow: Flow<Boolean> = context.dataStore.data.map { preferences ->
        preferences[PreferencesKeys.EQ_ENABLED] ?: false
    }

    suspend fun setEqualizerEnabled(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.EQ_ENABLED] = enabled
        }
    }

    val equalizerPresetFlow: Flow<String> = context.dataStore.data.map { preferences ->
        preferences[PreferencesKeys.EQ_PRESET] ?: "Flat"
    }

    suspend fun setEqualizerPreset(presetName: String) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.EQ_PRESET] = presetName
        }
    }

    val equalizerBandsFlow: Flow<List<Int>> = context.dataStore.data.map { preferences ->
        val raw = preferences[PreferencesKeys.EQ_BANDS] ?: "0,0,0,0,0"
        raw.split(",").mapNotNull { it.trim().toIntOrNull() }.takeIf { it.size == 5 } ?: listOf(0, 0, 0, 0, 0)
    }

    suspend fun setEqualizerBands(bands: List<Int>) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.EQ_BANDS] = bands.joinToString(",")
        }
    }

    val sliderPreferencesFlow: Flow<SliderPreferences> = context.dataStore.data.map { preferences ->
        val styleName = preferences[PreferencesKeys.SLIDER_STYLE] ?: SliderStyle.WAVEFORM.name
        val style = try {
            SliderStyle.valueOf(styleName)
        } catch (_: Exception) {
            SliderStyle.WAVEFORM
        }

        val modeName = preferences[PreferencesKeys.SLIDER_COLOR_MODE] ?: SliderColorMode.DYNAMIC.name
        val colorMode = try {
            SliderColorMode.valueOf(modeName)
        } catch (_: Exception) {
            SliderColorMode.DYNAMIC
        }

        val showThumb = preferences[PreferencesKeys.SHOW_SLIDER_THUMB] ?: true
        SliderPreferences(
            style = style,
            colorMode = colorMode,
            showThumb = showThumb
        )
    }

    suspend fun setSliderStyle(style: SliderStyle) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.SLIDER_STYLE] = style.name
        }
    }

    suspend fun setSliderColorMode(mode: SliderColorMode) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.SLIDER_COLOR_MODE] = mode.name
        }
    }

    suspend fun setShowSliderThumb(show: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.SHOW_SLIDER_THUMB] = show
        }
    }

    val liquidGlassModeFlow: Flow<LiquidGlassMode> = context.dataStore.data.map { preferences ->
        val raw = preferences[PreferencesKeys.LIQUID_GLASS_MODE] ?: LiquidGlassMode.CLEAR.name
        try {
            LiquidGlassMode.valueOf(raw)
        } catch (_: Exception) {
            LiquidGlassMode.CLEAR
        }
    }

    suspend fun setLiquidGlassMode(mode: LiquidGlassMode) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.LIQUID_GLASS_MODE] = mode.name
        }
    }

    val spatialSettingsFlow: Flow<SpatialAudioSettings> = context.dataStore.data.map { preferences ->
        val enabled = preferences[PreferencesKeys.SPATIAL_ENABLED] ?: false
        val presetName = preferences[PreferencesKeys.SPATIAL_PRESET] ?: SpatialPreset.NATURAL_STAGE.name
        val preset = try {
            SpatialPreset.valueOf(presetName)
        } catch (_: Exception) {
            SpatialPreset.NATURAL_STAGE
        }
        val width = preferences[PreferencesKeys.SPATIAL_WIDTH] ?: preset.width
        val crossfeed = preferences[PreferencesKeys.SPATIAL_CROSSFEED] ?: preset.crossfeed
        val roomDepth = preferences[PreferencesKeys.SPATIAL_ROOM_DEPTH] ?: preset.roomDepth
        val autoBypass = preferences[PreferencesKeys.SPATIAL_AUTO_BYPASS_SPEAKER] ?: true
        val bitPerfectUsb = preferences[PreferencesKeys.SPATIAL_BIT_PERFECT_USB] ?: false

        SpatialAudioSettings(
            enabled = enabled,
            preset = preset,
            width = width,
            crossfeed = crossfeed,
            roomDepth = roomDepth,
            autoBypassOnSpeaker = autoBypass,
            bitPerfectUsb = bitPerfectUsb
        ).sanitized()
    }

    suspend fun setSpatialEnabled(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.SPATIAL_ENABLED] = enabled
            if (enabled) {
                val currentName = preferences[PreferencesKeys.SPATIAL_PRESET]
                if (currentName == null || currentName == SpatialPreset.OFF.name) {
                    val def = SpatialPreset.NATURAL_STAGE
                    preferences[PreferencesKeys.SPATIAL_PRESET] = def.name
                    preferences[PreferencesKeys.SPATIAL_WIDTH] = def.width
                    preferences[PreferencesKeys.SPATIAL_CROSSFEED] = def.crossfeed
                    preferences[PreferencesKeys.SPATIAL_ROOM_DEPTH] = def.roomDepth
                }
            }
        }
    }

    suspend fun selectSpatialPreset(preset: SpatialPreset) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.SPATIAL_PRESET] = preset.name
            if (preset == SpatialPreset.OFF) {
                preferences[PreferencesKeys.SPATIAL_ENABLED] = false
            } else {
                preferences[PreferencesKeys.SPATIAL_ENABLED] = true
                if (preset != SpatialPreset.CUSTOM) {
                    preferences[PreferencesKeys.SPATIAL_WIDTH] = preset.width
                    preferences[PreferencesKeys.SPATIAL_CROSSFEED] = preset.crossfeed
                    preferences[PreferencesKeys.SPATIAL_ROOM_DEPTH] = preset.roomDepth
                }
            }
        }
    }

    suspend fun updateCustomSpatialParams(
        width: Float,
        crossfeed: Float,
        roomDepth: Float
    ) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.SPATIAL_ENABLED] = true
            preferences[PreferencesKeys.SPATIAL_PRESET] = SpatialPreset.CUSTOM.name
            preferences[PreferencesKeys.SPATIAL_WIDTH] = width.coerceIn(0f, 1f)
            preferences[PreferencesKeys.SPATIAL_CROSSFEED] = crossfeed.coerceIn(0f, 1f)
            preferences[PreferencesKeys.SPATIAL_ROOM_DEPTH] = roomDepth.coerceIn(0f, 1f)
        }
    }

    suspend fun setAutoBypassOnSpeaker(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.SPATIAL_AUTO_BYPASS_SPEAKER] = enabled
        }
    }

    suspend fun setBitPerfectUsb(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.SPATIAL_BIT_PERFECT_USB] = enabled
        }
    }

    val soundStudioSettingsFlow: Flow<SoundStudioSettings> = context.dataStore.data.map { preferences ->
        val eqEnabled = preferences[PreferencesKeys.EQ_10_ENABLED] ?: false
        val presetId = preferences[PreferencesKeys.EQ_10_PRESET_ID] ?: "flat"
        val rawBands = preferences[PreferencesKeys.EQ_10_BANDS]
        val parsedBands = rawBands?.split(",")
            ?.mapNotNull { it.trim().toFloatOrNull() }
            ?.takeIf { it.size == EqPresets.BAND_COUNT }
            ?: (EqPresets.findById(presetId)?.bandsDb ?: EqPresets.FLAT_BANDS)

        val loudnessEnabled = preferences[PreferencesKeys.LOUDNESS_NORM_ENABLED] ?: true
        val crossfadeSec = (preferences[PreferencesKeys.CROSSFADE_SECONDS] ?: 0).coerceIn(0, 12)
        val dataSaver = preferences[PreferencesKeys.CELLULAR_DATA_SAVER] ?: false

        SoundStudioSettings(
            eqSettings = EqSettings(
                enabled = eqEnabled,
                presetId = presetId,
                bandsDb = parsedBands
            ).sanitized(),
            loudnessNormalizationEnabled = loudnessEnabled,
            crossfadeSeconds = crossfadeSec,
            cellularDataSaver = dataSaver
        )
    }

    suspend fun setEq10Enabled(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.EQ_10_ENABLED] = enabled
        }
    }

    suspend fun selectEq10Preset(presetId: String) {
        val profile = EqPresets.findById(presetId) ?: EqPresets.generalProfiles.first()
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.EQ_10_ENABLED] = profile.id != "flat" ||
                (preferences[PreferencesKeys.EQ_10_ENABLED] ?: false)
            preferences[PreferencesKeys.EQ_10_PRESET_ID] = profile.id
            preferences[PreferencesKeys.EQ_10_BANDS] = profile.bandsDb.joinToString(",")
        }
    }

    suspend fun setEq10CustomBands(bandsDb: List<Float>) {
        val sanitized = if (bandsDb.size == EqPresets.BAND_COUNT) {
            bandsDb.map { it.coerceIn(EqPresets.MIN_GAIN_DB, EqPresets.MAX_GAIN_DB) }
        } else {
            EqPresets.FLAT_BANDS
        }
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.EQ_10_ENABLED] = true
            preferences[PreferencesKeys.EQ_10_PRESET_ID] = EqPresets.CUSTOM_ID
            preferences[PreferencesKeys.EQ_10_BANDS] = sanitized.joinToString(",")
        }
    }

    suspend fun resetEq10ToFlat() {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.EQ_10_PRESET_ID] = "flat"
            preferences[PreferencesKeys.EQ_10_BANDS] = EqPresets.FLAT_BANDS.joinToString(",")
        }
    }

    suspend fun setLoudnessNormalizationEnabled(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.LOUDNESS_NORM_ENABLED] = enabled
        }
    }

    suspend fun setCrossfadeSeconds(seconds: Int) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.CROSSFADE_SECONDS] = seconds.coerceIn(0, 12)
        }
    }

    suspend fun setCellularDataSaver(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.CELLULAR_DATA_SAVER] = enabled
        }
    }

    val appearancePreferencesFlow: Flow<AppearancePreferences> = context.dataStore.data.map { preferences ->
        val mode = try {
            LiquidGlassMode.valueOf(preferences[PreferencesKeys.LIQUID_GLASS_MODE] ?: LiquidGlassMode.CLEAR.name)
        } catch (_: Exception) {
            LiquidGlassMode.CLEAR
        }
        val intensity = try {
            GlassRefractionIntensity.valueOf(
                preferences[PreferencesKeys.GLASS_INTENSITY] ?: GlassRefractionIntensity.BALANCED.name
            )
        } catch (_: Exception) {
            GlassRefractionIntensity.BALANCED
        }
        val speed = try {
            FluidMotionSpeed.valueOf(
                preferences[PreferencesKeys.FLUID_MOTION_SPEED] ?: FluidMotionSpeed.NORMAL.name
            )
        } catch (_: Exception) {
            FluidMotionSpeed.NORMAL
        }
        val fontSize = try {
            LyricsFontSizePreset.valueOf(
                preferences[PreferencesKeys.LYRICS_FONT_SIZE] ?: LyricsFontSizePreset.DEFAULT.name
            )
        } catch (_: Exception) {
            LyricsFontSizePreset.DEFAULT
        }
        val alignment = try {
            LyricsAlignmentOption.valueOf(
                preferences[PreferencesKeys.LYRICS_ALIGNMENT] ?: LyricsAlignmentOption.LEFT.name
            )
        } catch (_: Exception) {
            LyricsAlignmentOption.LEFT
        }
        val widgetMode = try {
            WidgetTransparencyMode.valueOf(
                preferences[PreferencesKeys.WIDGET_TRANSPARENCY_MODE] ?: WidgetTransparencyMode.ULTRA_CLEAR.name
            )
        } catch (_: Exception) {
            WidgetTransparencyMode.ULTRA_CLEAR
        }

        AppearancePreferences(
            liquidGlassMode = mode,
            glassIntensity = intensity,
            dynamicAlbumColors = preferences[PreferencesKeys.DYNAMIC_ALBUM_COLORS] ?: true,
            fallbackAccentArgb = preferences[PreferencesKeys.FALLBACK_ACCENT_ARGB] ?: 0xFF7C3AEDL,
            fluidBackgroundEnabled = preferences[PreferencesKeys.FLUID_BG_ENABLED] ?: true,
            fluidMotionSpeed = speed,
            showDockLabels = preferences[PreferencesKeys.SHOW_DOCK_LABELS] ?: true,
            compactMiniPlayer = preferences[PreferencesKeys.COMPACT_MINI_PLAYER] ?: false,
            hapticFeedbackEnabled = preferences[PreferencesKeys.HAPTIC_FEEDBACK_ENABLED] ?: true,
            lyricsDepthBlurEnabled = preferences[PreferencesKeys.LYRICS_DEPTH_BLUR] ?: true,
            lyricsFontSize = fontSize,
            lyricsAlignment = alignment,
            widgetTransparencyMode = widgetMode,
            widgetShowLyrics = preferences[PreferencesKeys.WIDGET_SHOW_LYRICS] ?: true
        )
    }

    suspend fun setGlassIntensity(intensity: GlassRefractionIntensity) {
        context.dataStore.edit { it[PreferencesKeys.GLASS_INTENSITY] = intensity.name }
    }

    suspend fun setDynamicAlbumColors(enabled: Boolean) {
        context.dataStore.edit { it[PreferencesKeys.DYNAMIC_ALBUM_COLORS] = enabled }
    }

    suspend fun setFallbackAccentArgb(argb: Long) {
        context.dataStore.edit { it[PreferencesKeys.FALLBACK_ACCENT_ARGB] = argb }
    }

    suspend fun setFluidBackgroundEnabled(enabled: Boolean) {
        context.dataStore.edit { it[PreferencesKeys.FLUID_BG_ENABLED] = enabled }
    }

    suspend fun setFluidMotionSpeed(speed: FluidMotionSpeed) {
        context.dataStore.edit { it[PreferencesKeys.FLUID_MOTION_SPEED] = speed.name }
    }

    suspend fun setShowDockLabels(show: Boolean) {
        context.dataStore.edit { it[PreferencesKeys.SHOW_DOCK_LABELS] = show }
    }

    suspend fun setCompactMiniPlayer(compact: Boolean) {
        context.dataStore.edit { it[PreferencesKeys.COMPACT_MINI_PLAYER] = compact }
    }

    suspend fun setHapticFeedbackEnabled(enabled: Boolean) {
        context.dataStore.edit { it[PreferencesKeys.HAPTIC_FEEDBACK_ENABLED] = enabled }
    }

    suspend fun setLyricsDepthBlurEnabled(enabled: Boolean) {
        context.dataStore.edit { it[PreferencesKeys.LYRICS_DEPTH_BLUR] = enabled }
    }

    suspend fun setLyricsFontSize(size: LyricsFontSizePreset) {
        context.dataStore.edit { it[PreferencesKeys.LYRICS_FONT_SIZE] = size.name }
    }

    suspend fun setLyricsAlignment(alignment: LyricsAlignmentOption) {
        context.dataStore.edit { it[PreferencesKeys.LYRICS_ALIGNMENT] = alignment.name }
    }

    suspend fun setWidgetTransparencyMode(mode: WidgetTransparencyMode) {
        var showLyrics = true
        context.dataStore.edit { prefs ->
            prefs[PreferencesKeys.WIDGET_TRANSPARENCY_MODE] = mode.name
            showLyrics = prefs[PreferencesKeys.WIDGET_SHOW_LYRICS] ?: true
        }
        MusicWidgetUpdater.syncPreferences(context.applicationContext, mode, showLyrics)
    }

    suspend fun setWidgetShowLyrics(enabled: Boolean) {
        var mode = WidgetTransparencyMode.ULTRA_CLEAR
        context.dataStore.edit { prefs ->
            prefs[PreferencesKeys.WIDGET_SHOW_LYRICS] = enabled
            mode = try {
                WidgetTransparencyMode.valueOf(
                    prefs[PreferencesKeys.WIDGET_TRANSPARENCY_MODE] ?: WidgetTransparencyMode.ULTRA_CLEAR.name
                )
            } catch (_: Exception) {
                WidgetTransparencyMode.ULTRA_CLEAR
            }
        }
        MusicWidgetUpdater.syncPreferences(context.applicationContext, mode, enabled)
    }

    val autoSyncPlaylistsFlow: Flow<Boolean> = context.dataStore.data.map { preferences ->
        preferences[PreferencesKeys.AUTO_SYNC_PLAYLISTS] ?: true
    }

    suspend fun setAutoSyncPlaylists(enabled: Boolean) {
        context.dataStore.edit { it[PreferencesKeys.AUTO_SYNC_PLAYLISTS] = enabled }
    }

    val lastPlaylistSyncAtFlow: Flow<Long> = context.dataStore.data.map { preferences ->
        preferences[PreferencesKeys.LAST_PLAYLIST_SYNC_AT] ?: 0L
    }

    suspend fun setLastPlaylistSyncAt(timestampMs: Long) {
        context.dataStore.edit { it[PreferencesKeys.LAST_PLAYLIST_SYNC_AT] = timestampMs }
    }
}
