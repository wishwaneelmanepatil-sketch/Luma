package com.victustune.player.playback

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.Metadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.PlayerMessage
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.victustune.player.AppContainer
import com.victustune.player.VictusTuneApp
import com.victustune.player.audio.EqAudioController
import com.victustune.player.audio.LoudnessNormalizer
import com.victustune.player.audio.SpatialAudioController
import com.victustune.player.audio.dsp.EqAudioProcessor
import com.victustune.player.audio.dsp.SpatialAudioProcessor
import com.victustune.player.data.local.datastore.PreferencesManager
import com.victustune.player.data.local.recap.ListeningEventEntity
import com.victustune.player.data.model.LoopRegion
import com.victustune.player.data.model.WidgetTransparencyMode
import com.victustune.player.data.recap.ListeningSessionTracker
import com.victustune.player.data.recap.ReleaseYearParser
import com.victustune.player.data.recap.TrackedTrackMeta
import com.victustune.player.data.remote.extractor.StreamResolver
import com.victustune.player.playback.LoopSessionCommands.toSessionBundle
import com.victustune.player.playback.cache.MediaCacheManager
import com.victustune.player.ui.widget.MusicWidgetUpdater
import com.victustune.player.ui.widget.WidgetLyricsSync
import com.victustune.player.ui.widget.WidgetMediaHelper
import com.victustune.player.ui.widget.WidgetTrackSnapshot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

class PlaybackService : MediaSessionService() {

    private data class ManagedPlayer(
        val exoPlayer: ExoPlayer,
        val eqProcessor: EqAudioProcessor,
        val spatialProcessor: SpatialAudioProcessor
    )

    private var mediaSession: MediaSession? = null
    lateinit var player: ExoPlayer
        private set

    private var activeManaged: ManagedPlayer? = null
    private var handoffManaged: ManagedPlayer? = null

    private var currentLoopRegion: LoopRegion = LoopRegion()
    private var loopMessage: PlayerMessage? = null
    private var loopMediaItemIndex: Int = C.INDEX_UNSET

    private var spatialAudioController: SpatialAudioController? = null
    private var eqAudioController: EqAudioController? = null
    private var loudnessNormalizer: LoudnessNormalizer? = null
    private var preferencesManager: PreferencesManager? = null
    private var appContainer: AppContainer? = null
    private val listeningTracker = ListeningSessionTracker()

    private lateinit var audioAttributes: AudioAttributes
    private lateinit var mediaSourceFactory: DefaultMediaSourceFactory

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var crossfadeSeconds: Int = 0
    private var crossfadeWatcherJob: Job? = null
    private var crossfadeJob: Job? = null
    private var loudnessJob: Job? = null
    private var releaseYearJob: Job? = null
    private var widgetSyncJob: Job? = null
    private var widgetLyricsSync: WidgetLyricsSync? = null
    private var screenStateReceiver: BroadcastReceiver? = null
    private var favoriteSongIds: Set<Long> = emptySet()
    private var latestWidgetPrefs: Pair<WidgetTransparencyMode, Boolean>? = null

    @Volatile
    private var isCrossfading: Boolean = false

    @Volatile
    private var isPromotingCrossfade: Boolean = false

    companion object {
        var equalizerController: EqualizerController = EqualizerController()
        var streamResolver: StreamResolver = StreamResolver()
        const val EXTRA_LOUDNESS_DB = "extra_loudness_db"
        const val EXTRA_RECAP_TRACK_ID = "extra_recap_track_id"
        const val EXTRA_RECAP_SOURCE_TYPE = "extra_recap_source_type"
        const val EXTRA_RECAP_ARTWORK_URL = "extra_recap_artwork_url"
        const val EXTRA_RECAP_LOCAL_ARTWORK_PATH = "extra_recap_local_artwork_path"
        const val EXTRA_RECAP_DURATION_MS = "extra_recap_duration_ms"
        const val EXTRA_RECAP_RELEASE_YEAR = "extra_recap_release_year"
        const val EXTRA_WIDGET_SONG_ID = "extra_widget_song_id"
        const val EXTRA_WIDGET_IS_REMOTE = "extra_widget_is_remote"
    }

