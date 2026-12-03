package com.victustune.player.ui.screens.recap

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.kyant.shapes.Capsule
import com.victustune.player.R
import com.victustune.player.data.recap.DecadeStat
import com.victustune.player.data.recap.ListeningAgeResult
import com.victustune.player.data.recap.LumaRecapData
import com.victustune.player.data.recap.RecapTrackStat
import com.victustune.player.ui.components.DefaultClearRimColors
import com.victustune.player.ui.components.FluidArtworkBackground
import com.victustune.player.ui.components.LiquidGlassButton
import com.victustune.player.ui.components.LiquidGlassIconButton
import com.victustune.player.ui.components.LiquidGlassSurface
import com.victustune.player.ui.components.LocalHapticsEnabled
import com.victustune.player.ui.theme.ArtworkColorSet
import com.victustune.player.ui.theme.ElectricPurple
import com.victustune.player.ui.theme.TextSecondary
import com.victustune.player.ui.theme.VictusIcons
import com.victustune.player.ui.theme.VividCyan
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.util.Locale

private fun heroShadow(): Shadow = Shadow(
    color = Color.Black.copy(alpha = 0.65f),
    blurRadius = 10f
)

private fun clearRimForAccent(accentColor: Color): List<Color> = listOf(
    lerp(Color.White, accentColor, 0.30f).copy(alpha = 0.56f),
    Color.White.copy(alpha = 0.08f),
    accentColor.copy(alpha = 0.34f)
)

@Composable
private fun rememberStaggeredProgress(
    trigger: Boolean,
    delayMs: Long = 0L,
    stiffness: Float = Spring.StiffnessLow,
    dampingRatio: Float = Spring.DampingRatioLowBouncy
): State<Float> {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(trigger) {
        if (trigger) {
            progress.snapTo(0f)
            if (delayMs > 0L) delay(delayMs)
            progress.animateTo(
                targetValue = 1f,
                animationSpec = spring(dampingRatio = dampingRatio, stiffness = stiffness)
            )
        } else {
            progress.snapTo(0f)
        }
    }
    return progress.asState()
}

@Composable
fun RecapWelcomeLowHistoryCard(
    recap: LumaRecapData,
    accentColor: Color,
    onPreviewDemo: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val enter by rememberStaggeredProgress(trigger = true, delayMs = 60L)
    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp),
        contentAlignment = Alignment.Center
    ) {
        LiquidGlassSurface(
            shape = RoundedCornerShape(28.dp),
            blurRadius = 6.dp,
            refractionHeight = 16.dp,
            refractionAmount = 30.dp,
            surfaceLiftAlpha = 0.12f,
            tintColor = accentColor,
            tintAlpha = 0.06f,
            elevation = 14.dp,
            borderWidth = 0.85.dp,
            rimColors = clearRimForAccent(accentColor),
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    alpha = enter
                    translationY = (1f - enter) * 54f
                    scaleX = 0.94f + 0.06f * enter
                    scaleY = 0.94f + 0.06f * enter
                }
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color.Black.copy(alpha = 0.28f))
                        .border(0.85.dp, Color.White.copy(alpha = 0.42f), RoundedCornerShape(18.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = VictusIcons.AutoAwesome,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(30.dp)
                    )
                }

                Spacer(modifier = Modifier.height(18.dp))

                Text(
                    text = "Play a few songs to unlock your Luma Recap",
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontWeight = FontWeight.ExtraBold,
                        textAlign = TextAlign.Center,
                        lineHeight = 30.sp,
                        shadow = heroShadow()
                    ),
                    color = Color.White
                )

                Spacer(modifier = Modifier.height(10.dp))

                Text(
                    text = "${recap.totalTracksPlayed} of ${LumaRecapData.MIN_REQUIRED_PLAYS} qualified listens logged in ${recap.timeframe.label}. Tracked 100% locally in Room.",
                    style = MaterialTheme.typography.bodyMedium.copy(
                        textAlign = TextAlign.Center,
                        lineHeight = 20.sp
                    ),
                    color = Color.White.copy(alpha = 0.78f)
                )

                Spacer(modifier = Modifier.height(16.dp))

                // Progress indicator towards unlock
                val ratio = (recap.totalTracksPlayed.toFloat() / LumaRecapData.MIN_REQUIRED_PLAYS.toFloat()).coerceIn(0f, 1f)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color.White.copy(alpha = 0.14f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(ratio.coerceAtLeast(0.08f))
                            .clip(RoundedCornerShape(999.dp))
                            .background(Brush.horizontalGradient(listOf(accentColor, VividCyan)))
                    )
                }

                Spacer(modifier = Modifier.height(24.dp))

                LiquidGlassButton(
                    onClick = onPreviewDemo,
                    text = "Preview Demo",
                    leadingIcon = VictusIcons.AutoAwesome,
                    isPrimary = true,
                    accentColor = accentColor,
                    minHeight = 46.dp,
                    useLiveBackdrop = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(10.dp))

                LiquidGlassButton(
                    onClick = onClose,
                    text = "Back to Music",
                    isPrimary = false,
                    minHeight = 42.dp,
                    useLiveBackdrop = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

// =========================================================================
// SLIDE 1 — INTRO ("Your Luma Recap")
// =========================================================================
@Composable
fun Slide1IntroView(
    recap: LumaRecapData,
    isCurrentSlide: Boolean,
    offsetFraction: Float,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    val badgeAnim by rememberStaggeredProgress(isCurrentSlide, delayMs = 40L)
    val titleAnim by rememberStaggeredProgress(isCurrentSlide, delayMs = 120L)
    val cardAnim by rememberStaggeredProgress(isCurrentSlide, delayMs = 220L)

    val pulseTransition = rememberInfiniteTransition(label = "tapExplorePulse")
    val cueAlpha by pulseTransition.animateFloat(
        initialValue = 0.45f,
        targetValue = 0.95f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1250, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "cueAlpha"
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        // Kicker badge
        LiquidGlassSurface(
            shape = remember { Capsule() },
            blurRadius = 6.dp,
            surfaceLiftAlpha = 0.12f,
            tintColor = accentColor,
            tintAlpha = 0.10f,
            borderWidth = 0.8.dp,
            rimColors = clearRimForAccent(accentColor),
            modifier = Modifier.graphicsLayer {
                alpha = badgeAnim
                translationY = (1f - badgeAnim) * 32f
                translationX = -offsetFraction * 40f
                scaleX = 0.9f + 0.1f * badgeAnim
                scaleY = 0.9f + 0.1f * badgeAnim
            }
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = VictusIcons.AutoAwesome,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "${recap.timeframe.subtitle.uppercase()} IN SOUND",
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.4.sp
                )
            }
        }

        Spacer(modifier = Modifier.height(22.dp))

        // Bold Hero Title Reveal
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.graphicsLayer {
                alpha = titleAnim
                translationY = (1f - titleAnim) * 48f
                translationX = -offsetFraction * 85f
                rotationX = (1f - titleAnim) * 14f
            }
        ) {
            Text(
                text = "LUMA RECAP",
                style = MaterialTheme.typography.displaySmall.copy(
                    fontSize = 42.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = (-1.2).sp,
                    shadow = heroShadow()
                ),
                color = Color.White,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Every late-night chorus, lossless drift,\nand favorite anthem—captured here.",
                style = MaterialTheme.typography.bodyLarge.copy(
                    textAlign = TextAlign.Center,
                    lineHeight = 23.sp,
                    shadow = heroShadow()
                ),
                color = Color.White.copy(alpha = 0.84f)
            )
        }

        Spacer(modifier = Modifier.height(34.dp))

        // Crystal-Clear Discovery Card
        LiquidGlassSurface(
            shape = RoundedCornerShape(24.dp),
            blurRadius = 6.dp,
            refractionHeight = 16.dp,
            refractionAmount = 30.dp,
            surfaceLiftAlpha = 0.11f,
            borderWidth = 0.8.dp,
            rimColors = clearRimForAccent(accentColor),
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    alpha = cardAnim
                    translationY = (1f - cardAnim) * 56f
                    translationX = -offsetFraction * 55f
                    scaleX = 0.94f + 0.06f * cardAnim
                    scaleY = 0.94f + 0.06f * cardAnim
                }
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 20.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                DiscoveryStatColumn(
                    value = "${recap.uniqueSongsCount}",
                    label = "Unique Tracks",
                    accentColor = accentColor
                )
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(40.dp)
                        .background(Color.White.copy(alpha = 0.16f))
                )
                DiscoveryStatColumn(
                    value = "${recap.uniqueArtistsCount}",
                    label = "Artists Explored",
                    accentColor = VividCyan
                )
            }
        }

        Spacer(modifier = Modifier.height(36.dp))

        Text(
            text = "TAP TO EXPLORE",
            color = Color.White,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 2.sp,
            modifier = Modifier.graphicsLayer {
                alpha = if (isCurrentSlide) cueAlpha * cardAnim else 0f
                translationY = (1f - cardAnim) * 18f
            }
        )
    }
}

