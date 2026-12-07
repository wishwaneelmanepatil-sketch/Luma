# GEMINI.md — Luma Architecture & Engineering Guide

> **App Name:** Luma (formerly *Victus Tune Liquid*)
> **Current Version:** `1.2` (`versionCode = 8`)
> **Repository:** `wishwaneelmanepatil-sketch/Luma` (`main`)
> **Namespace / Application ID:** `namespace = "com.victustune.player"`, `applicationId = "com.victustune.liquid"` (debug uses `.debug` suffix so it installs alongside release builds without uninstalling)

---

## 1. Identity & Compatibility Invariants

- **Keep existing internal identifiers intact** so user upgrades preserve Room playlists, offline downloads, settings, and YouTube Music sessions:
  - `applicationId`: `"com.victustune.liquid"` (`app/build.gradle.kts`)
  - Room database name: `"victustune_database"` (`VictusTuneDatabase.kt`, currently **`version = 12`**)
  - DataStore preferences name: `"victustune_settings"` (`PreferencesManager.kt`)
  - Crypto fallback key in `CryptoManager.kt`: `"VictusTuneStaticSecKeyFallback12"` (do not alter; used for stored cookie decryption)
- **Icons & Logo:** `#1D222F` background (`res/drawable/ic_launcher_background.xml`), white emblem (`res/drawable-nodpi/ic_launcher_foreground.png`, `res/drawable-nodpi/ic_luma_logo.png`), and `mipmap-{mdpi,hdpi,xhdpi,xxhdpi,xxxhdpi}/ic_launcher*.png`.
- **APK Distribution & In-Place Updates Only (Provide Release APK After Every Update):** After every code update, always build and provide an **in-place update APK** directly to the user in chat (`[Luma APK](/abs/path/to/apk)` on its own line) — **never** distribute a `.debug` (`com.victustune.liquid.debug`) APK that installs as a separate/new app. Always build the signed release APK (`./gradlew assembleRelease`, outputting `app/build/outputs/apk/release/app-release.apk` with `applicationId = "com.victustune.liquid"` signed via `~/.android/luma-keystore.properties`, `keystore.properties`, or `LUMA_KEYSTORE_*` env vars) and bump `versionCode` when shipping updates. If the release keystore is unavailable in the current environment, stop and ask the user for it instead of falling back to a side-by-side debug APK.
- **Lint note:** `app/build.gradle.kts` disables `"NullSafeMutableLiveData"` inside `android.lint` to avoid an AGP 8.7.2 / Lifecycle Kotlin Analysis API crash during `lintVitalAnalyzeRelease`. Keep keystore paths/secrets out of git (`~/.android/luma-keystore.properties`).

---

## 2. Core Architecture

- **DI & Lifecycle (`VictusTuneApp.kt`):** Manual `AppContainer` singleton holding OkHttp, `InnerTubeClient`, `StreamResolver` (NewPipeExtractor + best-quality Opus/AAC selector), `AuthManager`, `VictusTuneDatabase`, `PreferencesManager`, `DownloadRepository`, `PlaylistDownloadManager`, `PlaylistSyncRepository`, `SpotifyLinkImporter`, `SpotifyAuthManager`, `SpotifyApiClient`, `SpotifyTrackMatcher`, `SpotifyPlaylistRepository`, `LyricsRepository`, `RecapRepository`, `SpatialAudioController`, `EqAudioController`, `LoudnessNormalizer`, and `MusicController`.
- **Navigation (`ui/screens/MainScreen.kt`):** Custom `SubScreen` sealed hierarchy (`Main`, `Search`, `Equalizer`, `Settings`, `Login`, `Recap`, `AlbumDetail`, `ArtistDetail`, `PlaylistDetail`, `DownloadedPlaylistDetail`, `FavoritesDetail`, `RemoteDetail`) managed with `backStack = remember { mutableStateListOf<SubScreen>() }`, `AnimatedContent`, and prioritized `BackHandler` stack (no `NavHost` used).
  - Full-screen destinations (`SubScreen.Settings`, `SubScreen.Login`, `SubScreen.Recap`) and `isNowPlayingExpanded` hide `FloatingMacDock` and `MiniPlayer` cleanly.
