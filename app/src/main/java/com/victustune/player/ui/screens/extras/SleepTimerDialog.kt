package com.victustune.player.ui.screens.extras

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.victustune.player.ui.components.LiquidGlassButton
import com.victustune.player.ui.theme.*

@Composable
fun SleepTimerDialog(
    remainingSeconds: Int?,
    onSetTimerMinutes: (Int) -> Unit,
    onCancelTimer: () -> Unit,
    onDismiss: () -> Unit
) {
    val presets = listOf(15, 30, 45, 60, 90)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Sleep Timer",
                style = MaterialTheme.typography.titleLarge,
                color = TextPrimary
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (remainingSeconds != null && remainingSeconds > 0) {
                    val minutes = remainingSeconds / 60
                    val seconds = remainingSeconds % 60
                    Text(
                        text = "Active: %02d:%02d remaining".format(minutes, seconds),
                        color = VividCyan,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold
                    )

                    LiquidGlassButton(
                        onClick = {
                            onCancelTimer()
                            onDismiss()
                        },
                        text = "Turn Off Timer",
                        isPrimary = true,
                        accentColor = Color(0xFFEF4444),
                        useLiveBackdrop = false,
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    Text(
                        text = "Stop playback automatically after:",
                        color = TextSecondary,
                        style = MaterialTheme.typography.bodyMedium
                    )

                    presets.forEach { minutes ->
                        LiquidGlassButton(
                            onClick = {
                                onSetTimerMinutes(minutes)
                                onDismiss()
                            },
                            text = "$minutes minutes",
                            isPrimary = false,
                            useLiveBackdrop = false,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        },
        confirmButton = {
            LiquidGlassButton(
                onClick = onDismiss,
                text = "Close",
                isPrimary = false,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                minHeight = 34.dp,
                useLiveBackdrop = false
            )
        },
        containerColor = DarkSurface
    )
}