    private val activePlayerListener = object : Player.Listener {
        @OptIn(UnstableApi::class)
        override fun onTracksChanged(tracks: Tracks) {
            val current = activeManaged ?: return
            listeningTracker.updateDuration(current.exoPlayer.duration)
            val selectedAudioFormat = extractSelectedAudioFormat(tracks)
            spatialAudioController?.onActiveTrackChanged(selectedAudioFormat, audioAttributes)

            val metaGain = selectedAudioFormat?.metadata?.let {
                loudnessNormalizer?.extractGainDbFromMetadata(it)
            }
            if (metaGain != null) {
                eqAudioController?.setLoudnessGainDb(current.eqProcessor, metaGain)
            }

            val currentTrackId = listeningTracker.currentTrackId()
            if (currentTrackId != null) {
                val mediaYear = ReleaseYearParser.normalizeYear(
                    current.exoPlayer.mediaMetadata.releaseYear
                        ?: current.exoPlayer.mediaMetadata.recordingYear
                ) ?: extractReleaseYearFromMetadata(selectedAudioFormat?.metadata)
                if (mediaYear != null) {
                    listeningTracker.updateReleaseYear(currentTrackId, mediaYear, overwriteExisting = false)
                }
            }
            pushCurrentWidgetTrackState()
        }

        @OptIn(UnstableApi::class)
        override fun onMetadata(metadata: Metadata) {
            val current = activeManaged ?: return
            val currentTrackId = listeningTracker.currentTrackId()
            if (currentTrackId != null) {
                extractReleaseYearFromMetadata(metadata)?.let { year ->
                    listeningTracker.updateReleaseYear(currentTrackId, year, overwriteExisting = false)
                }
            }
            val gain = loudnessNormalizer?.extractGainDbFromMetadata(metadata) ?: return
            eqAudioController?.setLoudnessGainDb(current.eqProcessor, gain)
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            clearLoopStateAndSync()
            if (!isPromotingCrossfade) {
                cancelCrossfade()
            }
            val current = activeManaged ?: return
            if (!isPromotingCrossfade) {
                startOrTransitionListeningSession(current.exoPlayer, mediaItem)
            }
            applyTrackLoudnessNormalization(current, mediaItem, current.exoPlayer.currentTracks)

            val songId = WidgetMediaHelper.extractSongId(mediaItem)
            val isFav = songId != 0L && favoriteSongIds.contains(songId)
            widgetLyricsSync?.onTrackChanged(WidgetMediaHelper.mediaItemToSong(mediaItem, isFavorite = isFav))
            pushCurrentWidgetTrackState()
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            val nowElapsed = SystemClock.elapsedRealtime()
            val exo = activeManaged?.exoPlayer
            if (isPlaying && !listeningTracker.hasActiveSession() && exo?.currentMediaItem != null) {
                startOrTransitionListeningSession(exo, exo.currentMediaItem)
            } else {
                listeningTracker.onIsPlayingChanged(isPlaying, nowElapsed)
            }
            if (exo != null && exo.duration > 0L) {
                listeningTracker.updateDuration(exo.duration)
            }

            if (!isPlaying) {
                if (!isPromotingCrossfade) {
                    cancelCrossfade()
                }
                stopCrossfadeWatcher()
            } else if (crossfadeSeconds > 0) {
                ensureCrossfadeWatcher()
            }

            widgetLyricsSync?.setIsPlaying(isPlaying)
            pushCurrentWidgetTrackState()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            val exo = activeManaged?.exoPlayer
            if (playbackState == Player.STATE_READY && exo != null) {
                listeningTracker.updateDuration(exo.duration)
            }
            if (playbackState == Player.STATE_ENDED) {
                flushAndPersistListeningSession()
                widgetLyricsSync?.setIsPlaying(false)
                pushCurrentWidgetTrackState()
            } else if (playbackState == Player.STATE_IDLE && exo?.currentMediaItem == null) {
                widgetLyricsSync?.onTrackChanged(null)
                widgetSyncJob?.cancel()
                widgetSyncJob = serviceScope.launch {
                    MusicWidgetUpdater.clearToIdle(applicationContext)
                }
            }
            if ((playbackState == Player.STATE_ENDED || playbackState == Player.STATE_IDLE) &&
                !isPromotingCrossfade
            ) {
                cancelCrossfade()
            }
        }

        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED && !isPromotingCrossfade) {
                cancelCrossfade()
            }
            if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) {
                val item = activeManaged?.exoPlayer?.currentMediaItem
                val songId = WidgetMediaHelper.extractSongId(item)
                val isFav = songId != 0L && favoriteSongIds.contains(songId)
                widgetLyricsSync?.onTrackChanged(WidgetMediaHelper.mediaItemToSong(item, isFavorite = isFav))
                pushCurrentWidgetTrackState()
            }
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int
        ) {
            if (!isPromotingCrossfade &&
                (reason == Player.DISCONTINUITY_REASON_SEEK || reason == Player.DISCONTINUITY_REASON_SEEK_ADJUSTMENT)
            ) {
                cancelCrossfade()
                widgetLyricsSync?.onSeekOrDiscontinuity()
            }

            if (reason == Player.DISCONTINUITY_REASON_SEEK &&
                currentLoopRegion.isValidActive &&
                newPosition.mediaItemIndex == loopMediaItemIndex
            ) {
                val startMs = currentLoopRegion.startMs ?: return
                val endMs = currentLoopRegion.endMs ?: return
                if (newPosition.positionMs >= endMs) {
                    player.seekTo(loopMediaItemIndex, startMs)
                }
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            if (!isPromotingCrossfade) {
                cancelCrossfade()
            }
            val cause = error.cause
            if (cause is HttpDataSource.InvalidResponseCodeException &&
                (cause.responseCode == 403 || cause.responseCode == 410)
            ) {
                val currentMediaItem = player.currentMediaItem
                val currentUri = currentMediaItem?.localConfiguration?.uri
                val videoId = if (currentUri?.scheme == "stream") {
                    currentUri.host ?: currentUri.schemeSpecificPart.removePrefix("//")
                } else {
                    currentMediaItem?.mediaId
                }

                if (!videoId.isNullOrEmpty()) {
                    streamResolver.invalidate(videoId)
                    player.prepare()
                    player.play()
                    return
                }
            }

            if (player.hasNextMediaItem()) {
                player.seekToNextMediaItem()
                player.prepare()
                player.play()
            }
        }
    }

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()

        val container = (applicationContext as? VictusTuneApp)?.container
        this.appContainer = container
        spatialAudioController = container?.spatialAudioController
        eqAudioController = container?.eqAudioController
        loudnessNormalizer = container?.loudnessNormalizer
        preferencesManager = container?.preferencesManager
        spatialAudioController?.start()

        audioAttributes = AudioAttributes.Builder()
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .setUsage(C.USAGE_MEDIA)
            .setSpatializationBehavior(C.SPATIALIZATION_BEHAVIOR_AUTO)
            .build()

        val httpDataSourceFactory = DefaultHttpDataSource.Factory()
            .setUserAgent("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36")
            .setConnectTimeoutMs(15000)
            .setReadTimeoutMs(20000)
            .setAllowCrossProtocolRedirects(true)

        val resolvingDataSourceFactory = ResolvingDataSource.Factory(
            httpDataSourceFactory,
            object : ResolvingDataSource.Resolver {
                override fun resolveDataSpec(dataSpec: DataSpec): DataSpec {
                    val uri = dataSpec.uri
                    if (uri.scheme == "stream") {
                        val videoId = uri.host ?: uri.schemeSpecificPart.removePrefix("//")
                        val localEntity = runBlocking {
                            appContainer?.database?.downloadedTrackDao()?.getTrackSync(videoId)
                        }
                        val localAudioPath = localEntity?.localAudioPath?.takeIf { it.isNotBlank() }
                        if (localAudioPath != null) {
                            val localUri = when {
                                localAudioPath.startsWith("content://") || localAudioPath.startsWith("file://") ->
                                    Uri.parse(localAudioPath)
                                else -> {
                                    val file = java.io.File(localAudioPath)
                                    if (file.exists()) Uri.fromFile(file) else null
                                }
                            }
                            if (localUri != null) {
                                return dataSpec.buildUpon()
                                    .setUri(localUri)
                                    .build()
                            }
                        }

                        if (appContainer?.networkMonitor?.isOnline?.value == false) {
                            throw java.io.IOException("Track is not cached for offline playback")
                        }

                        val resolvedUrl = runBlocking {
                            try {
                                streamResolver.resolveStreamUrl(videoId)
                            } catch (e: Exception) {
                                streamResolver.invalidate(videoId)
                                streamResolver.resolveStreamUrl(videoId)
                            }
                        }
                        return dataSpec.buildUpon()
                            .setUri(Uri.parse(resolvedUrl))
                            .build()
                    }
                    return dataSpec
                }
            }
        )

        val simpleCache = MediaCacheManager.getInstance(applicationContext)
        val streamingCacheFactory = CacheDataSource.Factory()
            .setCache(simpleCache)
            .setUpstreamDataSourceFactory(resolvingDataSourceFactory)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

        val downloadCache = com.victustune.player.data.download.DownloadCacheManager.getDownloadCache(applicationContext)
        val downloadCacheFactory = CacheDataSource.Factory()
            .setCache(downloadCache)
            .setUpstreamDataSourceFactory(streamingCacheFactory)
            .setCacheWriteDataSinkFactory(null)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

        val defaultDataSourceFactory = DefaultDataSource.Factory(this, downloadCacheFactory)
        mediaSourceFactory = DefaultMediaSourceFactory(this)
            .setDataSourceFactory(defaultDataSourceFactory)

        val initialManaged = createManagedPlayer(
            handleAudioFocus = true,
            eqProc = eqAudioController?.createProcessor() ?: EqAudioProcessor(preferFloatOutput = true),
            spatialProc = spatialAudioController?.createProcessor()
                ?: appContainer?.spatialAudioProcessor
                ?: SpatialAudioProcessor(preferFloatOutput = true)
        )
        activeManaged = initialManaged
        player = initialManaged.exoPlayer
        player.addListener(activePlayerListener)

        // Observe Crossfade setting cleanly in service scope
        preferencesManager?.let { prefs ->
            serviceScope.launch {
                prefs.soundStudioSettingsFlow.collectLatest { studio ->
                    val newSec = studio.crossfadeSeconds.coerceIn(0, 12)
                    crossfadeSeconds = newSec
                    if (newSec <= 0) {
                        cancelCrossfade()
                        stopCrossfadeWatcher()
                    } else if (player.isPlaying) {
                        ensureCrossfadeWatcher()
                    }
                }
            }
        }

        initializeWidgetSync()

        mediaSession = MediaSession.Builder(this, player)
            .setCallback(object : MediaSession.Callback {
                override fun onConnect(
                    session: MediaSession,
                    controller: MediaSession.ControllerInfo
                ): MediaSession.ConnectionResult {
                    val sessionCommands = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon()
                        .add(SessionCommand(LoopSessionCommands.ACTION_SET_LOOP_START, Bundle.EMPTY))
                        .add(SessionCommand(LoopSessionCommands.ACTION_SET_LOOP_END, Bundle.EMPTY))
                        .add(SessionCommand(LoopSessionCommands.ACTION_TOGGLE_LOOP, Bundle.EMPTY))
                        .add(SessionCommand(LoopSessionCommands.ACTION_CLEAR_LOOP, Bundle.EMPTY))
                        .build()
                    return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                        .setAvailableSessionCommands(sessionCommands)
                        .build()
                }

                override fun onCustomCommand(
                    session: MediaSession,
                    controller: MediaSession.ControllerInfo,
                    customCommand: SessionCommand,
                    args: Bundle
                ): ListenableFuture<SessionResult> {
                    val duration = player.duration.takeIf { it > 0L } ?: Long.MAX_VALUE
                    when (customCommand.customAction) {
                        LoopSessionCommands.ACTION_SET_LOOP_START -> {
                            val ms = args.getLong(
                                LoopSessionCommands.EXTRA_POSITION_MS,
                                player.currentPosition.coerceAtLeast(0L)
                            )
                            val fromDrag = args.getBoolean(LoopSessionCommands.EXTRA_FROM_DRAG, false)
                            applyLoopState(currentLoopRegion.withStartSet(ms, duration, fromDrag))
                        }
                        LoopSessionCommands.ACTION_SET_LOOP_END -> {
                            val ms = args.getLong(
                                LoopSessionCommands.EXTRA_POSITION_MS,
                                player.currentPosition.coerceAtLeast(0L)
                            )
                            val fromDrag = args.getBoolean(LoopSessionCommands.EXTRA_FROM_DRAG, false)
                            applyLoopState(currentLoopRegion.withEndSet(ms, duration, fromDrag))
                        }
                        LoopSessionCommands.ACTION_TOGGLE_LOOP -> {
                            applyLoopState(currentLoopRegion.toggled())
                        }
                        LoopSessionCommands.ACTION_CLEAR_LOOP -> {
                            clearLoopStateAndSync()
                        }
                        else -> {
                            return Futures.immediateFuture(
                                SessionResult(SessionResult.RESULT_ERROR_NOT_SUPPORTED)
                            )
                        }
                    }
                    return Futures.immediateFuture(
                        SessionResult(SessionResult.RESULT_SUCCESS, currentLoopRegion.toSessionBundle())
                    )
                }
            })
            .build()
    }

    @OptIn(UnstableApi::class)
    private fun createManagedPlayer(
        handleAudioFocus: Boolean,
        eqProc: EqAudioProcessor = eqAudioController?.createProcessor() ?: EqAudioProcessor(true),
        spatialProc: SpatialAudioProcessor = spatialAudioController?.createProcessor() ?: SpatialAudioProcessor(true)
    ): ManagedPlayer {
        val renderersFactory = HiResRenderersFactory(this, eqProc, spatialProc)
        val exo = ExoPlayer.Builder(this, renderersFactory)
            .setMediaSourceFactory(mediaSourceFactory)
            .setAudioAttributes(audioAttributes, handleAudioFocus)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
        return ManagedPlayer(exo, eqProc, spatialProc)
    }

    private fun releaseManagedPlayer(managed: ManagedPlayer?) {
        if (managed == null) return
        eqAudioController?.unregisterProcessor(managed.eqProcessor)
        spatialAudioController?.unregisterProcessor(managed.spatialProcessor)
        try {
            managed.exoPlayer.release()
        } catch (_: Throwable) {
        }
    }

    private fun ensureCrossfadeWatcher() {
        if (crossfadeWatcherJob?.isActive == true || crossfadeSeconds <= 0) return
        crossfadeWatcherJob = serviceScope.launch {
            while (isActive && crossfadeSeconds > 0) {
                val outgoing = activeManaged
                if (outgoing != null &&
                    !isCrossfading &&
                    outgoing.exoPlayer.isPlaying &&
                    outgoing.exoPlayer.playbackState == Player.STATE_READY &&
                    !currentLoopRegion.isValidActive &&
                    outgoing.exoPlayer.repeatMode != Player.REPEAT_MODE_ONE
                ) {
                    val dur = outgoing.exoPlayer.duration
                    val pos = outgoing.exoPlayer.currentPosition
                    val crossMs = crossfadeSeconds * 1000L
                    if (dur > crossMs + 2000L && pos >= 0L) {
                        val remaining = dur - pos
                        if (remaining in 250L..crossMs) {
                            val timeline = outgoing.exoPlayer.currentTimeline
                            val curIdx = outgoing.exoPlayer.currentMediaItemIndex
                            val nextIdx = if (!timeline.isEmpty && curIdx != C.INDEX_UNSET) {
                                timeline.getNextWindowIndex(
                                    curIdx,
                                    outgoing.exoPlayer.repeatMode,
                                    outgoing.exoPlayer.shuffleModeEnabled
                                )
                            } else {
                                C.INDEX_UNSET
                            }
                            if (nextIdx != C.INDEX_UNSET && nextIdx < outgoing.exoPlayer.mediaItemCount) {
                                startEqualPowerCrossfade(outgoing, nextIdx, crossMs)
                            }
                        }
                    }
                }
                delay(150L)
            }
        }
    }

    private fun stopCrossfadeWatcher() {
        crossfadeWatcherJob?.cancel()
        crossfadeWatcherJob = null
    }

    @OptIn(UnstableApi::class)
    private fun startEqualPowerCrossfade(
        outgoing: ManagedPlayer,
        nextIndex: Int,
        requestedFadeMs: Long
    ) {
        if (isCrossfading) return
        isCrossfading = true
        crossfadeJob?.cancel()
        crossfadeJob = serviceScope.launch {
            var incoming: ManagedPlayer? = null
            try {
                val outExo = outgoing.exoPlayer
                val itemCount = outExo.mediaItemCount
                if (nextIndex !in 0 until itemCount) {
                    isCrossfading = false
                    return@launch
                }

                val items = ArrayList<MediaItem>(itemCount)
                for (i in 0 until itemCount) {
                    items.add(outExo.getMediaItemAt(i))
                }

                val nextItem = items[nextIndex]
                val preResolvedGain = resolveItemLoudnessSyncOrPrefetch(nextItem)

                incoming = createManagedPlayer(handleAudioFocus = false)
                handoffManaged = incoming
                preResolvedGain?.let { gainDb ->
                    eqAudioController?.setLoudnessGainDb(incoming.eqProcessor, gainDb)
                }

                val inExo = incoming.exoPlayer
                inExo.volume = 0f
                inExo.repeatMode = outExo.repeatMode
                inExo.shuffleModeEnabled = outExo.shuffleModeEnabled
                inExo.playbackParameters = outExo.playbackParameters
                inExo.setMediaItems(items, nextIndex, 0L)
                inExo.prepare()

                val prepareStartMs = SystemClock.elapsedRealtime()
                while (isActive &&
                    inExo.playbackState == Player.STATE_BUFFERING &&
                    SystemClock.elapsedRealtime() - prepareStartMs < 8_000L
                ) {
                    if (!outExo.isPlaying || currentLoopRegion.isValidActive || crossfadeSeconds <= 0) {
                        cancelCrossfade()
                        return@launch
                    }
                    delay(25L)
                }

                if (inExo.playbackState != Player.STATE_READY || !outExo.isPlaying) {
                    cancelCrossfade()
                    return@launch
                }

                val remNow = (outExo.duration - outExo.currentPosition - 80L).coerceAtLeast(350L)
                val effectiveFadeMs = minOf(requestedFadeMs, remNow).coerceAtLeast(350L)

                // Re-apply loudness normalization for incoming track cleanly if async fetch finished
                applyTrackLoudnessNormalization(incoming, nextItem, inExo.currentTracks)

                inExo.play()
                val fadeStartMs = SystemClock.elapsedRealtime()
                while (isActive) {
                    if (currentLoopRegion.isValidActive || crossfadeSeconds <= 0 || !outExo.isPlaying) {
                        cancelCrossfade()
                        return@launch
                    }
                    val elapsed = SystemClock.elapsedRealtime() - fadeStartMs
                    val progress = (elapsed.toFloat() / effectiveFadeMs.toFloat()).coerceIn(0f, 1f)
                    val angle = (progress * (PI / 2.0)).toFloat()
                    outExo.volume = cos(angle)
                    inExo.volume = sin(angle)
                    if (progress >= 1f) break
                    delay(20L)
                }

                // Promote incoming ExoPlayer seamlessly onto active MediaSession
                isPromotingCrossfade = true
                outExo.removeListener(activePlayerListener)
                inExo.addListener(activePlayerListener)

                inExo.volume = 1f
                outExo.volume = 0f
                outExo.setAudioAttributes(audioAttributes, false)
                outExo.stop()
                inExo.setAudioAttributes(audioAttributes, true)

                activeManaged = incoming
                player = inExo
                handoffManaged = null
                mediaSession?.setPlayer(inExo)

                val selectedAudioFormat = extractSelectedAudioFormat(inExo.currentTracks)
                spatialAudioController?.onActiveTrackChanged(selectedAudioFormat, audioAttributes)
                applyTrackLoudnessNormalization(incoming, inExo.currentMediaItem, inExo.currentTracks)

                val promotedPlayedMs = (SystemClock.elapsedRealtime() - fadeStartMs).coerceAtLeast(0L)
                startOrTransitionListeningSession(
                    exoPlayer = inExo,
                    mediaItem = inExo.currentMediaItem,
                    initialListenedMs = promotedPlayedMs
                )

                val promotedItem = inExo.currentMediaItem
                val promotedSongId = WidgetMediaHelper.extractSongId(promotedItem)
                val promotedIsFav = promotedSongId != 0L && favoriteSongIds.contains(promotedSongId)
                widgetLyricsSync?.onTrackChanged(
                    WidgetMediaHelper.mediaItemToSong(promotedItem, isFavorite = promotedIsFav)
                )
                widgetLyricsSync?.setIsPlaying(inExo.isPlaying)
                pushCurrentWidgetTrackState()

                releaseManagedPlayer(outgoing)
                isPromotingCrossfade = false
                isCrossfading = false
                crossfadeJob = null
            } catch (_: Throwable) {
                isPromotingCrossfade = false
                if (handoffManaged === incoming) {
                    releaseManagedPlayer(incoming)
                    handoffManaged = null
                }
                activeManaged?.exoPlayer?.volume = 1f
                isCrossfading = false
            }
        }
    }

    private fun cancelCrossfade() {
        if (isPromotingCrossfade) return
        crossfadeJob?.cancel()
        crossfadeJob = null
        handoffManaged?.let { pending ->
            try {
                pending.exoPlayer.stop()
            } catch (_: Throwable) {
            }
            releaseManagedPlayer(pending)
            handoffManaged = null
        }
        activeManaged?.exoPlayer?.volume = 1f
        isCrossfading = false
    }

    private fun extractSelectedAudioFormat(tracks: Tracks): Format? {
        for (group in tracks.groups) {
            if (group.type == C.TRACK_TYPE_AUDIO) {
                for (i in 0 until group.length) {
                    if (group.isTrackSelected(i)) {
                        return group.getTrackFormat(i)
                    }
                }
            }
        }
        return null
    }

    private fun resolveItemLoudnessSyncOrPrefetch(mediaItem: MediaItem?): Float? {
        if (mediaItem == null) return null
        val extras = mediaItem.mediaMetadata.extras
        if (extras != null && extras.containsKey(EXTRA_LOUDNESS_DB)) {
            return LoudnessNormalizer.computeYoutubeNormalizationGainDb(extras.getFloat(EXTRA_LOUDNESS_DB))
        }
        val uri = mediaItem.localConfiguration?.uri
        if (uri?.scheme == "stream") {
            val vid = uri.host ?: uri.schemeSpecificPart.removePrefix("//")
            return loudnessNormalizer?.getCachedGainDb("yt:$vid")
        }
        return null
    }

    private fun applyTrackLoudnessNormalization(
        managed: ManagedPlayer,
        mediaItem: MediaItem?,
        tracks: Tracks?
    ) {
        val norm = loudnessNormalizer
        val eqCtrl = eqAudioController
        if (norm == null || eqCtrl == null) return

        // Reset to unity gain first cleanly so previous track's boost/cut doesn't linger
        eqCtrl.setLoudnessGainDb(managed.eqProcessor, 0f)
        if (mediaItem == null) return

        // 1. Check MediaItem extras (`EXTRA_LOUDNESS_DB`)
        val extras = mediaItem.mediaMetadata.extras
        if (extras != null && extras.containsKey(EXTRA_LOUDNESS_DB)) {
            val db = extras.getFloat(EXTRA_LOUDNESS_DB)
            eqCtrl.setLoudnessGainDb(
                managed.eqProcessor,
                LoudnessNormalizer.computeYoutubeNormalizationGainDb(db)
            )
            return
        }

        // 2. Check embedded ReplayGain / R128 metadata on local files
        val selectedFormat = tracks?.let { extractSelectedAudioFormat(it) }
        val metaGain = selectedFormat?.metadata?.let { norm.extractGainDbFromMetadata(it) }
        if (metaGain != null) {
            eqCtrl.setLoudnessGainDb(managed.eqProcessor, metaGain)
            return
        }

        // 3. Remote YouTube Music stream: resolve InnerTube `/player` loudnessDb asynchronously
        val uri = mediaItem.localConfiguration?.uri
        val videoId = if (uri?.scheme == "stream") {
            uri.host ?: uri.schemeSpecificPart.removePrefix("//")
        } else {
            mediaItem.mediaId.takeIf { it.isNotBlank() && uri?.scheme != "content" && uri?.scheme != "file" }
        }
        if (videoId.isNullOrBlank()) return

        norm.getCachedGainDb("yt:$videoId")?.let { cachedGain ->
            eqCtrl.setLoudnessGainDb(managed.eqProcessor, cachedGain)
            return
        }

        val expectedMediaId = mediaItem.mediaId
        loudnessJob?.cancel()
        loudnessJob = serviceScope.launch {
            val resolvedGain = norm.resolveYoutubeNormalizationGainDb(videoId)
            val currentMedia = managed.exoPlayer.currentMediaItem
            if (currentMedia?.mediaId == expectedMediaId) {
                eqCtrl.setLoudnessGainDb(managed.eqProcessor, resolvedGain)
            }
        }
    }

    @OptIn(UnstableApi::class)
    private fun applyLoopState(updated: LoopRegion) {
        currentLoopRegion = updated
        cancelLoopMessage()

        if (updated.isValidActive) {
            cancelCrossfade()
            val startMs = updated.startMs ?: return
            val endMs = updated.endMs ?: return
            val activeIndex = player.currentMediaItemIndex
            if (activeIndex != C.INDEX_UNSET && activeIndex < player.mediaItemCount) {
                loopMediaItemIndex = activeIndex
                loopMessage = player.createMessage { _, _ ->
                    if (currentLoopRegion.isValidActive &&
                        player.currentMediaItemIndex == activeIndex
                    ) {
                        player.seekTo(activeIndex, startMs)
                    }
                }
                    .setLooper(player.applicationLooper)
                    .setPosition(activeIndex, endMs)
                    .setDeleteAfterDelivery(false)
                    .send()

                if (player.currentPosition >= endMs) {
                    player.seekTo(activeIndex, startMs)
                }
            }
        }

        mediaSession?.setSessionExtras(currentLoopRegion.toSessionBundle())
    }

    @OptIn(UnstableApi::class)
    private fun clearLoopStateAndSync() {
        cancelLoopMessage()
        if (currentLoopRegion.hasBounds || currentLoopRegion.isActive) {
            currentLoopRegion = LoopRegion()
            mediaSession?.setSessionExtras(currentLoopRegion.toSessionBundle())
        }
    }

    @OptIn(UnstableApi::class)
    private fun cancelLoopMessage() {
        loopMessage?.cancel()
        loopMessage = null
        loopMediaItemIndex = C.INDEX_UNSET
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val currentPlayer = mediaSession?.player
        if (currentPlayer == null || !currentPlayer.playWhenReady || currentPlayer.mediaItemCount == 0) {
            stopSelf()
        }
    }

    private fun startOrTransitionListeningSession(
        exoPlayer: ExoPlayer,
        mediaItem: MediaItem?,
        initialListenedMs: Long = 0L
    ) {
        val nowElapsed = SystemClock.elapsedRealtime()
        val nowWall = System.currentTimeMillis()
        val meta = extractTrackedTrackMeta(exoPlayer, mediaItem)
        val completed = if (meta != null) {
            listeningTracker.onTrackStarted(
                meta = meta,
                isPlaying = exoPlayer.isPlaying,
                elapsedRealtimeMs = nowElapsed,
                wallClockEpochMs = nowWall,
                initialListenedMs = initialListenedMs
            )
        } else {
            listeningTracker.flushAndClear(nowElapsed, nowWall)
        }
        completed?.let { appContainer?.persistListeningEvent(it) }

        if (meta != null) {
            resolveYoutubeReleaseYearAsync(meta, mediaItem)
        }
    }

    private fun resolveYoutubeReleaseYearAsync(meta: TrackedTrackMeta, mediaItem: MediaItem?) {
        val container = appContainer ?: return
        val uri = mediaItem?.localConfiguration?.uri
        val isYoutubeCandidate = (meta.sourceType == ListeningEventEntity.SOURCE_YOUTUBE_MUSIC ||
            meta.sourceType == ListeningEventEntity.SOURCE_DOWNLOADED) &&
            !meta.trackId.startsWith("local_") &&
            !meta.trackId.startsWith("archive_")
        if (!isYoutubeCandidate) return

        val videoId = if (uri?.scheme == "stream") {
            uri.host ?: uri.schemeSpecificPart.removePrefix("//")
        } else {
            meta.trackId
        }
        if (videoId.isBlank()) return

        container.innerTubeClient.getCachedReleaseYear(videoId)?.let { cachedYear ->
            listeningTracker.updateReleaseYear(meta.trackId, cachedYear, overwriteExisting = true)
            return
        }
        if (container.networkMonitor.isOnline.value == false) return

        releaseYearJob?.cancel()
        releaseYearJob = serviceScope.launch {
            val info = container.innerTubeClient.fetchPlayerTrackInfo(
                videoId = videoId,
                subtitleYearHint = meta.releaseYear
            )
            val resolvedYear = info?.releaseYear
            if (resolvedYear != null) {
                listeningTracker.updateReleaseYear(meta.trackId, resolvedYear, overwriteExisting = true)
            }
        }
    }

    @OptIn(UnstableApi::class)
    private fun extractReleaseYearFromMetadata(metadata: Metadata?): Int? {
        if (metadata == null) return null
        for (i in 0 until metadata.length()) {
            when (val entry = metadata[i]) {
                is androidx.media3.extractor.metadata.id3.TextInformationFrame -> {
                    val id = entry.id.uppercase()
                    if (id == "TDRC" || id == "TYER" || id == "TDOR" || id == "TDRL") {
                        val raw = entry.values.firstOrNull() ?: entry.value
                        ReleaseYearParser.parseLeadingYear(raw)?.let { return it }
                    }
                }
                is androidx.media3.extractor.metadata.flac.VorbisComment -> {
                    val key = entry.key.uppercase()
                    if (key == "DATE" || key == "YEAR" || key == "ORIGINALDATE" || key == "ORIGINALYEAR") {
                        ReleaseYearParser.parseLeadingYear(entry.value)?.let { return it }
                    }
                }
            }
        }
        return null
    }

    private fun flushAndPersistListeningSession() {
        val completed = listeningTracker.flushAndClear(
            elapsedRealtimeMs = SystemClock.elapsedRealtime(),
            wallClockEpochMs = System.currentTimeMillis()
        )
        completed?.let { appContainer?.persistListeningEvent(it) }
    }

    private fun extractTrackedTrackMeta(exoPlayer: ExoPlayer, mediaItem: MediaItem?): TrackedTrackMeta? {
        if (mediaItem == null) return null
        val metadata = mediaItem.mediaMetadata
        val title = metadata.title?.toString()?.trim().orEmpty()
        if (title.isBlank()) return null

        val artist = metadata.artist?.toString()?.trim()?.takeIf { it.isNotBlank() } ?: "Unknown Artist"
        val album = metadata.albumTitle?.toString()?.trim()?.takeIf { it.isNotBlank() }
        val extras = metadata.extras
        val rawUri = mediaItem.localConfiguration?.uri
        val rawUriString = rawUri?.toString().orEmpty()

        val canonicalTrackId = extras?.getString(EXTRA_RECAP_TRACK_ID)?.takeIf { it.isNotBlank() }
            ?: when {
                rawUri?.scheme == "stream" -> rawUri.host ?: rawUri.schemeSpecificPart.removePrefix("//")
                mediaItem.mediaId.isNotBlank() && mediaItem.mediaId.all { it.isDigit() } -> "local_${mediaItem.mediaId}"
                mediaItem.mediaId.isNotBlank() -> mediaItem.mediaId
                rawUriString.isNotBlank() -> rawUriString
                else -> "${artist.lowercase()}_${title.lowercase()}"
            }

        val sourceType = extras?.getString(EXTRA_RECAP_SOURCE_TYPE)?.takeIf { it.isNotBlank() }
            ?: when {
                rawUriString.contains("archive.org", ignoreCase = true) ||
                    canonicalTrackId.startsWith("archive_", ignoreCase = true) ->
                    ListeningEventEntity.SOURCE_ARCHIVE
                rawUri?.scheme == "stream" -> ListeningEventEntity.SOURCE_YOUTUBE_MUSIC
                else -> ListeningEventEntity.SOURCE_LOCAL
            }

        val artUri = metadata.artworkUri
        val localArtPath = extras?.getString(EXTRA_RECAP_LOCAL_ARTWORK_PATH)?.takeIf { it.isNotBlank() }
            ?: artUri?.takeIf { it.scheme == "file" }?.path
        val artworkUrl = extras?.getString(EXTRA_RECAP_ARTWORK_URL)?.takeIf { it.isNotBlank() }
            ?: artUri?.takeIf { it.scheme != "file" }?.toString()

        val exoDuration = exoPlayer.duration.takeIf { it > 0L } ?: 0L
        val extraDuration = extras?.getLong(EXTRA_RECAP_DURATION_MS, 0L)?.takeIf { it > 0L } ?: 0L
        val durationMs = if (exoDuration > 0L) exoDuration else extraDuration

        val extraYear = if (extras != null && extras.containsKey(EXTRA_RECAP_RELEASE_YEAR)) {
            ReleaseYearParser.normalizeYear(extras.getInt(EXTRA_RECAP_RELEASE_YEAR))
        } else {
            null
        }
        val releaseYear = extraYear
            ?: ReleaseYearParser.normalizeYear(metadata.releaseYear)
            ?: ReleaseYearParser.normalizeYear(metadata.recordingYear)
            ?: ReleaseYearParser.normalizeYear(exoPlayer.mediaMetadata.releaseYear)
            ?: ReleaseYearParser.normalizeYear(exoPlayer.mediaMetadata.recordingYear)

        return TrackedTrackMeta(
            trackId = canonicalTrackId,
            title = title,
            artist = artist,
            album = album,
            artworkUrl = artworkUrl,
            localArtworkPath = localArtPath,
            sourceType = sourceType,
            trackDurationMs = durationMs,
            releaseYear = releaseYear
        )
    }

    private fun initializeWidgetSync() {
        appContainer?.lyricsRepository?.let { lyricsRepo ->
            widgetLyricsSync = WidgetLyricsSync(
                context = applicationContext,
                scope = serviceScope,
                lyricsRepository = lyricsRepo,
                positionProvider = { activeManaged?.exoPlayer?.currentPosition ?: 0L },
                durationProvider = { activeManaged?.exoPlayer?.duration ?: 0L }
            )
        }

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                when (intent?.action) {
                    Intent.ACTION_SCREEN_ON -> widgetLyricsSync?.setScreenInteractive(true)
                    Intent.ACTION_SCREEN_OFF -> widgetLyricsSync?.setScreenInteractive(false)
                }
            }
        }
        screenStateReceiver = receiver
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
        }
        ContextCompat.registerReceiver(
            this,
            receiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        widgetLyricsSync?.refreshInteractiveState()

        serviceScope.launch {
            MusicWidgetUpdater.refreshPlacedWidgetsCount(applicationContext)
            MusicWidgetUpdater.hasPlacedWidgets.collectLatest { hasWidgets ->
                widgetLyricsSync?.setHasPlacedWidgets(hasWidgets)
                if (hasWidgets) {
                    pushCurrentWidgetTrackState()
                }
            }
        }

        preferencesManager?.let { prefs ->
            serviceScope.launch {
                prefs.appearancePreferencesFlow
                    .map { it.widgetTransparencyMode to it.widgetShowLyrics }
                    .distinctUntilChanged()
                    .collectLatest { (mode, showLyrics) ->
                        latestWidgetPrefs = mode to showLyrics
                        widgetLyricsSync?.setShowLyricsEnabled(showLyrics)
                        MusicWidgetUpdater.syncPreferences(applicationContext, mode, showLyrics)
                    }
            }
        }

        appContainer?.database?.favoriteDao()?.let { favDao ->
            serviceScope.launch {
                favDao.getAllFavoriteSongIds().collectLatest { ids ->
                    val nextSet = ids.toSet()
                    if (favoriteSongIds != nextSet) {
                        favoriteSongIds = nextSet
                        if (activeManaged?.exoPlayer?.currentMediaItem != null) {
                            pushCurrentWidgetTrackState()
                        }
                    }
                }
            }
        }

        spatialAudioController?.let { spatialCtrl ->
            serviceScope.launch {
                spatialCtrl.statusFlow
                    .map { it.activeMode to it.activeBadgeLabel }
                    .distinctUntilChanged()
                    .collectLatest {
                        if (activeManaged?.exoPlayer?.currentMediaItem != null) {
                            pushCurrentWidgetTrackState()
                        }
                    }
            }
        }
    }

    private fun pushCurrentWidgetTrackState(forceNotPlaying: Boolean = false) {
        val exo = activeManaged?.exoPlayer ?: return
        val mediaItem = exo.currentMediaItem
        if (mediaItem == null) {
            widgetSyncJob?.cancel()
            widgetSyncJob = serviceScope.launch {
                MusicWidgetUpdater.clearToIdle(applicationContext)
            }
            return
        }

        val metadata = mediaItem.mediaMetadata
        val title = metadata.title?.toString()?.trim().orEmpty()
        if (title.isBlank()) return

        val artist = metadata.artist?.toString()?.trim()?.takeIf { it.isNotBlank() } ?: "Unknown Artist"
        val songId = WidgetMediaHelper.extractSongId(mediaItem)
        val isFav = songId != 0L && favoriteSongIds.contains(songId)
        val formatLabel = WidgetMediaHelper.resolveWidgetFormatLabel(
            tracks = exo.currentTracks,
            spatialStatus = spatialAudioController?.statusFlow?.value,
            mediaItem = mediaItem
        )
        val extras = metadata.extras
        val localArtPath = extras?.getString(EXTRA_RECAP_LOCAL_ARTWORK_PATH)
            ?.takeIf { it.isNotBlank() }
            ?: metadata.artworkUri?.takeIf { it.scheme == "file" }?.path

        val snapshot = WidgetTrackSnapshot(
            hasActiveTrack = true,
            songId = songId,
            title = title,
            artist = artist,
            isPlaying = if (forceNotPlaying) false else exo.isPlaying,
            isFavorite = isFav,
            formatLabel = formatLabel,
            artworkUri = metadata.artworkUri,
            localArtworkPath = localArtPath
        )
        val prefsPair = latestWidgetPrefs
        widgetSyncJob?.cancel()
        widgetSyncJob = serviceScope.launch {
            MusicWidgetUpdater.syncTrackState(
                context = applicationContext,
                snapshot = snapshot,
                transparencyMode = prefsPair?.first,
                showLyricsEnabled = prefsPair?.second
            )
        }
    }

    override fun onDestroy() {
        flushAndPersistListeningSession()
        stopCrossfadeWatcher()
        cancelCrossfade()
        loudnessJob?.cancel()
        releaseYearJob?.cancel()
        widgetSyncJob?.cancel()
        widgetLyricsSync?.destroy()
        widgetLyricsSync = null
        screenStateReceiver?.let { receiver ->
            runCatching { unregisterReceiver(receiver) }
            screenStateReceiver = null
        }
        val currentItem = activeManaged?.exoPlayer?.currentMediaItem
        if (currentItem != null) {
            val metadata = currentItem.mediaMetadata
            val title = metadata.title?.toString()?.trim().orEmpty()
            if (title.isNotBlank()) {
                val songId = WidgetMediaHelper.extractSongId(currentItem)
                val snapshot = WidgetTrackSnapshot(
                    hasActiveTrack = true,
                    songId = songId,
                    title = title,
                    artist = metadata.artist?.toString()?.trim()?.takeIf { it.isNotBlank() } ?: "Unknown Artist",
                    isPlaying = false,
                    isFavorite = songId != 0L && favoriteSongIds.contains(songId),
                    formatLabel = WidgetMediaHelper.resolveWidgetFormatLabel(
                        tracks = activeManaged?.exoPlayer?.currentTracks ?: Tracks.EMPTY,
                        spatialStatus = spatialAudioController?.statusFlow?.value,
                        mediaItem = currentItem
                    ),
                    artworkUri = metadata.artworkUri,
                    localArtworkPath = metadata.extras?.getString(EXTRA_RECAP_LOCAL_ARTWORK_PATH)
                        ?.takeIf { it.isNotBlank() }
                        ?: metadata.artworkUri?.takeIf { it.scheme == "file" }?.path
                )
                val appCtx = applicationContext
                val prefsPair = latestWidgetPrefs
                CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                    MusicWidgetUpdater.syncTrackState(
                        context = appCtx,
                        snapshot = snapshot,
                        transparencyMode = prefsPair?.first,
                        showLyricsEnabled = prefsPair?.second
                    )
                }
            }
        }
        cancelLoopMessage()
        serviceScope.cancel()
        activeManaged?.exoPlayer?.removeListener(activePlayerListener)
        mediaSession?.run {
            release()
            mediaSession = null
        }
        releaseManagedPlayer(activeManaged)
        activeManaged = null
        spatialAudioController?.stop()
        spatialAudioController = null
        super.onDestroy()
    }
}