- **Database Schema (`VictusTuneDatabase` v12):**
  - Migrations: `MIGRATION_6_7` (`lyrics_cache`), `MIGRATION_7_8` (`downloaded_playlists`, `downloaded_playlist_tracks`, extended `downloaded_tracks`), `MIGRATION_8_9` (`listening_events`), `MIGRATION_9_10` (`listening_events.releaseYear`), `MIGRATION_10_11` (`playlists` sync columns, `playlist_songs.setVideoId`, `pending_playlist_mutations`), `MIGRATION_11_12` (`playlists` Spotify sync columns, `playlist_songs.spotifyTrackId`, `spotify_track_matches`, `spotify_unmatched_tracks`).
  - Always bump version and write explicit non-destructive `Migration(x, y)` SQL when altering Room tables.
- **Data Flows (`PlayerViewModel.kt`):** Exposes `StateFlow`s for library media, playback state & isolated `PlaybackProgressState`, Explore feed, Offline `DownloadedPlaylistSummary`, synced lyrics (`LyricsResult`), `SoundStudioSettings`, `SpatialAudioSettings`, `AppearancePreferences`, and `LumaRecapData` (including `ListeningAgeResult`).

---

## 3. Key File Paths

### Application, Entry & Navigation
- `app/src/main/java/com/victustune/player/MainActivity.kt`
- `app/src/main/java/com/victustune/player/VictusTuneApp.kt` (`AppContainer`)
- `app/src/main/java/com/victustune/player/ui/screens/MainScreen.kt`
- `app/src/main/java/com/victustune/player/ui/screens/SettingsScreen.kt`
- `app/src/main/java/com/victustune/player/ui/viewmodel/PlayerViewModel.kt`
- `app/src/main/java/com/victustune/player/ui/viewmodel/SearchViewModel.kt`
- `app/src/main/AndroidManifest.xml` & `app/src/main/res/xml/file_paths.xml` (`FileProvider` `${applicationId}.fileprovider`)

### Liquid Glass & Visual Components
- `app/src/main/java/com/victustune/player/ui/components/LiquidGlass.kt`
- `app/src/main/java/com/victustune/player/ui/components/LiquidGlassSurface.kt`
- `app/src/main/java/com/victustune/player/ui/components/LiquidGlassButtons.kt` (`LiquidGlassButton`, `LiquidGlassIconButton`, `LiquidGlassChip`)
- `app/src/main/java/com/victustune/player/ui/components/FluidArtworkBackground.kt`
- `app/src/main/java/com/victustune/player/ui/components/FloatingMacDock.kt`
- `app/src/main/java/com/victustune/player/ui/components/MiniPlayer.kt`
- `app/src/main/java/com/victustune/player/ui/components/NowPlayingSlider.kt`
- `app/src/main/java/com/victustune/player/ui/components/LumaRecapBanner.kt`
- `app/src/main/java/com/victustune/player/ui/theme/Theme.kt` (`rememberDynamicColors`, `rememberArtworkColorSet`)
- `app/src/main/java/com/victustune/player/ui/theme/VictusIcons.kt`

### Home Screen Widget (Jetpack Glance)
- `app/src/main/java/com/victustune/player/ui/widget/MusicGlanceWidget.kt` (`MusicGlanceWidget`, `MusicGlanceWidgetReceiver`)
- `app/src/main/java/com/victustune/player/ui/widget/MusicWidgetUpdater.kt` · `WidgetLyricsSync.kt` · `WidgetActions.kt` · `WidgetMediaHelper.kt`
- `app/src/main/res/xml/music_widget_info.xml` · `app/src/main/res/layout/widget_preview_initial.xml`

