package com.victustune.player.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.victustune.player.ui.theme.ElectricPurple
import com.victustune.player.ui.theme.TextSecondary
import com.victustune.player.ui.theme.VictusIcons
import com.victustune.player.ui.theme.VividCyan
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Crystal-clear Liquid Glass entry card with subtle animated rim inviting the user
 * to launch the full-screen Luma Recap interactive story.
 */
@Composable
fun LumaRecapEntryBanner(
    previewMinutes: Int,
    totalEventsCount: Int,
    accentColor: Color,
    onClick: () -> Unit,
    listeningAge: Int? = null,
    useLiveBackdrop: Boolean = false,
    compact: Boolean = false,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val hapticsEnabled = LocalHapticsEnabled.current
    val infinite = rememberInfiniteTransition(label = "recapRimOrbit")
    val phase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI.toFloat()),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 4800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "recapRimPhase"
    )

    val rimColorA = lerp(accentColor, Color.White, 0.25f)
    val rimColorB = lerp(VividCyan, ElectricPurple, (sin(phase) + 1f) * 0.5f)
    val rimColorC = lerp(accentColor, VividCyan, (cos(phase) + 1f) * 0.5f)
    val rimColors = listOf(
        rimColorA.copy(alpha = 0.72f),
        rimColorB.copy(alpha = 0.22f),
        rimColorC.copy(alpha = 0.55f)
    )
    val shape = RoundedCornerShape(if (compact) 16.dp else 22.dp)

    val subtitleText = when {
        totalEventsCount >= 3 && previewMinutes > 0 ->
            "$previewMinutes min listened • $totalEventsCount plays ready"
        totalEventsCount in 1..2 ->
            "$totalEventsCount of 3 tracks logged • Tap to preview"
        else ->
            "Your 7-slide interactive sound story • Preview Demo"
    }

    val containerModifier = if (useLiveBackdrop) {
        modifier
            .fillMaxWidth()
            .liquidGlass(
                shape = shape,
                blurRadius = 6.dp,
                refractionHeight = 14.dp,
                refractionAmount = 26.dp,
                tintColor = accentColor,
                tintAlpha = 0.08f,
                surfaceLiftAlpha = 0.12f,
                elevation = 8.dp,
                borderWidth = 1.dp,
                rimColors = rimColors
            )
    } else {
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color.Black.copy(alpha = 0.20f))
            .border(
                width = 0.9.dp,
                brush = Brush.linearGradient(colors = rimColors),
                shape = shape
            )
    }

    Row(
        modifier = containerModifier
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                if (hapticsEnabled) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
                onClick()
            }
            .padding(
                horizontal = if (compact) 14.dp else 16.dp,
                vertical = if (compact) 12.dp else 14.dp
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(if (compact) 38.dp else 44.dp)
                .clip(CircleShape)
                .background(
                    Brush.linearGradient(
                        listOf(
                            accentColor.copy(alpha = 0.30f),
                            VividCyan.copy(alpha = 0.22f)
                        )
                    )
                )
                .border(0.75.dp, Color.White.copy(alpha = 0.42f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = VictusIcons.AutoAwesome,
                contentDescription = "Luma Recap",
                tint = Color.White,
                modifier = Modifier.size(if (compact) 19.dp else 22.dp)
            )
        }

        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "Luma Recap",
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = if (compact) 15.sp else 16.sp
                    ),
                    color = Color.White,
                    maxLines = 1
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(accentColor.copy(alpha = 0.20f))
                        .border(0.6.dp, accentColor.copy(alpha = 0.48f), RoundedCornerShape(999.dp))
                        .padding(horizontal = 7.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = "STORY",
                        color = Color.White,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.6.sp
                    )
                }
                if (listeningAge != null && listeningAge > 0) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color.Black.copy(alpha = 0.28f))
                            .border(0.6.dp, VividCyan.copy(alpha = 0.52f), RoundedCornerShape(999.dp))
                            .padding(horizontal = 7.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "Listening Age · $listeningAge",
                            color = VividCyan,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitleText,
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = "Open Luma Recap",
            tint = Color.White.copy(alpha = 0.90f),
            modifier = Modifier.size(22.dp)
        )
    }
}