@Composable
private fun DiscoveryStatColumn(
    value: String,
    label: String,
    accentColor: Color
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            style = TextStyle(
                fontSize = 32.sp,
                fontWeight = FontWeight.Black,
                fontFeatureSettings = "tnum",
                color = accentColor,
                shadow = heroShadow()
            )
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = Color.White.copy(alpha = 0.80f)
        )
    }
}

// =========================================================================
// SLIDE 2 — TOTAL TIME & STREAK
// =========================================================================
@Composable
fun Slide2TotalTimeView(
    recap: LumaRecapData,
    isCurrentSlide: Boolean,
    offsetFraction: Float,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    val headerAnim by rememberStaggeredProgress(isCurrentSlide, delayMs = 40L)
    val pillsAnim by rememberStaggeredProgress(isCurrentSlide, delayMs = 200L)

    val animatedMinutes by animateIntAsState(
        targetValue = if (isCurrentSlide) recap.totalMinutes else 0,
        animationSpec = tween(durationMillis = 1250, easing = FastOutSlowInEasing),
        label = "recapRollingMinutes"
    )
    val formatter = remember { NumberFormat.getIntegerInstance(Locale.getDefault()) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = "YOU SPENT TIME IN THE ZONE",
            color = accentColor,
            fontSize = 12.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 1.6.sp,
            modifier = Modifier.graphicsLayer {
                alpha = headerAnim
                translationY = (1f - headerAnim) * 28f
                translationX = -offsetFraction * 36f
            }
        )

        Spacer(modifier = Modifier.height(16.dp))

        Text(
            text = formatter.format(animatedMinutes),
            style = TextStyle(
                fontSize = 76.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = (-2.5).sp,
                fontFeatureSettings = "tnum",
                color = Color.White,
                shadow = heroShadow()
            ),
            maxLines = 1,
            modifier = Modifier.graphicsLayer {
                alpha = headerAnim
                translationY = (1f - headerAnim) * 44f
                translationX = -offsetFraction * 95f
                scaleX = 0.88f + 0.12f * headerAnim
                scaleY = 0.88f + 0.12f * headerAnim
            }
        )

        Text(
            text = "MINUTES LISTENED",
            color = Color.White.copy(alpha = 0.82f),
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 2.2.sp,
            modifier = Modifier.graphicsLayer {
                alpha = headerAnim
                translationY = (1f - headerAnim) * 32f
                translationX = -offsetFraction * 65f
            }
        )

        Spacer(modifier = Modifier.height(38.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    alpha = pillsAnim
                    translationY = (1f - pillsAnim) * 52f
                    translationX = -offsetFraction * 55f
                },
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            LiquidGlassSurface(
                shape = RoundedCornerShape(22.dp),
                blurRadius = 6.dp,
                surfaceLiftAlpha = 0.11f,
                borderWidth = 0.8.dp,
                rimColors = DefaultClearRimColors,
                modifier = Modifier.weight(1f)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 18.dp, horizontal = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "${recap.totalTracksPlayed}",
                        style = TextStyle(
                            fontSize = 28.sp,
                            fontWeight = FontWeight.Black,
                            fontFeatureSettings = "tnum",
                            color = Color.White,
                            shadow = heroShadow()
                        )
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Total Plays",
                        color = TextSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            LiquidGlassSurface(
                shape = RoundedCornerShape(22.dp),
                blurRadius = 6.dp,
                surfaceLiftAlpha = 0.11f,
                tintColor = accentColor,
                tintAlpha = 0.08f,
                borderWidth = 0.8.dp,
                rimColors = clearRimForAccent(accentColor),
                modifier = Modifier.weight(1f)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 18.dp, horizontal = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    val streak = recap.longestListeningStreakDays
                    Text(
                        text = "$streak ${if (streak == 1) "day" else "days"}",
                        style = TextStyle(
                            fontSize = 28.sp,
                            fontWeight = FontWeight.Black,
                            fontFeatureSettings = "tnum",
                            color = accentColor,
                            shadow = heroShadow()
                        )
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Longest Streak",
                        color = TextSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

// =========================================================================
// SLIDE 3 — #1 TOP SONG ("Your Anthem")
// =========================================================================
@Composable
fun Slide3TopSongView(
    recap: LumaRecapData,
    isCurrentSlide: Boolean,
    offsetFraction: Float,
    accentColor: Color,
    onPlayTrack: (RecapTrackStat) -> Unit,
    modifier: Modifier = Modifier
) {
    val topSong = recap.topSong ?: return
    val labelAnim by rememberStaggeredProgress(isCurrentSlide, delayMs = 30L)
    val artAnim by rememberStaggeredProgress(isCurrentSlide, delayMs = 100L)
    val infoAnim by rememberStaggeredProgress(isCurrentSlide, delayMs = 210L)

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = "YOUR #1 ANTHEM",
            color = accentColor,
            fontSize = 12.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 1.8.sp,
            modifier = Modifier.graphicsLayer {
                alpha = labelAnim
                translationY = (1f - labelAnim) * 24f
                translationX = -offsetFraction * 36f
            }
        )

        Spacer(modifier = Modifier.height(22.dp))

        // Hero Artwork with subtle ambient glow halo + spring pop
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.graphicsLayer {
                alpha = artAnim
                scaleX = 0.78f + 0.22f * artAnim
                scaleY = 0.78f + 0.22f * artAnim
                translationY = (1f - artAnim) * 32f
                translationX = -offsetFraction * 85f
                rotationX = (1f - artAnim) * 10f
            }
        ) {
            Canvas(modifier = Modifier.size(258.dp)) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            accentColor.copy(alpha = 0.36f),
                            accentColor.copy(alpha = 0.12f),
                            Color.Transparent
                        )
                    )
                )
            }

            RecapArtworkThumb(
                artworkModel = topSong.artworkModel,
                contentDescription = topSong.title,
                modifier = Modifier
                    .size(214.dp)
                    .clip(RoundedCornerShape(26.dp))
                    .border(
                        width = 1.dp,
                        brush = Brush.verticalGradient(clearRimForAccent(accentColor)),
                        shape = RoundedCornerShape(26.dp)
                    )
            )
        }

        Spacer(modifier = Modifier.height(26.dp))

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.graphicsLayer {
                alpha = infoAnim
                translationY = (1f - infoAnim) * 36f
                translationX = -offsetFraction * 55f
            }
        ) {
            Text(
                text = topSong.title,
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontWeight = FontWeight.Black,
                    letterSpacing = (-0.5).sp,
                    shadow = heroShadow()
                ),
                color = Color.White,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = topSong.artist,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.SemiBold,
                    shadow = heroShadow()
                ),
                color = Color.White.copy(alpha = 0.80f),
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(modifier = Modifier.height(22.dp))

        LiquidGlassSurface(
            shape = remember { Capsule() },
            blurRadius = 6.dp,
            surfaceLiftAlpha = 0.12f,
            tintColor = accentColor,
            tintAlpha = 0.08f,
            borderWidth = 0.8.dp,
            rimColors = clearRimForAccent(accentColor),
            modifier = Modifier.graphicsLayer {
                alpha = infoAnim
                translationY = (1f - infoAnim) * 44f
                translationX = -offsetFraction * 45f
            }
        ) {
            Row(
                modifier = Modifier.padding(start = 18.dp, end = 8.dp, top = 7.dp, bottom = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "${topSong.playCount} plays • ${topSong.totalMinutes} min",
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
                LiquidGlassIconButton(
                    onClick = { onPlayTrack(topSong) },
                    size = 38.dp,
                    isSelected = true,
                    accentColor = accentColor,
                    useLiveBackdrop = true
                ) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = "Play Track",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

// =========================================================================
// SLIDE 4 — TOP 5 SONGS LEADERBOARD
// =========================================================================
@Composable
fun Slide4TopSongsLeaderboardView(
    recap: LumaRecapData,
    isCurrentSlide: Boolean,
    offsetFraction: Float,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    val headerAnim by rememberStaggeredProgress(isCurrentSlide, delayMs = 30L)
    val cardAnim by rememberStaggeredProgress(isCurrentSlide, delayMs = 100L)
    val maxPlays = remember(recap.topSongs) {
        (recap.topSongs.maxOfOrNull { it.playCount } ?: 1).coerceAtLeast(1)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Column(
            modifier = Modifier
                .padding(horizontal = 4.dp)
                .graphicsLayer {
                    alpha = headerAnim
                    translationY = (1f - headerAnim) * 26f
                    translationX = -offsetFraction * 45f
                }
        ) {
            Text(
                text = "YOUR TOP TRACKS",
                color = accentColor,
                fontSize = 12.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 1.6.sp
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "On Heavy Rotation",
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontWeight = FontWeight.Black,
                    shadow = heroShadow()
                ),
                color = Color.White
            )
        }

        Spacer(modifier = Modifier.height(18.dp))

        LiquidGlassSurface(
            shape = RoundedCornerShape(26.dp),
            blurRadius = 6.dp,
            refractionHeight = 16.dp,
            refractionAmount = 28.dp,
            surfaceLiftAlpha = 0.12f,
            borderWidth = 0.8.dp,
            rimColors = clearRimForAccent(accentColor),
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    alpha = cardAnim
                    translationY = (1f - cardAnim) * 40f
                    translationX = -offsetFraction * 65f
                }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                recap.topSongs.take(5).forEachIndexed { index, track ->
                    val rowAnim by rememberStaggeredProgress(
                        trigger = isCurrentSlide,
                        delayMs = 140L + index * 60L
                    )
                    val targetBarRatio = (track.playCount.toFloat() / maxPlays.toFloat()).coerceIn(0.14f, 1f)

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer {
                                alpha = rowAnim
                                translationX = (1f - rowAnim) * 44f
                            }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = "0${index + 1}",
                                style = TextStyle(
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Black,
                                    fontFeatureSettings = "tnum",
                                    color = if (index == 0) accentColor else Color.White.copy(alpha = 0.62f)
                                ),
                                modifier = Modifier.width(24.dp)
                            )

                            RecapArtworkThumb(
                                artworkModel = track.artworkModel,
                                contentDescription = track.title,
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(10.dp))
                            )

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = track.title,
                                    color = Color.White,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = track.artist,
                                    color = Color.White.copy(alpha = 0.68f),
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            Text(
                                text = "${track.playCount}x",
                                style = TextStyle(
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFeatureSettings = "tnum",
                                    color = if (index == 0) accentColor else Color.White.copy(alpha = 0.85f)
                                )
                            )
                        }

                        Spacer(modifier = Modifier.height(7.dp))

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 36.dp)
                                .height(4.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(Color.White.copy(alpha = 0.12f))
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .fillMaxWidth((targetBarRatio * rowAnim).coerceIn(0f, 1f))
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(
                                        if (index == 0) accentColor else Color.White.copy(alpha = 0.68f)
                                    )
                            )
                        }
                    }
                }
            }
        }
    }
}