### Now Playing, Lyrics & Luma Recap
- `app/src/main/java/com/victustune/player/ui/screens/nowplaying/NowPlayingSheet.kt`
- `app/src/main/java/com/victustune/player/ui/screens/nowplaying/LyricsOverlay.kt`
- `app/src/main/java/com/victustune/player/ui/screens/nowplaying/QueueBottomSheet.kt`
- `app/src/main/java/com/victustune/player/ui/screens/lyrics/LyricCardStudioSheet.kt`
- `app/src/main/java/com/victustune/player/ui/share/LyricCardRenderer.kt` · `SocialShareManager.kt`
- `app/src/main/java/com/victustune/player/ui/screens/recap/LumaRecapScreen.kt`
- `app/src/main/java/com/victustune/player/ui/screens/recap/LumaRecapSlides.kt`
- `app/src/main/java/com/victustune/player/ui/screens/recap/RecapImageExporter.kt`
- `app/src/main/java/com/victustune/player/data/lyrics/LyricsEntity.kt` · `LyricsDao.kt` · `LyricsModels.kt` · `LyricsRepository.kt`
- `app/src/main/java/com/victustune/player/data/local/recap/ListeningEventEntity.kt` · `ListeningEventDao.kt`
- `app/src/main/java/com/victustune/player/data/recap/ListeningSessionTracker.kt` · `ReleaseYearParser.kt` · `RecapModels.kt` · `RecapCalculator.kt` · `RecapRepository.kt`

### Playback, DSP & Offline Downloads
- `app/src/main/java/com/victustune/player/playback/PlaybackService.kt`
- `app/src/main/java/com/victustune/player/playback/MusicController.kt`
- `app/src/main/java/com/victustune/player/playback/HiResRenderersFactory.kt`
- `app/src/main/java/com/victustune/player/audio/EqAudioController.kt` · `SpatialAudioController.kt` · `LoudnessNormalizer.kt`
- `app/src/main/java/com/victustune/player/audio/dsp/EqAudioProcessor.kt` · `SpatialAudioProcessor.kt`
- `app/src/main/java/com/victustune/player/data/audio/EqPresets.kt` · `SpatialAudioConfig.kt`
- `app/src/main/java/com/victustune/player/data/local/downloads/DownloadedPlaylistEntities.kt` · `DownloadedPlaylistDao.kt`
- `app/src/main/java/com/victustune/player/data/download/PlaylistDownloadManager.kt` · `OfflineArtworkCache.kt` · `NetworkMonitor.kt`

### YouTube Music Playlist Sync & Editing
- `app/src/main/java/com/victustune/player/data/playlists/PendingPlaylistMutationEntity.kt` · `PendingPlaylistMutationDao.kt` · `PlaylistSyncRepository.kt`
- `app/src/main/java/com/victustune/player/ui/screens/library/PlaylistDetailScreen.kt` · `PlaylistManagementSheets.kt` · `PlaylistsScreen.kt`

### Spotify Playlist Connect & Track Matching
- `app/src/main/java/com/victustune/player/data/spotify/SpotifyModels.kt` · `SpotifyLinkImporter.kt` · `SpotifyAuthManager.kt` · `SpotifyApiClient.kt`
- `app/src/main/java/com/victustune/player/data/spotify/SpotifyTrackMatchEntity.kt` · `SpotifyTrackMatchDao.kt` · `SpotifyTrackMatcher.kt` · `SpotifyPlaylistRepository.kt`
- `app/src/main/java/com/victustune/player/ui/screens/spotify/SpotifyConnectSheet.kt` · `FixMatchSheet.kt`

---

## 4. Liquid Glass Clarity & Crash-Prevention Rules

We use `io.github.kyant0:backdrop:1.0.6` (`LiquidGlass.kt`) with `dev.chrisbanes.haze:haze:1.1.1` (`PERFORMANCE`) and dark translucent `REDUCE_BLUR` fallbacks (`resolveEffectiveLiquidGlassMode`). Follow these strict rules:

1. **NEVER nest `layerBackdrop` inside `drawBackdrop` (or put a backdrop-consuming overlay inside its own `layerBackdrop` subtree).**
   - Attach `Modifier.liquidBackdropSource(backdrop, hazeState, effectiveMode)` **only** to the background sibling (`Box` holding tab content, or `FluidArtworkBackground`).
   - Provide `LocalLiquidBackdrop` / `LocalHazeState` strictly to overlay siblings on top (header pill, `FloatingMacDock`, `MiniPlayer`, `LumaRecapScreen` foreground).
