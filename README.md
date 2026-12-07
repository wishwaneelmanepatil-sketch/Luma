# Luma

**Luma** (formerly *Victus Tune*) — a sleek, audiophile Android music player built with **Kotlin**, **Jetpack Compose**, **Media3**, and **crystal-clear Liquid Glass optics**.

> Current release: **stable release 1.2** (`v1.2`)

---

## Features

- **Crystal-Clear Liquid Glass UI**
  - Refractive Apple-inspired frosted glass chrome (`io.github.kyant0:backdrop`) with specular edge highlights and zero milky haze.
  - Unified clear Liquid Glass buttons, icon buttons, and chips across Home, Library, Search, Now Playing, and Settings.
  - Full-screen Now Playing sheet featuring a fluid, continuously swirling artwork color backdrop extracted from the active track's cover art.

- **YouTube Music Streaming, Synced Lyrics & Shareable Lyric Cards**
  - Native InnerTube integration with automatic highest-bitrate stream selection (Opus / AAC) and NewPipe fallback.
  - Apple Music–inspired synced lyrics with bold typography, depth-of-field active-line focus, smooth vertical edge fade, and offline Room caching.
  - Multi-line lyric selection mode & **Liquid Glass Lyric Card Studio** with 4 card styles, 9:16 Story & 1:1 Square high-res PNG rendering, direct sharing to Instagram Stories, Snapchat, system ShareSheet, or Gallery.

- **Luma Recap & Listening Age**
  - Continuous local listening session tracking with true release-year extraction, reminiscence-bump Listening Age estimation, animated 7-slide Liquid Glass Recap stories, and 1080×1920 share/save summary cards.

- **Audiophile Sound Studio & Spatial Audio**
  - **Spatial Audio Engine**: Android 13+ Spatializer & multichannel support paired with a custom real-time 32-bit float Stereo Spatial DSP (`Off`, `Natural Stage`, `Studio Room`, `Wide Concert`, and `Custom`).
  - **10-Band 32-bit Float Equalizer**: Built-in AutoEQ headphone presets, custom band curves, Loudness Normalization, and smooth Equal-Power Crossfade transitions.

- **Downloaded Playlists (100% Offline Mode)**
  - Dedicated Downloaded Playlists library section backed by self-contained offline snapshots in Room (`DownloadedPlaylistEntity` / `DownloadedTrackEntity`).
  - Local cover art caching and zero-network playback support in Airplane Mode.

- **Full-Screen Settings & Customization**
  - Dedicated Settings destination with Liquid Glass lens/opacity/saturation tuning, accent color swatches, dynamic artwork tinting, playback transitions, Sound Studio, storage management, and About & Contributions.

- **Liquid Glass Home Screen Widget (Live Synced Lyrics)**
  - Responsive Jetpack Glance widget (`2×2`, `4×1`, `4×2`, and `4×3+` Tall Lyrics layouts) with Ultra Clear, Balanced, and Poster Glow transparency modes, direct Media3 transport & favorite controls, deep-linking into Now Playing / Lyrics, and battery-safe exact next-line lyric syncing (`PowerManager.isInteractive` + active-widget gated).

- **Spotify Playlist Connect & Smart Track Matching**
  - Zero-setup public Spotify playlist & album link importer (`open.spotify.com`, `spotify.link`, `spotify:` URIs, plus **Share from Spotify** Android intent support) and optional full Spotify account connection via 2026 Web API & OAuth 2.0 PKCE.
  - Duration-aware InnerTube candidate scoring with Room match caching (`spotify_track_matches`), one-tap re-sync, manual **Fix Match** rematching, optional YouTube Music playlist mirroring, and full compatibility with offline downloads, Lyrics, Sound Studio, Widget, and Luma Recap.

- **Two-Way YouTube Music Playlist Sync & Editing**
  - Create, rename, edit metadata/privacy, add/remove tracks (with Undo), drag-to-reorder tracks, and offline-first queued mutations backed by Room (`pending_playlist_mutations`).

---

## Tech Stack

- **UI**: Jetpack Compose, Material 3, Jetpack Glance, `io.github.kyant0:backdrop`, Coil 3
- **Media & Audio**: AndroidX Media3 (`ExoPlayer`, `MediaSession`), custom 32-bit Float DSP `AudioProcessor`s
- **Persistence**: Room Database, Jetpack DataStore Preferences
- **Networking & Streaming**: OkHttp, Ktor, InnerTube API, NewPipe Extractor

---

## Building & Testing

```bash
./gradlew testDebugUnitTest assembleRelease
```

The signed release APK is output to `app/build/outputs/apk/release/app-release.apk`.

---

## Credits

- **Developer**: Vishwaneel
- **Beta Testers**: Shubhankar Chadekar, Tridip Santra, Harshal Harirhar, Aryan Waghmare
