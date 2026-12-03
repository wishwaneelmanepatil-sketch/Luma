package com.victustune.player.ui.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.state.GlanceStateDefinition
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.victustune.player.MainActivity
import com.victustune.player.R
import com.victustune.player.data.model.WidgetTransparencyMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class MusicGlanceWidget : GlanceAppWidget() {

    override val stateDefinition: GlanceStateDefinition<*> = PreferencesGlanceStateDefinition

    companion object {
        private val COMPACT_SQUARE = DpSize(110.dp, 110.dp)
        private val WIDE_PILL = DpSize(240.dp, 56.dp)
        private val HERO_CARD = DpSize(240.dp, 110.dp)
        private val TALL_LYRICS = DpSize(240.dp, 180.dp)
    }

    override val sizeMode: SizeMode = SizeMode.Responsive(
        setOf(COMPACT_SQUARE, WIDE_PILL, HERO_CARD, TALL_LYRICS)
    )

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            val prefs = currentState<Preferences>()
            val hasActiveTrack = prefs[WidgetStateKeys.HAS_ACTIVE_TRACK] ?: false
            val title = prefs[WidgetStateKeys.TITLE].orEmpty()
            val artist = prefs[WidgetStateKeys.ARTIST].orEmpty()
            val isPlaying = prefs[WidgetStateKeys.IS_PLAYING] ?: false
            val isFavorite = prefs[WidgetStateKeys.IS_FAVORITE] ?: false
            val formatLabel = prefs[WidgetStateKeys.FORMAT_LABEL].orEmpty()
            val artRevision = prefs[WidgetStateKeys.ART_REVISION] ?: 0L
            val transparencyMode = runCatching {
                WidgetTransparencyMode.valueOf(
                    prefs[WidgetStateKeys.TRANSPARENCY_MODE] ?: WidgetTransparencyMode.ULTRA_CLEAR.name
                )
            }.getOrDefault(WidgetTransparencyMode.ULTRA_CLEAR)
            val showLyricsEnabled = prefs[WidgetStateKeys.SHOW_LYRICS_ENABLED] ?: true
            val previousLyric = prefs[WidgetStateKeys.PREVIOUS_LYRIC].orEmpty()
            val currentLyric = prefs[WidgetStateKeys.CURRENT_LYRIC].orEmpty()
            val nextLyric = prefs[WidgetStateKeys.NEXT_LYRIC].orEmpty()

            val (artBitmap, glowBitmap) = MusicWidgetUpdater.getWidgetBitmaps(context, artRevision)

            GlassWidgetContainer(
                transparencyMode = transparencyMode,
                glowBitmap = if (hasActiveTrack && transparencyMode == WidgetTransparencyMode.POSTER_GLOW) {
                    glowBitmap
                } else {
                    null
                }
            ) {
                val size = LocalSize.current
                if (!hasActiveTrack || title.isBlank()) {
                    IdleWidgetContent(
                        context = context,
                        size = size
                    )
                } else {
                    when {
                        size.width >= 200.dp && size.height >= 165.dp -> {
                            TallLyricsCard(
                                context = context,
                                title = title,
                                artist = artist,
                                isPlaying = isPlaying,
                                isFavorite = isFavorite,
                                formatLabel = formatLabel,
                                artBitmap = artBitmap,
                                showLyricsEnabled = showLyricsEnabled,
                                previousLyric = previousLyric,
                                currentLyric = currentLyric,
                                nextLyric = nextLyric
                            )
                        }
                        size.width >= 200.dp && size.height >= 100.dp -> {
                            HeroPlayerCard(
                                context = context,
                                title = title,
                                artist = artist,
                                isPlaying = isPlaying,
                                isFavorite = isFavorite,
                                formatLabel = formatLabel,
                                artBitmap = artBitmap,
                                showLyricsEnabled = showLyricsEnabled,
                                currentLyric = currentLyric
                            )
                        }
                        size.width >= 200.dp -> {
                            WidePillBar(
                                context = context,
                                title = title,
                                artist = artist,
                                isPlaying = isPlaying,
                                artBitmap = artBitmap
                            )
                        }
                        else -> {
                            CompactSquareCard(
                                context = context,
                                title = title,
                                isPlaying = isPlaying,
                                artBitmap = artBitmap
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GlassWidgetContainer(
    transparencyMode: WidgetTransparencyMode,
    glowBitmap: Bitmap?,
    content: @Composable () -> Unit
) {
    val bgDrawable = when (transparencyMode) {
        WidgetTransparencyMode.BALANCED -> R.drawable.widget_glass_bg_balanced
        WidgetTransparencyMode.ULTRA_CLEAR,
        WidgetTransparencyMode.POSTER_GLOW -> R.drawable.widget_glass_bg_clear
    }

    Box(
        modifier = GlanceModifier
            .fillMaxSize()
            .cornerRadius(26.dp)
    ) {
        if (glowBitmap != null) {
            Image(
                provider = ImageProvider(glowBitmap),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = GlanceModifier
                    .fillMaxSize()
                    .cornerRadius(26.dp)
            )
        }

        Box(
            modifier = GlanceModifier
                .fillMaxSize()
                .background(ImageProvider(bgDrawable))
                .cornerRadius(26.dp)
        ) {
            content()
        }
    }
}

@Composable
private fun IdleWidgetContent(
    context: Context,
    size: DpSize
) {
    val openApp = openAppAction(context, openNowPlaying = false, openLyrics = false)
    val isWide = size.width >= 200.dp
    val isTall = size.height >= 100.dp

    if (isWide && !isTall) {
        Row(
            modifier = GlanceModifier
                .fillMaxSize()
                .clickable(openApp)
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = GlanceModifier
                    .size(38.dp)
                    .background(ImageProvider(R.drawable.widget_art_placeholder))
                    .cornerRadius(12.dp),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    provider = ImageProvider(R.drawable.ic_luma_logo),
                    contentDescription = "Luma",
                    modifier = GlanceModifier.size(22.dp)
                )
            }
            Spacer(modifier = GlanceModifier.width(12.dp))
            Column(modifier = GlanceModifier.defaultWeight()) {
                Text(
                    text = "Ready to play",
                    style = TextStyle(
                        color = ColorProvider(Color.White),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    maxLines = 1
                )
                Text(
                    text = "Tap to open Luma",
                    style = TextStyle(
                        color = ColorProvider(Color(0xB3FFFFFF)),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium
                    ),
                    maxLines = 1
                )
            }
        }
    } else {
        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .clickable(openApp)
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = GlanceModifier
                    .size(if (isTall) 48.dp else 40.dp)
                    .background(ImageProvider(R.drawable.widget_art_placeholder))
                    .cornerRadius(14.dp),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    provider = ImageProvider(R.drawable.ic_luma_logo),
                    contentDescription = "Luma",
                    modifier = GlanceModifier.size(if (isTall) 28.dp else 24.dp)
                )
            }
            Spacer(modifier = GlanceModifier.height(8.dp))
            Text(
                text = "Ready to play",
                style = TextStyle(
                    color = ColorProvider(Color.White),
                    fontSize = if (isTall) 14.sp else 12.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                ),
                maxLines = 1
            )
            if (isTall) {
                Spacer(modifier = GlanceModifier.height(2.dp))
                Text(
                    text = "Tap to open Luma",
                    style = TextStyle(
                        color = ColorProvider(Color(0xADFFFFFF)),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center
                    ),
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun CompactSquareCard(
    context: Context,
    title: String,
    isPlaying: Boolean,
    artBitmap: Bitmap?
) {
    val openNowPlaying = openAppAction(context, openNowPlaying = true, openLyrics = false)
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .clickable(openNowPlaying)
            .padding(10.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = GlanceModifier
                .fillMaxWidth()
                .defaultWeight(),
            contentAlignment = Alignment.TopStart
        ) {
            WidgetArtwork(
                artBitmap = artBitmap,
                size = 56.dp,
                cornerRadius = 14.dp
            )
        }
        Spacer(modifier = GlanceModifier.height(6.dp))
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                style = TextStyle(
                    color = ColorProvider(Color.White),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                ),
                maxLines = 1,
                modifier = GlanceModifier.defaultWeight()
            )
            Spacer(modifier = GlanceModifier.width(6.dp))
            GlassCircleButton(
                drawableRes = if (isPlaying) R.drawable.ic_widget_pause else R.drawable.ic_widget_play,
                contentDescription = if (isPlaying) "Pause" else "Play",
                isPrimary = true,
                buttonSize = 34.dp,
                iconSize = 18.dp,
                onClick = actionRunCallback<PlayPauseWidgetAction>()
            )
        }
    }
}

@Composable
private fun WidePillBar(
    context: Context,
    title: String,
    artist: String,
    isPlaying: Boolean,
    artBitmap: Bitmap?
) {
    val openNowPlaying = openAppAction(context, openNowPlaying = true, openLyrics = false)
    Row(
        modifier = GlanceModifier
            .fillMaxSize()
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = GlanceModifier
                .defaultWeight()
                .clickable(openNowPlaying),
            verticalAlignment = Alignment.CenterVertically
        ) {
            WidgetArtwork(
                artBitmap = artBitmap,
                size = 40.dp,
                cornerRadius = 11.dp
            )
            Spacer(modifier = GlanceModifier.width(10.dp))
            Column(modifier = GlanceModifier.defaultWeight()) {
                Text(
                    text = title,
                    style = TextStyle(
                        color = ColorProvider(Color.White),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    maxLines = 1
                )
                Text(
                    text = artist,
                    style = TextStyle(
                        color = ColorProvider(Color(0xB8FFFFFF)),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    ),
                    maxLines = 1
                )
            }
        }
        Spacer(modifier = GlanceModifier.width(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            GlassCircleButton(
                drawableRes = R.drawable.ic_widget_previous,
                contentDescription = "Previous",
                isPrimary = false,
                buttonSize = 32.dp,
                iconSize = 16.dp,
                onClick = actionRunCallback<PreviousWidgetAction>()
            )
            Spacer(modifier = GlanceModifier.width(6.dp))
            GlassCircleButton(
                drawableRes = if (isPlaying) R.drawable.ic_widget_pause else R.drawable.ic_widget_play,
                contentDescription = if (isPlaying) "Pause" else "Play",
                isPrimary = true,
                buttonSize = 36.dp,
                iconSize = 18.dp,
                onClick = actionRunCallback<PlayPauseWidgetAction>()
            )
            Spacer(modifier = GlanceModifier.width(6.dp))
            GlassCircleButton(
                drawableRes = R.drawable.ic_widget_next,
                contentDescription = "Next",
                isPrimary = false,
                buttonSize = 32.dp,
                iconSize = 16.dp,
                onClick = actionRunCallback<NextWidgetAction>()
            )
        }
    }
}

@Composable
private fun HeroPlayerCard(
    context: Context,
    title: String,
    artist: String,
    isPlaying: Boolean,
    isFavorite: Boolean,
    formatLabel: String,
    artBitmap: Bitmap?,
    showLyricsEnabled: Boolean,
    currentLyric: String
) {
    val openNowPlaying = openAppAction(context, openNowPlaying = true, openLyrics = false)
    val openLyrics = openAppAction(context, openNowPlaying = true, openLyrics = true)
    val hasInlineLyric = showLyricsEnabled && currentLyric.isNotBlank()

    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 9.dp)
    ) {
        // Top Header Row
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = GlanceModifier
                    .defaultWeight()
                    .clickable(openNowPlaying),
                verticalAlignment = Alignment.CenterVertically
            ) {
                WidgetArtwork(
                    artBitmap = artBitmap,
                    size = if (hasInlineLyric) 48.dp else 56.dp,
                    cornerRadius = 14.dp
                )
                Spacer(modifier = GlanceModifier.width(10.dp))
                Column(modifier = GlanceModifier.defaultWeight()) {
                    Text(
                        text = title,
                        style = TextStyle(
                            color = ColorProvider(Color.White),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        maxLines = 1
                    )
                    Text(
                        text = artist,
                        style = TextStyle(
                            color = ColorProvider(Color(0xBDFFFFFF)),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium
                        ),
                        maxLines = 1
                    )
                }
            }

            if (formatLabel.isNotBlank()) {
                Spacer(modifier = GlanceModifier.width(6.dp))
                FormatPillBadge(label = formatLabel)
            }

            Spacer(modifier = GlanceModifier.width(6.dp))
            GlassCircleButton(
                drawableRes = if (isFavorite) R.drawable.ic_widget_heart_filled else R.drawable.ic_widget_heart_outline,
                contentDescription = if (isFavorite) "Remove from Favorites" else "Add to Favorites",
                isPrimary = false,
                buttonSize = 30.dp,
                iconSize = 16.dp,
                onClick = actionRunCallback<ToggleFavoriteWidgetAction>()
            )
        }

        // Inline Active Lyric Strip (collapses cleanly when disabled or unavailable)
        if (hasInlineLyric) {
            Box(
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .clickable(openLyrics)
                    .padding(top = 4.dp, bottom = 2.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                Text(
                    text = currentLyric,
                    style = TextStyle(
                        color = ColorProvider(Color.White),
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    maxLines = 2
                )
            }
        }

        Spacer(modifier = GlanceModifier.defaultWeight())

        // Balanced Translucent Transport Controls
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalAlignment = Alignment.CenterVertically
        ) {
            GlassCircleButton(
                drawableRes = R.drawable.ic_widget_previous,
                contentDescription = "Previous",
                isPrimary = false,
                buttonSize = 34.dp,
                iconSize = 17.dp,
                onClick = actionRunCallback<PreviousWidgetAction>()
            )
            Spacer(modifier = GlanceModifier.width(16.dp))
            GlassCapsulePlayPauseButton(
                isPlaying = isPlaying,
                width = 58.dp,
                height = 34.dp,
                iconSize = 20.dp
            )
            Spacer(modifier = GlanceModifier.width(16.dp))
            GlassCircleButton(
                drawableRes = R.drawable.ic_widget_next,
                contentDescription = "Next",
                isPrimary = false,
                buttonSize = 34.dp,
                iconSize = 17.dp,
                onClick = actionRunCallback<NextWidgetAction>()
            )
        }
    }
}

@Composable
private fun TallLyricsCard(
    context: Context,
    title: String,
    artist: String,
    isPlaying: Boolean,
    isFavorite: Boolean,
    formatLabel: String,
    artBitmap: Bitmap?,
    showLyricsEnabled: Boolean,
    previousLyric: String,
    currentLyric: String,
    nextLyric: String
) {
    val openNowPlaying = openAppAction(context, openNowPlaying = true, openLyrics = false)
    val openLyrics = openAppAction(context, openNowPlaying = true, openLyrics = true)
    val hasAnyLyric = showLyricsEnabled &&
        (currentLyric.isNotBlank() || previousLyric.isNotBlank() || nextLyric.isNotBlank())

    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        // Top Compact Header
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = GlanceModifier
                    .defaultWeight()
                    .clickable(openNowPlaying),
                verticalAlignment = Alignment.CenterVertically
            ) {
                WidgetArtwork(
                    artBitmap = artBitmap,
                    size = 44.dp,
                    cornerRadius = 12.dp
                )
                Spacer(modifier = GlanceModifier.width(10.dp))
                Column(modifier = GlanceModifier.defaultWeight()) {
                    Text(
                        text = title,
                        style = TextStyle(
                            color = ColorProvider(Color.White),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        maxLines = 1
                    )
                    Text(
                        text = artist,
                        style = TextStyle(
                            color = ColorProvider(Color(0xBAFFFFFF)),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        ),
                        maxLines = 1
                    )
                }
            }

            if (hasAnyLyric && formatLabel.isNotBlank()) {
                Spacer(modifier = GlanceModifier.width(6.dp))
                FormatPillBadge(label = formatLabel)
            }

            Spacer(modifier = GlanceModifier.width(6.dp))
            GlassCircleButton(
                drawableRes = if (isFavorite) R.drawable.ic_widget_heart_filled else R.drawable.ic_widget_heart_outline,
                contentDescription = if (isFavorite) "Remove from Favorites" else "Add to Favorites",
                isPrimary = false,
                buttonSize = 32.dp,
                iconSize = 17.dp,
                onClick = actionRunCallback<ToggleFavoriteWidgetAction>()
            )
        }

        // Center Lyrics Focus Stage (or Fallback Hero Art + Format Pill)
        Box(
            modifier = GlanceModifier
                .fillMaxWidth()
                .defaultWeight()
                .padding(vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            if (hasAnyLyric) {
                Column(
                    modifier = GlanceModifier
                        .fillMaxWidth()
                        .clickable(openLyrics),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalAlignment = Alignment.Start
                ) {
                    if (previousLyric.isNotBlank()) {
                        Text(
                            text = previousLyric,
                            style = TextStyle(
                                color = ColorProvider(Color(0x61FFFFFF)), // ~38% white
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium
                            ),
                            maxLines = 1
                        )
                        Spacer(modifier = GlanceModifier.height(4.dp))
                    }
                    if (currentLyric.isNotBlank()) {
                        Text(
                            text = currentLyric,
                            style = TextStyle(
                                color = ColorProvider(Color.White),
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            maxLines = 3
                        )
                    }
                    if (nextLyric.isNotBlank()) {
                        Spacer(modifier = GlanceModifier.height(4.dp))
                        Text(
                            text = nextLyric,
                            style = TextStyle(
                                color = ColorProvider(Color(0x6BFFFFFF)), // ~42% white
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium
                            ),
                            maxLines = 1
                        )
                    }
                }
            } else {
                Column(
                    modifier = GlanceModifier
                        .fillMaxWidth()
                        .clickable(openNowPlaying),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    WidgetArtwork(
                        artBitmap = artBitmap,
                        size = 86.dp,
                        cornerRadius = 18.dp
                    )
                    if (formatLabel.isNotBlank()) {
                        Spacer(modifier = GlanceModifier.height(8.dp))
                        FormatPillBadge(label = formatLabel)
                    }
                }
            }
        }

        // Bottom Transport Row
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalAlignment = Alignment.CenterVertically
        ) {
            GlassCircleButton(
                drawableRes = R.drawable.ic_widget_previous,
                contentDescription = "Previous",
                isPrimary = false,
                buttonSize = 38.dp,
                iconSize = 19.dp,
                onClick = actionRunCallback<PreviousWidgetAction>()
            )
            Spacer(modifier = GlanceModifier.width(18.dp))
            GlassCapsulePlayPauseButton(
                isPlaying = isPlaying,
                width = 68.dp,
                height = 38.dp,
                iconSize = 22.dp
            )
            Spacer(modifier = GlanceModifier.width(18.dp))
            GlassCircleButton(
                drawableRes = R.drawable.ic_widget_next,
                contentDescription = "Next",
                isPrimary = false,
                buttonSize = 38.dp,
                iconSize = 19.dp,
                onClick = actionRunCallback<NextWidgetAction>()
            )
        }
    }
}

@Composable
private fun WidgetArtwork(
    artBitmap: Bitmap?,
    size: Dp,
    cornerRadius: Dp
) {
    if (artBitmap != null) {
        Image(
            provider = ImageProvider(artBitmap),
            contentDescription = "Album artwork",
            contentScale = ContentScale.Crop,
            modifier = GlanceModifier
                .size(size)
                .cornerRadius(cornerRadius)
        )
    } else {
        Box(
            modifier = GlanceModifier
                .size(size)
                .background(ImageProvider(R.drawable.widget_art_placeholder))
                .cornerRadius(cornerRadius),
            contentAlignment = Alignment.Center
        ) {
            Image(
                provider = ImageProvider(R.drawable.ic_widget_music_note),
                contentDescription = "Music",
                modifier = GlanceModifier.size(size * 0.45f)
            )
        }
    }
}

@Composable
private fun FormatPillBadge(label: String) {
    Box(
        modifier = GlanceModifier
            .background(ImageProvider(R.drawable.widget_glass_pill_badge))
            .cornerRadius(999.dp)
            .padding(horizontal = 7.dp, vertical = 3.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = TextStyle(
                color = ColorProvider(Color(0xEBFFFFFF)),
                fontSize = 8.5.sp,
                fontWeight = FontWeight.Bold
            ),
            maxLines = 1
        )
    }
}

@Composable
private fun GlassCircleButton(
    drawableRes: Int,
    contentDescription: String,
    isPrimary: Boolean,
    buttonSize: Dp,
    iconSize: Dp,
    onClick: Action
) {
    val bgRes = if (isPrimary) {
        R.drawable.widget_glass_button_primary
    } else {
        R.drawable.widget_glass_button
    }
    Box(
        modifier = GlanceModifier
            .size(buttonSize)
            .background(ImageProvider(bgRes))
            .cornerRadius(999.dp)
            .clickable(onClick),
        contentAlignment = Alignment.Center
    ) {
        Image(
            provider = ImageProvider(drawableRes),
            contentDescription = contentDescription,
            modifier = GlanceModifier.size(iconSize)
        )
    }
}

@Composable
private fun GlassCapsulePlayPauseButton(
    isPlaying: Boolean,
    width: Dp,
    height: Dp,
    iconSize: Dp
) {
    Box(
        modifier = GlanceModifier
            .width(width)
            .height(height)
            .background(ImageProvider(R.drawable.widget_glass_button_primary))
            .cornerRadius(999.dp)
            .clickable(actionRunCallback<PlayPauseWidgetAction>()),
        contentAlignment = Alignment.Center
    ) {
        Image(
            provider = ImageProvider(
                if (isPlaying) R.drawable.ic_widget_pause else R.drawable.ic_widget_play
            ),
            contentDescription = if (isPlaying) "Pause" else "Play",
            modifier = GlanceModifier.size(iconSize)
        )
    }
}

private fun openAppAction(
    context: Context,
    openNowPlaying: Boolean,
    openLyrics: Boolean
): Action {
    val actionString = when {
        openLyrics -> "com.victustune.player.widget.OPEN_LYRICS"
        openNowPlaying -> "com.victustune.player.widget.OPEN_NOW_PLAYING"
        else -> "com.victustune.player.widget.OPEN_APP"
    }
    val intent = Intent(context, MainActivity::class.java).apply {
        action = actionString
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or
            Intent.FLAG_ACTIVITY_CLEAR_TOP or
            Intent.FLAG_ACTIVITY_SINGLE_TOP
        if (openNowPlaying) {
            putExtra(MainActivity.EXTRA_OPEN_NOW_PLAYING, true)
        }
        if (openLyrics) {
            putExtra(MainActivity.EXTRA_OPEN_LYRICS, true)
        }
    }
    return actionStartActivity(intent)
}

class MusicGlanceWidgetReceiver : GlanceAppWidgetReceiver() {

    override val glanceAppWidget: GlanceAppWidget = MusicGlanceWidget()

    private val receiverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        val pendingResult = goAsync()
        receiverScope.launch {
            try {
                MusicWidgetUpdater.syncAllFromLatest(context.applicationContext)
            } finally {
                pendingResult.finish()
            }
        }
    }

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        val pendingResult = goAsync()
        receiverScope.launch {
            try {
                MusicWidgetUpdater.syncAllFromLatest(context.applicationContext)
            } finally {
                pendingResult.finish()
            }
        }
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        val pendingResult = goAsync()
        receiverScope.launch {
            try {
                MusicWidgetUpdater.refreshPlacedWidgetsCount(context.applicationContext)
            } finally {
                pendingResult.finish()
            }
        }
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        val pendingResult = goAsync()
        receiverScope.launch {
            try {
                MusicWidgetUpdater.refreshPlacedWidgetsCount(context.applicationContext)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
