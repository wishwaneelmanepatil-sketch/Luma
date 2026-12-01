# Luma

**Luma** (formerly *Victus Tune*) — a sleek, audiophile Android music player built with **Kotlin**, **Jetpack Compose**, **Media3**, and **crystal-clear Liquid Glass optics**.

> Current release: **beta 0.5**

---

## Features

- **Crystal-Clear Liquid Glass UI**
  - Refractive Apple-inspired frosted glass chrome (`io.github.kyant0:backdrop`) with specular edge highlights and zero milky haze.
  - Unified clear Liquid Glass buttons, icon buttons, and chips across Home, Library, Search, Now Playing, and Settings.
  - Full-screen Now Playing sheet featuring a fluid, continuously swirling artwork color backdrop extracted from the active track's cover art.

- **YouTube Music Streaming & Synced Lyrics**
  - Native InnerTube integration with automatic highest-bitrate stream selection (Opus / AAC) and NewPipe fallback.
  - Apple Music–inspired synced lyrics with bold typography, depth-of-field active-line focus, smooth vertical edge fade, and offline Room caching.

- **Audiophile Sound Studio & Spatial Audio**
  - **Spatial Audio Engine**: Android 13+ Spatializer & multichannel support paired with a custom real-time 32-bit float Stereo Spatial DSP (`Off`, `Natural Stage`, `Studio Room`, `Wide Concert`, and `Custom`).
  - **10-Band 32-bit Float Equalizer**: Built-in AutoEQ headphone presets, custom band curves, Loudness Normalization, and smooth Equal-Power Crossfade transitions.

- **Downloaded Playlists (100% Offline Mode)**
  - Dedicated Downloaded Playlists library section backed by self-contained offline snapshots in Room (`DownloadedPlaylistEntity` / `DownloadedTrackEntity`).
  - Local cover art caching and zero-network playback support in Airplane Mode.

- **Full-Screen Settings & Customization**
  - Dedicated Settings destination with Liquid Glass lens/opacity/saturation tuning, accent color swatches, dynamic artwork tinting, playback transitions, Sound Studio, storage management, and About & Contributions.

---

## Tech Stack

- **UI**: Jetpack Compose, Material 3, `io.github.kyant0:backdrop`, Coil 3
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
