package com.victustune.player.ui.widget

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.victustune.player.MainActivity
import com.victustune.player.VictusTuneApp
import com.victustune.player.playback.PlaybackService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

private enum class TransportCommand {
    PLAY_PAUSE,
    NEXT,
    PREVIOUS
}

class PlayPauseWidgetAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters
    ) {
        dispatchTransportCommand(context, TransportCommand.PLAY_PAUSE)
    }
}

class NextWidgetAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters
    ) {
        dispatchTransportCommand(context, TransportCommand.NEXT)
    }
}

class PreviousWidgetAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters
    ) {
        dispatchTransportCommand(context, TransportCommand.PREVIOUS)
    }
}

class ToggleFavoriteWidgetAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters
    ) {
        val app = context.applicationContext as? VictusTuneApp ?: return
        val container = app.container

        val activeSong = container.musicController.playbackState.value.currentSong
            ?: resolveCurrentSongFromMediaController(context)
            ?: return

        withContext(Dispatchers.IO) {
            container.playlistRepository.toggleFavorite(activeSong)
            val nowFavorite = container.playlistRepository.isFavorite(activeSong.id)
            val manager = GlanceAppWidgetManager(context)
            val ids = manager.getGlanceIds(MusicGlanceWidget::class.java)
            val widget = MusicGlanceWidget()
            ids.forEach { id ->
                updateAppWidgetState(context, PreferencesGlanceStateDefinition, id) { prefs ->
                    prefs.toMutablePreferences().apply {
                        this[WidgetStateKeys.IS_FAVORITE] = nowFavorite
                    }
                }
                widget.update(context, id)
            }
        }
    }
}

private suspend fun dispatchTransportCommand(
    context: Context,
    command: TransportCommand
) {
    val sessionToken = SessionToken(
        context,
        ComponentName(context, PlaybackService::class.java)
    )
    var future: ListenableFuture<MediaController>? = null
    try {
        val controller = withTimeoutOrNull(4_000L) {
            val built = withContext(Dispatchers.Main.immediate) {
                MediaController.Builder(context, sessionToken).buildAsync()
            }
            future = built
            built.await()
        } ?: return

        withContext(Dispatchers.Main.immediate) {
            if (controller.mediaItemCount == 0) {
                if (command == TransportCommand.PLAY_PAUSE) {
                    val launchIntent = Intent(context, MainActivity::class.java).apply {
                        action = "com.victustune.player.widget.OPEN_APP"
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                            Intent.FLAG_ACTIVITY_CLEAR_TOP or
                            Intent.FLAG_ACTIVITY_SINGLE_TOP
                    }
                    runCatching { context.startActivity(launchIntent) }
                }
                return@withContext
            }

            when (command) {
                TransportCommand.PLAY_PAUSE -> {
                    if (controller.isPlaying) {
                        controller.pause()
                    } else {
                        if (controller.playbackState == Player.STATE_IDLE) {
                            controller.prepare()
                        }
                        controller.play()
                    }
                }
                TransportCommand.NEXT -> {
                    if (controller.hasNextMediaItem()) {
                        controller.seekToNextMediaItem()
                        if (controller.playbackState == Player.STATE_IDLE) {
                            controller.prepare()
                        }
                        controller.play()
                    }
                }
                TransportCommand.PREVIOUS -> {
                    if (controller.currentPosition > 3_000L) {
                        controller.seekTo(0L)
                    } else if (controller.hasPreviousMediaItem()) {
                        controller.seekToPreviousMediaItem()
                        if (controller.playbackState == Player.STATE_IDLE) {
                            controller.prepare()
                        }
                        controller.play()
                    } else {
                        controller.seekTo(0L)
                    }
                }
            }
        }
    } catch (_: Throwable) {
        // Safely ignore transient controller connection failures
    } finally {
        val f = future
        if (f != null) {
            withContext(Dispatchers.Main.immediate) {
                runCatching { MediaController.releaseFuture(f) }
            }
        }
    }
}

private suspend fun resolveCurrentSongFromMediaController(context: Context) =
    withTimeoutOrNull(3_000L) {
        val sessionToken = SessionToken(
            context,
            ComponentName(context, PlaybackService::class.java)
        )
        var future: ListenableFuture<MediaController>? = null
        try {
            val built = withContext(Dispatchers.Main.immediate) {
                MediaController.Builder(context, sessionToken).buildAsync()
            }
            future = built
            val controller = built.await()
            withContext(Dispatchers.Main.immediate) {
                WidgetMediaHelper.mediaItemToSong(controller.currentMediaItem)
            }
        } catch (_: Throwable) {
            null
        } finally {
            val f = future
            if (f != null) {
                withContext(Dispatchers.Main.immediate) {
                    runCatching { MediaController.releaseFuture(f) }
                }
            }
        }
    }