2. **Keep `useLiveBackdrop = false` inside `LazyColumn` items, dialogs, and captured export cards.**
   - Inside scrolling lists (`ExploreScreen`, `TracksScreen`, `SettingsScreen` cards), dialogs, or `rememberGraphicsLayer()` capture containers (`RecapShareSummaryCard`), pass `useLiveBackdrop = false` so Compose uses crash-safe translucent dark glass (`Color.Black.copy(alpha = 0.14f..0.26f)`) with specular vertical rim borders without backdrop feedback loops or `toImageBitmap()` shader artifacts.
3. **Crystal-clear optics (zero milky/whitish haze):**
   - Never paint broad `Color.White.copy(...)` interior fills or milky white gradients inside `onDrawSurface`.
   - Use clear `vibrancy()`, light `blur(4–7.dp)` (default `6.dp` scaled by `GlassRefractionIntensity`), curved `lens(...)` refraction, at most a neutral dark depth tint (`Color.Black.copy(alpha = 0.08f–0.14f)`) + thin `0.75.dp` specular vertical rim (`DefaultClearRimColors`).
4. **Bitmap & render-phase safety:**
   - Use `Modifier.graphicsLayer { ... }` for 60/120fps entrance springs, parallax, blur, and fade transitions instead of recomposing layout params.
   - Images inside `GraphicsLayer` capture targets (`RecapShareSummaryCard`) must specify `.allowHardware(false)` in Coil `ImageRequest`.

---

## 5. Audio Engine & 32-Bit Float DSP Chain

`PlaybackService` builds `ExoPlayer` instances using `HiResRenderersFactory`, wiring `DefaultAudioSink` with float output and playback params enabled and ordering processors inside `AudioProcessorChain` strictly as:

```text
Media3 Decoder
   │
   ▼
[1] SilenceSkippingAudioProcessor   (Media3 built-in; skip-silence toggle)
   │
   ▼
[2] SonicAudioProcessor             (Media3 built-in; speed / pitch control)
   │
   ▼
[3] EqAudioProcessor                (Upgrades to ENCODING_PCM_FLOAT; 10-band biquad EQ + AutoEQ presets
   │                                 + ReplayGain/InnerTube LoudnessNormalizer gain; supports bit-perfect bypass)
   ▼
[4] SpatialAudioProcessor           (Stereo 32-bit float MS widening [150Hz HPF Side] + BS2B binaural crossfeed
   │                                 + 4-tap early reflections + soft-knee limiter @ ~0.96f; passes multichannel >2ch untouched)
   ▼
AudioTrack / Android 13+ Spatializer Hardware Path
```

- **Equal-Power Crossfade (`PlaybackService.kt`):** Runs a secondary handoff `ManagedPlayer` (`handleAudioFocus = false`) with cos/sin equal-power curves (`cos(θ)` outgoing / `sin(θ)` incoming), atomic session handoff, and flush/start accounting into `ListeningSessionTracker`.
- **Recap Continuous Logging & Listening Age (`PlaybackService.kt`, `RecapCalculator.kt`, `LumaRecapScreen.kt`):** Uses monotonic `SystemClock.elapsedRealtime()` only when `isPlaying == true` (immune to pauses/scrubbing), logging a `ListeningEventEntity` (with `releaseYear` extracted via `ReleaseYearParser` from YouTube Music `Released on:` / `℗`/`©` / subtitle hints / publishDate or local MediaStore & ID3/Vorbis tags) on transition, `STATE_ENDED`, crossfade promotion, or `onDestroy` if `listenedMs >= 30_000L` or (`trackDurationMs > 0 && listenedMs >= trackDurationMs * 0.5f`). Computes the reminiscence-bump `ListeningAgeResult` (rolling 5-year peak + weighted median blend, decade breakdown, and oldest/newest time span) for the 7-slide crystal-clear Liquid Glass Recap story, 1080×1920 PNG summary card, and Home Recap banner pill, with capped background Room backfill (`RecapRepository.backfillMissingReleaseYears`).

---

## 6. About & Credits

Displayed in `SettingsScreen.kt` (must be preserved across updates):
- **App:** Luma (`v${BuildConfig.VERSION_NAME}`)
- **Developer:** Vishwaneel
- **Beta Testers:** Shubhankar Chadekar, Tridip Santra, Harshal Harirhar, Aryan Waghmare