// =========================================================================
// SLIDE 5 — TOP ARTIST & 24-HOUR RHYTHM / PERSONA
// =========================================================================
@Composable
fun Slide5TopArtistRhythmView(
    recap: LumaRecapData,
    isCurrentSlide: Boolean,
    offsetFraction: Float,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    val artistAnim by rememberStaggeredProgress(isCurrentSlide, delayMs = 40L)
    val personaAnim by rememberStaggeredProgress(isCurrentSlide, delayMs = 140L)
    val chartAnim by rememberStaggeredProgress(isCurrentSlide, delayMs = 240L)

    val topArtist = recap.topArtist
    val maxHourMinutes = remember(recap.hourlyMinutes) {
        (recap.hourlyMinutes.maxOrNull() ?: 1).coerceAtLeast(1)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.Center
    ) {
        // #1 Artist Card
        LiquidGlassSurface(
            shape = RoundedCornerShape(24.dp),
            blurRadius = 6.dp,
            surfaceLiftAlpha = 0.12f,
            tintColor = accentColor,
            tintAlpha = 0.06f,
            borderWidth = 0.8.dp,
            rimColors = clearRimForAccent(accentColor),
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    alpha = artistAnim
                    translationY = (1f - artistAnim) * 34f
                    translationX = -offsetFraction * 60f
                }
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                RecapArtworkThumb(
                    artworkModel = topArtist?.artworkModel,
                    contentDescription = topArtist?.artist ?: "Top Artist",
                    modifier = Modifier
                        .size(66.dp)
                        .clip(CircleShape)
                        .border(1.dp, accentColor.copy(alpha = 0.72f), CircleShape)
                )

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "YOUR #1 ARTIST",
                        color = accentColor,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 1.4.sp
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = topArtist?.artist ?: "Unknown Artist",
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontWeight = FontWeight.Black,
                            shadow = heroShadow()
                        ),
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${topArtist?.playCount ?: 0} plays • ${topArtist?.totalMinutes ?: 0} min",
                        color = Color.White.copy(alpha = 0.74f),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Listening Persona Badge Card
        LiquidGlassSurface(
            shape = RoundedCornerShape(22.dp),
            blurRadius = 6.dp,
            surfaceLiftAlpha = 0.11f,
            borderWidth = 0.8.dp,
            rimColors = DefaultClearRimColors,
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    alpha = personaAnim
                    translationY = (1f - personaAnim) * 40f
                    translationX = -offsetFraction * 45f
                }
        ) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = VictusIcons.AutoAwesome,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "LISTENING PERSONA • PEAK ${recap.peakHourLabel.uppercase()}",
                        color = Color.White.copy(alpha = 0.72f),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.1.sp
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = recap.persona.title,
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontWeight = FontWeight.Black,
                        color = Color.White
                    )
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = recap.persona.tagline,
                    color = Color.White.copy(alpha = 0.78f),
                    fontSize = 12.sp,
                    lineHeight = 17.sp
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // 24-Hour Listening Histogram
        LiquidGlassSurface(
            shape = RoundedCornerShape(24.dp),
            blurRadius = 6.dp,
            surfaceLiftAlpha = 0.12f,
            borderWidth = 0.8.dp,
            rimColors = clearRimForAccent(accentColor),
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    alpha = chartAnim
                    translationY = (1f - chartAnim) * 46f
                    translationX = -offsetFraction * 55f
                }
        ) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "24-HOUR RHYTHM",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 1.2.sp
                    )
                    Text(
                        text = "Peak: ${recap.peakHourLabel}",
                        color = accentColor,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(104.dp)
                ) {
                    val bars = 24
                    val gap = size.width * 0.012f
                    val barW = ((size.width - gap * (bars - 1)) / bars).coerceAtLeast(2f)
                    val growth = chartAnim.coerceIn(0f, 1.12f)

                    for (hour in 0 until bars) {
                        val mins = recap.hourlyMinutes.getOrElse(hour) { 0 }
                        val norm = (mins.toFloat() / maxHourMinutes.toFloat()).coerceIn(0f, 1f)
                        val barH = (size.height * (0.08f + 0.90f * norm) * growth).coerceAtMost(size.height)
                        val x = hour * (barW + gap)
                        val y = size.height - barH
                        val isPeak = hour == recap.peakHourIndex
                        val barColor = when {
                            isPeak -> accentColor
                            mins > 0 -> Color.White.copy(alpha = 0.56f)
                            else -> Color.White.copy(alpha = 0.14f)
                        }
                        drawRoundRect(
                            color = barColor,
                            topLeft = Offset(x, y),
                            size = Size(barW, barH),
                            cornerRadius = CornerRadius(barW / 2f, barW / 2f)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    listOf("12 AM", "6 AM", "12 PM", "6 PM", "11 PM").forEach { label ->
                        Text(
                            text = label,
                            color = Color.White.copy(alpha = 0.55f),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

// =========================================================================
// SLIDE 6 — YOUR LISTENING AGE (GUESS & REVEAL + DECADE TIME-MACHINE)
// =========================================================================
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Slide6ListeningAgeView(
    recap: LumaRecapData,
    isCurrentSlide: Boolean,
    offsetFraction: Float,
    accentColor: Color,
    onInspectingChange: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val ageResult = recap.listeningAge
    val haptic = LocalHapticFeedback.current
    val hapticsEnabled = LocalHapticsEnabled.current

    val headerAnim by rememberStaggeredProgress(isCurrentSlide, delayMs = 30L)
    val heroAnim by rememberStaggeredProgress(isCurrentSlide, delayMs = 90L)

    var isRevealed by remember(isCurrentSlide, recap.timeframe, ageResult.listeningAge) {
        mutableStateOf(false)
    }
    var guessedDecade by remember(isCurrentSlide, recap.timeframe) {
        mutableStateOf<String?>(null)
    }
    var selectedDecadeStart by remember(isCurrentSlide, recap.timeframe) {
        mutableStateOf<Int?>(null)
    }

    LaunchedEffect(isCurrentSlide, ageResult.isEligible) {
        if (isCurrentSlide && ageResult.isEligible) {
            isRevealed = false
            delay(850L)
            isRevealed = true
        } else {
            isRevealed = false
            selectedDecadeStart = null
            onInspectingChange(false)
        }
    }

    DisposableEffect(Unit) {
        onDispose { onInspectingChange(false) }
    }

    val animatedAge by animateIntAsState(
        targetValue = if (isRevealed) ageResult.listeningAge else 15,
        animationSpec = tween(durationMillis = 1100, easing = FastOutSlowInEasing),
        label = "listeningAgeOdometer"
    )
    val archetypeAnim by rememberStaggeredProgress(isCurrentSlide && isRevealed, delayMs = 200L)
    val timeMachineAnim by rememberStaggeredProgress(isCurrentSlide && isRevealed, delayMs = 300L)
    val barFillAnim by rememberStaggeredProgress(
        isCurrentSlide && isRevealed,
        delayMs = 380L,
        stiffness = Spring.StiffnessVeryLow,
        dampingRatio = Spring.DampingRatioNoBouncy
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        // Header label + subtle timeframe badge
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp)
                .graphicsLayer {
                    alpha = headerAnim
                    translationY = (1f - headerAnim) * 24f
                    translationX = -offsetFraction * 36f
                },
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "YOUR LISTENING AGE",
                color = accentColor,
                fontSize = 12.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 1.6.sp
            )
            Box(
                modifier = Modifier
                    .clip(Capsule())
                    .background(Color.Black.copy(alpha = 0.22f))
                    .border(0.65.dp, Color.White.copy(alpha = 0.28f), Capsule())
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text(
                    text = recap.timeframe.shortLabel.uppercase(),
                    color = Color.White.copy(alpha = 0.88f),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        if (!ageResult.isEligible) {
            // Friendly ineligible card when fewer than 3 distinct tracks have release years
            LiquidGlassSurface(
                shape = RoundedCornerShape(26.dp),
                blurRadius = 6.dp,
                refractionHeight = 16.dp,
                refractionAmount = 28.dp,
                surfaceLiftAlpha = 0.12f,
                tintColor = accentColor,
                tintAlpha = 0.06f,
                borderWidth = 0.85.dp,
                rimColors = clearRimForAccent(accentColor),
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        alpha = heroAnim
                        translationY = (1f - heroAnim) * 40f
                        translationX = -offsetFraction * 65f
                    }
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color.Black.copy(alpha = 0.24f))
                            .border(0.8.dp, Color.White.copy(alpha = 0.36f), RoundedCornerShape(16.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = VictusIcons.AutoAwesome,
                            contentDescription = null,
                            tint = accentColor,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = "Play a few more songs to unlock your Listening Age",
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontWeight = FontWeight.ExtraBold,
                            textAlign = TextAlign.Center,
                            lineHeight = 28.sp,
                            shadow = heroShadow()
                        ),
                        color = Color.White
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "${ageResult.qualifiedTracksCount} of ${ageResult.requiredTracksCount} dated tracks logged in ${recap.timeframe.label}. Listening Age blends the release years of your favorite tracks.",
                        style = MaterialTheme.typography.bodyMedium.copy(
                            textAlign = TextAlign.Center,
                            lineHeight = 20.sp
                        ),
                        color = Color.White.copy(alpha = 0.78f)
                    )
                    Spacer(modifier = Modifier.height(18.dp))
                    val ratio = (ageResult.qualifiedTracksCount.toFloat() /
                        ageResult.requiredTracksCount.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(Capsule())
                            .background(Color.White.copy(alpha = 0.14f))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(ratio.coerceAtLeast(0.08f))
                                .clip(Capsule())
                                .background(Brush.horizontalGradient(listOf(accentColor, VividCyan)))
                        )
                    }
                }
            }
        } else {
            // Hero Reveal Card (crystal-clear Liquid Glass)
            LiquidGlassSurface(
                shape = RoundedCornerShape(28.dp),
                blurRadius = 6.dp,
                refractionHeight = 16.dp,
                refractionAmount = 30.dp,
                surfaceLiftAlpha = 0.12f,
                tintColor = accentColor,
                tintAlpha = 0.06f,
                borderWidth = 0.85.dp,
                rimColors = clearRimForAccent(accentColor),
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        alpha = heroAnim
                        translationY = (1f - heroAnim) * 42f
                        translationX = -offsetFraction * 75f
                        scaleX = 0.94f + 0.06f * heroAnim
                        scaleY = 0.94f + 0.06f * heroAnim
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        if (!isRevealed) {
                            if (hapticsEnabled) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            isRevealed = true
                        }
                    }
            ) {
                AnimatedContent(
                    targetState = isRevealed,
                    transitionSpec = {
                        (fadeIn(tween(280)) + scaleIn(initialScale = 0.94f, animationSpec = tween(280)))
                            .togetherWith(fadeOut(tween(180)))
                    },
                    label = "listeningAgeGuessReveal",
                    modifier = Modifier.fillMaxWidth()
                ) { revealed ->
                    if (!revealed) {
                        // Brief interactive Guess & Reveal prompt before auto-reveal
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 22.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "??",
                                style = TextStyle(
                                    fontSize = 68.sp,
                                    fontWeight = FontWeight.Black,
                                    letterSpacing = (-2).sp,
                                    fontFeatureSettings = "tnum",
                                    color = Color.White.copy(alpha = 0.92f),
                                    shadow = heroShadow()
                                )
                            )
                            Text(
                                text = "GUESS YOUR PEAK DECADE",
                                color = accentColor,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 1.6.sp
                            )
                            Spacer(modifier = Modifier.height(14.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                listOf("80s", "90s", "00s", "10s", "20s").forEach { chip ->
                                    Box(
                                        modifier = Modifier
                                            .clip(Capsule())
                                            .background(Color.Black.copy(alpha = 0.24f))
                                            .border(0.75.dp, Color.White.copy(alpha = 0.34f), Capsule())
                                            .clickable(
                                                interactionSource = remember { MutableInteractionSource() },
                                                indication = null
                                            ) {
                                                if (hapticsEnabled) {
                                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                }
                                                guessedDecade = chip
                                                isRevealed = true
                                            }
                                            .padding(horizontal = 12.dp, vertical = 7.dp)
                                    ) {
                                        Text(
                                            text = chip,
                                            color = Color.White,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = "TAP A DECADE OR WAIT TO REVEAL",
                                color = Color.White.copy(alpha = 0.56f),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 1.sp
                            )
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            guessedDecade?.let { guess ->
                                val dominantShort = "${(ageResult.anchorYear / 10 * 10 % 100).toString().padStart(2, '0')}s"
                                val matched = guess == dominantShort
                                Text(
                                    text = if (matched) "GUESSED $guess • SPOT ON!" else "GUESSED $guess • ACTUALLY ${ageResult.dominantEraLabel.uppercase()}",
                                    color = if (matched) VividCyan else accentColor,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    letterSpacing = 1.sp
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                            }

                            Text(
                                text = "$animatedAge",
                                style = TextStyle(
                                    fontSize = 72.sp,
                                    fontWeight = FontWeight.Black,
                                    letterSpacing = (-2.5).sp,
                                    fontFeatureSettings = "tnum",
                                    color = Color.White,
                                    shadow = heroShadow()
                                ),
                                maxLines = 1
                            )

                            Text(
                                text = "YEARS OLD",
                                color = Color.White.copy(alpha = 0.82f),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 2.2.sp
                            )

                            Spacer(modifier = Modifier.height(10.dp))

                            // Dominant Era + Peak 5-Year Span pill
                            Box(
                                modifier = Modifier
                                    .clip(Capsule())
                                    .background(Color.Black.copy(alpha = 0.24f))
                                    .border(0.75.dp, accentColor.copy(alpha = 0.62f), Capsule())
                                    .padding(horizontal = 12.dp, vertical = 5.dp)
                            ) {
                                Text(
                                    text = "${ageResult.dominantEraLabel.uppercase()} · PEAK ${ageResult.peakFiveYearSpan}",
                                    color = Color.White,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    letterSpacing = 0.8.sp
                                )
                            }

                            Spacer(modifier = Modifier.height(14.dp))

                            // Staggered spring fade + slide-up for archetypeTitle & playfulTagline
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.graphicsLayer {
                                    alpha = archetypeAnim
                                    translationY = (1f - archetypeAnim) * 26f
                                }
                            ) {
                                Text(
                                    text = ageResult.archetypeTitle,
                                    style = MaterialTheme.typography.titleLarge.copy(
                                        fontWeight = FontWeight.ExtraBold,
                                        shadow = heroShadow()
                                    ),
                                    color = accentColor,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = ageResult.playfulTagline,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        textAlign = TextAlign.Center,
                                        lineHeight = 18.sp
                                    ),
                                    color = Color.White.copy(alpha = 0.82f),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Decade Time-Machine Strip (crystal-clear glass card)
            val decadeColors = remember(accentColor) {
                listOf(
                    Color(0xFFFFB74D),
                    ElectricPurple,
                    accentColor,
                    VividCyan,
                    Color(0xFF64FFDA),
                    Color(0xFFFF80AB)
                )
            }
            val selectedStat = ageResult.decadeDistribution.find { it.decadeStart == selectedDecadeStart }

            LiquidGlassSurface(
                shape = RoundedCornerShape(24.dp),
                blurRadius = 6.dp,
                refractionHeight = 14.dp,
                refractionAmount = 24.dp,
                surfaceLiftAlpha = 0.12f,
                borderWidth = 0.8.dp,
                rimColors = DefaultClearRimColors,
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        alpha = timeMachineAnim
                        translationY = (1f - timeMachineAnim) * 34f
                        translationX = -offsetFraction * 55f
                    }
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "DECADE TIME-MACHINE",
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 1.2.sp
                        )
                        Text(
                            text = if (selectedStat != null) {
                                "${selectedStat.label} · ${selectedStat.percentage}% (${selectedStat.trackCount} ${if (selectedStat.trackCount == 1) "track" else "tracks"})"
                            } else {
                                "TAP TO INSPECT"
                            },
                            color = if (selectedStat != null) accentColor else Color.White.copy(alpha = 0.58f),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Animated segmented horizontal bar (zero layout recompositions)
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(14.dp)
                            .clip(Capsule())
                            .background(Color.White.copy(alpha = 0.10f))
                    ) {
                        val segments = ageResult.decadeDistribution
                        if (segments.isNotEmpty()) {
                            val gapPx = if (segments.size > 1) 2.5.dp.toPx() else 0f
                            val totalGapPx = gapPx * (segments.size - 1)
                            val usableW = (size.width - totalGapPx).coerceAtLeast(1f)
                            val revealScale = barFillAnim.coerceIn(0f, 1f)
                            var curX = 0f

                            segments.forEachIndexed { idx, stat ->
                                val segW = (usableW * stat.fraction * revealScale).coerceAtLeast(0f)
                                val baseColor = decadeColors[idx % decadeColors.size]
                                val isDimmed = selectedDecadeStart != null && selectedDecadeStart != stat.decadeStart
                                val drawColor = if (isDimmed) baseColor.copy(alpha = 0.28f) else baseColor
                                if (segW > 0.5f) {
                                    drawRoundRect(
                                        color = drawColor,
                                        topLeft = Offset(curX, 0f),
                                        size = Size(segW, size.height),
                                        cornerRadius = CornerRadius(size.height / 2f, size.height / 2f)
                                    )
                                }
                                curX += segW + gapPx
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Compact interactive decade pills
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                        verticalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        ageResult.decadeDistribution.forEachIndexed { idx, stat ->
                            val segColor = decadeColors[idx % decadeColors.size]
                            val isSelected = selectedDecadeStart == stat.decadeStart
                            Row(
                                modifier = Modifier
                                    .clip(Capsule())
                                    .background(
                                        if (isSelected) segColor.copy(alpha = 0.26f)
                                        else Color.Black.copy(alpha = 0.22f)
                                    )
                                    .border(
                                        width = if (isSelected) 1.dp else 0.65.dp,
                                        color = if (isSelected) segColor else Color.White.copy(alpha = 0.22f),
                                        shape = Capsule()
                                    )
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null
                                    ) {
                                        if (hapticsEnabled) {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        }
                                        val nextSelected = if (isSelected) null else stat.decadeStart
                                        selectedDecadeStart = nextSelected
                                        onInspectingChange(nextSelected != null)
                                    }
                                    .padding(horizontal = 9.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(segColor)
                                )
                                Text(
                                    text = "${stat.shortLabel} ${stat.percentage}%",
                                    style = TextStyle(
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        fontFeatureSettings = "tnum",
                                        color = Color.White
                                    )
                                )
                            }
                        }
                    }

                    val oldest = ageResult.oldestTrack
                    val newest = ageResult.newestTrack
                    if (oldest != null && newest != null) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(0.75.dp)
                                .background(Color.White.copy(alpha = 0.14f))
                        )
                        Spacer(modifier = Modifier.height(10.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "EARLIEST · ${oldest.releaseYear}",
                                    color = accentColor,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    letterSpacing = 0.8.sp
                                )
                                Text(
                                    text = oldest.title,
                                    color = Color.White,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                text = "→",
                                color = Color.White.copy(alpha = 0.45f),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp)
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                horizontalAlignment = Alignment.End
                            ) {
                                Text(
                                    text = "LATEST · ${newest.releaseYear}",
                                    color = VividCyan,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    letterSpacing = 0.8.sp
                                )
                                Text(
                                    text = newest.title,
                                    color = Color.White,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.End
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

// =========================================================================
// SLIDE 7 — SHAREABLE 9:16 SUMMARY CARD + SHARE / SAVE BUTTONS
// =========================================================================
@Composable
fun Slide7SummaryView(
    recap: LumaRecapData,
    colorSet: ArtworkColorSet,
    isCurrentSlide: Boolean,
    offsetFraction: Float,
    accentColor: Color,
    isExportingShare: Boolean,
    isExportingSave: Boolean,
    onExportStateChange: (sharing: Boolean, saving: Boolean) -> Unit,
    onFeedback: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val cardGraphicsLayer = rememberGraphicsLayer()

    val cardAnim by rememberStaggeredProgress(isCurrentSlide, delayMs = 60L)
    val actionsAnim by rememberStaggeredProgress(isCurrentSlide, delayMs = 180L)

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        // Centered 9:16 Poster Card captured cleanly by rememberGraphicsLayer
        Box(
            modifier = Modifier
                .weight(1f, fill = false)
                .aspectRatio(9f / 16f)
                .widthIn(max = 310.dp)
                .graphicsLayer {
                    alpha = cardAnim
                    translationY = (1f - cardAnim) * 32f
                    translationX = -offsetFraction * 50f
                    scaleX = 0.92f + 0.08f * cardAnim
                    scaleY = 0.92f + 0.08f * cardAnim
                }
                .drawWithContent {
                    cardGraphicsLayer.record {
                        this@drawWithContent.drawContent()
                    }
                    drawLayer(cardGraphicsLayer)
                }
        ) {
            RecapShareSummaryCard(
                recap = recap,
                colorSet = colorSet,
                accentColor = accentColor,
                modifier = Modifier.fillMaxSize()
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    alpha = actionsAnim
                    translationY = (1f - actionsAnim) * 28f
                },
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            LiquidGlassButton(
                onClick = {
                    if (isExportingShare || isExportingSave) return@LiquidGlassButton
                    onExportStateChange(true, false)
                    scope.launch {
                        try {
                            val capturedBitmap: Bitmap = cardGraphicsLayer.toImageBitmap().asAndroidBitmap()
                            val res = RecapImageExporter.shareRecapBitmap(
                                context = context,
                                capturedBitmap = capturedBitmap,
                                timeframe = recap.timeframe
                            )
                            res.onFailure {
                                onFeedback("Unable to share card: ${it.localizedMessage ?: "error"}")
                            }
                        } catch (t: Throwable) {
                            onFeedback("Unable to capture card: ${t.localizedMessage ?: "error"}")
                        } finally {
                            onExportStateChange(false, false)
                        }
                    }
                },
                text = "Share Story",
                leadingIcon = VictusIcons.Share,
                isPrimary = true,
                isLoading = isExportingShare,
                accentColor = accentColor,
                useLiveBackdrop = true,
                minHeight = 46.dp,
                modifier = Modifier.weight(1f)
            )

            LiquidGlassButton(
                onClick = {
                    if (isExportingShare || isExportingSave) return@LiquidGlassButton
                    onExportStateChange(false, true)
                    scope.launch {
                        try {
                            val capturedBitmap: Bitmap = cardGraphicsLayer.toImageBitmap().asAndroidBitmap()
                            val res = RecapImageExporter.saveRecapBitmapToGallery(
                                context = context,
                                capturedBitmap = capturedBitmap,
                                timeframe = recap.timeframe
                            )
                            res.onSuccess {
                                onFeedback("Saved to Pictures/LumaRecap")
                            }.onFailure {
                                onFeedback("Save failed: ${it.localizedMessage ?: "permission needed"}")
                            }
                        } catch (t: Throwable) {
                            onFeedback("Unable to save image: ${t.localizedMessage ?: "error"}")
                        } finally {
                            onExportStateChange(false, false)
                        }
                    }
                },
                text = "Save Image",
                leadingIcon = VictusIcons.SaveAlt,
                isPrimary = false,
                isLoading = isExportingSave,
                useLiveBackdrop = true,
                minHeight = 46.dp,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

/**
 * Self-contained 9:16 editorial Liquid Glass poster card that looks crystal-clear live
 * and exports intact with its swirling blurred artwork backdrop baked directly into PNGs.
 */
@Composable
private fun RecapShareSummaryCard(
    recap: LumaRecapData,
    colorSet: ArtworkColorSet,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    val cardShape = RoundedCornerShape(26.dp)
    val topSong = recap.topSong
    val topSongs = recap.topSongs.take(5)
    val topArtists = recap.topArtists.take(3)
    val rimColors = clearRimForAccent(accentColor)

    Box(
        modifier = modifier
            .clip(cardShape)
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(rimColors),
                shape = cardShape
            )
    ) {
        // Baked blurred poster background inside card so PNG shares always include vibrant swirls
        FluidArtworkBackground(
            colorSet = colorSet,
            isPlaying = false,
            isActive = false,
            motionEnabled = false,
            albumArtUri = topSong?.artworkModel,
            trackKey = topSong?.trackId ?: "summary"
        )

        // Subtle dark neutral depth wash preserving rich poster color & razor-sharp text contrast
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color.Black.copy(alpha = 0.28f),
                            Color.Black.copy(alpha = 0.16f),
                            Color.Black.copy(alpha = 0.42f)
                        )
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Card Header: Brand + Timeframe
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.ic_luma_logo),
                        contentDescription = "Luma",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(26.dp)
                            .clip(RoundedCornerShape(7.dp))
                    )
                    Text(
                        text = "LUMA RECAP",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 1.1.sp
                    )
                }

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color.Black.copy(alpha = 0.28f))
                        .border(0.7.dp, accentColor.copy(alpha = 0.55f), RoundedCornerShape(999.dp))
                        .padding(horizontal = 9.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = recap.timeframe.subtitle.uppercase(),
                        color = Color.White,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp
                    )
                }
            }

            // #1 Cover Highlight
            if (topSong != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color.Black.copy(alpha = 0.24f))
                        .border(
                            0.75.dp,
                            Brush.verticalGradient(DefaultClearRimColors),
                            RoundedCornerShape(18.dp)
                        )
                        .padding(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        RecapArtworkThumb(
                            artworkModel = topSong.artworkModel,
                            contentDescription = topSong.title,
                            modifier = Modifier
                                .size(58.dp)
                                .clip(RoundedCornerShape(12.dp))
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "#1 ANTHEM",
                                color = accentColor,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 1.sp
                            )
                            Text(
                                text = topSong.title,
                                color = Color.White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Black,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = topSong.artist,
                                color = Color.White.copy(alpha = 0.74f),
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // Two-column Top Songs (1-5) & Top Artists (1-3) Glass Panel
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color.Black.copy(alpha = 0.24f))
                    .border(
                        0.75.dp,
                        Brush.verticalGradient(DefaultClearRimColors),
                        RoundedCornerShape(18.dp)
                    )
                    .padding(horizontal = 12.dp, vertical = 12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Column(
                        modifier = Modifier.weight(1.25f),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text(
                            text = "TOP SONGS",
                            color = accentColor,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 0.9.sp
                        )
                        topSongs.forEachIndexed { idx, s ->
                            Text(
                                text = "${idx + 1}. ${s.title}",
                                color = Color.White,
                                fontSize = 10.sp,
                                fontWeight = if (idx == 0) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .width(0.75.dp)
                            .height(88.dp)
                            .background(Color.White.copy(alpha = 0.14f))
                    )

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text(
                            text = "TOP ARTISTS",
                            color = VividCyan,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 0.9.sp
                        )
                        topArtists.forEachIndexed { idx, a ->
                            Text(
                                text = "${idx + 1}. ${a.artist}",
                                color = Color.White,
                                fontSize = 10.sp,
                                fontWeight = if (idx == 0) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // Bottom Stats Footer: Listening Age + Total Minutes + Persona
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.Black.copy(alpha = 0.26f))
                    .border(
                        0.75.dp,
                        Brush.verticalGradient(clearRimForAccent(accentColor)),
                        RoundedCornerShape(16.dp)
                    )
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (recap.listeningAge.isEligible) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "LISTENING AGE",
                                    color = accentColor,
                                    fontSize = 8.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    letterSpacing = 0.8.sp
                                )
                                Box(
                                    modifier = Modifier
                                        .clip(Capsule())
                                        .background(accentColor.copy(alpha = 0.22f))
                                        .border(0.6.dp, accentColor.copy(alpha = 0.65f), Capsule())
                                        .padding(horizontal = 7.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = "${recap.listeningAge.listeningAge}",
                                        style = TextStyle(
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Black,
                                            fontFeatureSettings = "tnum",
                                            color = Color.White
                                        )
                                    )
                                }
                            }

                            Text(
                                text = recap.listeningAge.dominantEraLabel,
                                color = Color.White.copy(alpha = 0.90f),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(0.65.dp)
                                .background(Color.White.copy(alpha = 0.14f))
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "${recap.totalMinutes}",
                                style = TextStyle(
                                    fontSize = 21.sp,
                                    fontWeight = FontWeight.Black,
                                    fontFeatureSettings = "tnum",
                                    color = Color.White
                                )
                            )
                            Text(
                                text = "MINUTES LISTENED",
                                color = Color.White.copy(alpha = 0.68f),
                                fontSize = 8.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.8.sp
                            )
                        }

                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = "LISTENING PERSONA",
                                color = accentColor,
                                fontSize = 8.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.8.sp
                            )
                            Text(
                                text = recap.persona.title,
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RecapArtworkThumb(
    artworkModel: Any?,
    contentDescription: String,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    Box(
        modifier = modifier.background(Color.White.copy(alpha = 0.10f)),
        contentAlignment = Alignment.Center
    ) {
        if (artworkModel != null) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(artworkModel)
                    .allowHardware(false) // Important: ensures GraphicsLayer.toImageBitmap() captures artwork safely cleanly
                    .crossfade(true)
                    .build(),
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Image(
                painter = painterResource(id = R.drawable.ic_luma_logo),
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}
