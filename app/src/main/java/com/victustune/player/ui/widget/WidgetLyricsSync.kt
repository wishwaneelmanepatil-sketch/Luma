package com.victustune.player.ui.widget

import android.content.Context
import android.os.PowerManager
import com.victustune.player.data.lyrics.LyricsRepository
import com.victustune.player.data.lyrics.LyricsResult
import com.victustune.player.data.lyrics.TimedLyricLine
import com.victustune.player.data.lyrics.findActiveLyricIndex
import com.victustune.player.data.model.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Battery-safe exact next-line lyric scheduler for the home screen widget.
 *
 * Performs ZERO background work unless all 4 conditions are satisfied:
 * 1. `showLyricsEnabled == true` in DataStore
 * 2. At least one widget is placed on the home screen
 * 3. `isPlaying == true`
 * 4. Device screen is interactive (`PowerManager.isInteractive == true`)
 */
class WidgetLyricsSync(
    private val context: Context,
    private val scope: CoroutineScope,
    private val lyricsRepository: LyricsRepository,
    private val positionProvider: () -> Long,
    private val durationProvider: () -> Long
) {
    companion object {
        private const val MIN_UPDATE_INTERVAL_MS = 800L
        private const val LONG_INSTRUMENTAL_PAUSE_MS = 6_000L
        private const val INSTRUMENTAL_CUE = "♪  •  •  •"
    }

    private val powerManager: PowerManager? =
        context.getSystemService(Context.POWER_SERVICE) as? PowerManager

    private var showLyricsEnabled: Boolean = true
    private var hasPlacedWidgets: Boolean = false
    private var isPlaying: Boolean = false
    private var isScreenInteractive: Boolean = powerManager?.isInteractive ?: true

    private var activeSong: Song? = null
    private var activeLyrics: LyricsResult? = null

    private var observeLyricsJob: Job? = null
    private var fetchLyricsJob: Job? = null
    private var schedulerJob: Job? = null

    fun setShowLyricsEnabled(enabled: Boolean) {
        if (showLyricsEnabled == enabled) return
        showLyricsEnabled = enabled
        if (!enabled) {
            stopAllWorkAndClearLyrics()
        } else {
            restartObservationIfNeeded()
            resyncNow()
        }
    }

    fun setHasPlacedWidgets(hasWidgets: Boolean) {
        if (hasPlacedWidgets == hasWidgets) return
        hasPlacedWidgets = hasWidgets
        if (!hasWidgets) {
            stopAllWork()
        } else {
            restartObservationIfNeeded()
            resyncNow()
        }
    }

    fun setIsPlaying(playing: Boolean) {
        if (isPlaying == playing) return
        isPlaying = playing
        if (!playing) {
            cancelScheduler()
        } else {
            restartObservationIfNeeded()
            resyncNow()
        }
    }

    fun setScreenInteractive(interactive: Boolean) {
        if (isScreenInteractive == interactive) return
        isScreenInteractive = interactive
        if (!interactive) {
            cancelScheduler()
        } else {
            restartObservationIfNeeded()
            resyncNow()
        }
    }

    fun refreshInteractiveState() {
        setScreenInteractive(powerManager?.isInteractive ?: true)
    }

    fun onTrackChanged(song: Song?) {
        val sameTrack = song != null && activeSong?.let {
            lyricsRepository.trackCacheKey(it) == lyricsRepository.trackCacheKey(song)
        } == true

        activeSong = song
        if (!sameTrack) {
            activeLyrics = null
            cancelAllJobs()
            scope.launch(Dispatchers.Main.immediate) {
                MusicWidgetUpdater.syncLyricsState(context, WidgetLyricsSnapshot())
            }
            restartObservationIfNeeded()
        }
    }

    fun onSeekOrDiscontinuity() {
        if (allConditionsMet()) {
            resyncNow()
        }
    }

    fun destroy() {
        cancelAllJobs()
        activeSong = null
        activeLyrics = null
    }

    private fun canObserveLyrics(): Boolean {
        return showLyricsEnabled && hasPlacedWidgets && activeSong != null
    }

    private fun allConditionsMet(): Boolean {
        val screenAwake = powerManager?.isInteractive ?: isScreenInteractive
        isScreenInteractive = screenAwake
        return showLyricsEnabled && hasPlacedWidgets && isPlaying && screenAwake && activeSong != null
    }

    private fun restartObservationIfNeeded() {
        val song = activeSong
        if (!canObserveLyrics() || song == null) {
            cancelLyricsObservation()
            return
        }
        if (observeLyricsJob?.isActive == true) return

        val cacheKey = lyricsRepository.trackCacheKey(song)
        observeLyricsJob = scope.launch(Dispatchers.Main.immediate) {
            var fetchRequested = false
            lyricsRepository.observeCachedLyrics(cacheKey).collectLatest { cached ->
                if (cached != null) {
                    activeLyrics = cached
                    resyncNow()
                } else {
                    activeLyrics = null
                    MusicWidgetUpdater.syncLyricsState(context, WidgetLyricsSnapshot())
                    if (!fetchRequested && allConditionsMet()) {
                        fetchRequested = true
                        fetchLyricsIfMissing(song)
                    }
                }
            }
        }
    }

    private fun fetchLyricsIfMissing(song: Song) {
        if (fetchLyricsJob?.isActive == true) return
        val expectedKey = lyricsRepository.trackCacheKey(song)
        fetchLyricsJob = scope.launch(Dispatchers.IO) {
            val result = runCatching { lyricsRepository.loadLyricsForSong(song) }.getOrNull()
            if (result != null && activeSong?.let { lyricsRepository.trackCacheKey(it) } == expectedKey) {
                scope.launch(Dispatchers.Main.immediate) {
                    activeLyrics = result
                    resyncNow()
                }
            }
        }
    }

    private fun resyncNow() {
        cancelScheduler()
        if (!allConditionsMet()) return

        val song = activeSong ?: return
        val lyrics = activeLyrics
        if (lyrics == null) {
            if (fetchLyricsJob?.isActive != true) {
                fetchLyricsIfMissing(song)
            }
            return
        }

        when (lyrics) {
            is LyricsResult.Synced -> {
                if (lyrics.lines.isEmpty()) {
                    scope.launch(Dispatchers.Main.immediate) {
                        MusicWidgetUpdater.syncLyricsState(context, WidgetLyricsSnapshot())
                    }
                    return
                }
                startSyncedScheduler(lyrics.lines, lyrics.offsetMs)
            }
            is LyricsResult.Plain -> {
                val firstLine = lyrics.lyrics
                    .lineSequence()
                    .map { it.trim() }
                    .firstOrNull { it.isNotEmpty() }
                    .orEmpty()
                scope.launch(Dispatchers.Main.immediate) {
                    MusicWidgetUpdater.syncLyricsState(
                        context,
                        WidgetLyricsSnapshot(
                            previousLyric = "",
                            currentLyric = firstLine,
                            nextLyric = "",
                            hasSyncedLyrics = false
                        )
                    )
                }
            }
            is LyricsResult.Unavailable,
            LyricsResult.Idle,
            LyricsResult.Loading -> {
                scope.launch(Dispatchers.Main.immediate) {
                    MusicWidgetUpdater.syncLyricsState(context, WidgetLyricsSnapshot())
                }
            }
        }
    }

    private fun startSyncedScheduler(lines: List<TimedLyricLine>, offsetMs: Long) {
        schedulerJob = scope.launch(Dispatchers.Main.immediate) {
            while (isActive && allConditionsMet()) {
                val currentPosMs = positionProvider().coerceAtLeast(0L)
                val totalDurationMs = durationProvider().coerceAtLeast(0L)
                val step = computeStep(lines, offsetMs, currentPosMs, totalDurationMs)

                MusicWidgetUpdater.syncLyricsState(context, step.snapshot)

                val delayMs = step.nextWakeDelayMs ?: break
                delay(delayMs.coerceAtLeast(MIN_UPDATE_INTERVAL_MS))
            }
        }
    }

    private data class SyncStep(
        val snapshot: WidgetLyricsSnapshot,
        val nextWakeDelayMs: Long?
    )

    private fun computeStep(
        lines: List<TimedLyricLine>,
        offsetMs: Long,
        currentPosMs: Long,
        totalDurationMs: Long
    ): SyncStep {
        val adjustedPos = currentPosMs - offsetMs
        val firstLine = lines.first()

        // Intro instrumental gap before first lyric line
        if (adjustedPos < firstLine.startTimeMs) {
            val wakeAtPosMs = firstLine.startTimeMs + offsetMs
            val waitMs = (wakeAtPosMs - currentPosMs).coerceAtLeast(MIN_UPDATE_INTERVAL_MS)
            return SyncStep(
                snapshot = WidgetLyricsSnapshot(
                    previousLyric = "",
                    currentLyric = INSTRUMENTAL_CUE,
                    nextLyric = firstLine.text,
                    hasSyncedLyrics = true
                ),
                nextWakeDelayMs = waitMs
            )
        }

        val activeIndex = findActiveLyricIndex(lines, adjustedPos)
        val currentLine = lines[activeIndex]
        val prevLine = lines.getOrNull(activeIndex - 1)
        val nextLine = lines.getOrNull(activeIndex + 1)

        // Check if we are inside a long (> 6s) instrumental pause after currentLine.endTimeMs
        val gapAfterCurrent = if (nextLine != null) {
            nextLine.startTimeMs - currentLine.endTimeMs
        } else if (totalDurationMs > currentLine.endTimeMs) {
            totalDurationMs - currentLine.endTimeMs
        } else {
            0L
        }

        val hasLongGapAfterCurrent = currentLine.endTimeMs > currentLine.startTimeMs &&
            gapAfterCurrent > LONG_INSTRUMENTAL_PAUSE_MS

        if (hasLongGapAfterCurrent) {
            if (adjustedPos <= currentLine.endTimeMs) {
                val wakeAtPosMs = currentLine.endTimeMs + offsetMs
                val waitMs = (wakeAtPosMs - currentPosMs).coerceAtLeast(MIN_UPDATE_INTERVAL_MS)
                return SyncStep(
                    snapshot = WidgetLyricsSnapshot(
                        previousLyric = prevLine?.text.orEmpty(),
                        currentLyric = currentLine.text,
                        nextLyric = nextLine?.text.orEmpty(),
                        hasSyncedLyrics = true
                    ),
                    nextWakeDelayMs = waitMs
                )
            } else {
                val wakeAtPosMs = nextLine?.let { it.startTimeMs + offsetMs }
                val waitMs = wakeAtPosMs?.let { (it - currentPosMs).coerceAtLeast(MIN_UPDATE_INTERVAL_MS) }
                return SyncStep(
                    snapshot = WidgetLyricsSnapshot(
                        previousLyric = currentLine.text,
                        currentLyric = INSTRUMENTAL_CUE,
                        nextLyric = nextLine?.text.orEmpty(),
                        hasSyncedLyrics = true
                    ),
                    nextWakeDelayMs = waitMs
                )
            }
        }

        val nextWakeDelayMs = nextLine?.let { next ->
            ((next.startTimeMs + offsetMs) - currentPosMs).coerceAtLeast(MIN_UPDATE_INTERVAL_MS)
        }

        return SyncStep(
            snapshot = WidgetLyricsSnapshot(
                previousLyric = prevLine?.text.orEmpty(),
                currentLyric = currentLine.text,
                nextLyric = nextLine?.text.orEmpty(),
                hasSyncedLyrics = true
            ),
            nextWakeDelayMs = nextWakeDelayMs
        )
    }

    private fun stopAllWorkAndClearLyrics() {
        cancelAllJobs()
        scope.launch(Dispatchers.Main.immediate) {
            MusicWidgetUpdater.syncLyricsState(context, WidgetLyricsSnapshot())
        }
    }

    private fun stopAllWork() {
        cancelAllJobs()
    }

    private fun cancelLyricsObservation() {
        observeLyricsJob?.cancel()
        observeLyricsJob = null
        fetchLyricsJob?.cancel()
        fetchLyricsJob = null
    }

    private fun cancelScheduler() {
        schedulerJob?.cancel()
        schedulerJob = null
    }

    private fun cancelAllJobs() {
        cancelScheduler()
        cancelLyricsObservation()
    }
}
