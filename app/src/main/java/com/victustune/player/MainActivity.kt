package com.victustune.player

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import com.victustune.player.ui.screens.MainScreen
import com.victustune.player.ui.theme.VictusTuneTheme
import com.victustune.player.ui.viewmodel.PlayerViewModel

data class WidgetDeepLinkRequest(
    val nonce: Long,
    val openNowPlaying: Boolean,
    val openLyrics: Boolean
)

class MainActivity : ComponentActivity() {

    companion object {
        const val EXTRA_OPEN_NOW_PLAYING = "com.victustune.player.extra.OPEN_NOW_PLAYING"
        const val EXTRA_OPEN_LYRICS = "com.victustune.player.extra.OPEN_LYRICS"
    }

    private var widgetDeepLinkRequest by mutableStateOf<WidgetDeepLinkRequest?>(null)

    private val viewModel: PlayerViewModel by viewModels {
        PlayerViewModel.factory(application as VictusTuneApp)
    }

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val granted = permissions.entries.any { it.value }
        if (granted) {
            viewModel.refresh()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        handleWidgetDeepLinkIntent(intent)
        checkAndRequestPermissions()

        setContent {
            VictusTuneTheme {
                MainScreen(
                    viewModel = viewModel,
                    widgetDeepLinkRequest = widgetDeepLinkRequest,
                    onConsumeWidgetDeepLink = { widgetDeepLinkRequest = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleWidgetDeepLinkIntent(intent)
    }

    private fun handleWidgetDeepLinkIntent(intent: Intent?) {
        if (intent == null) return
        val openLyrics = intent.getBooleanExtra(EXTRA_OPEN_LYRICS, false)
        val openNowPlaying = intent.getBooleanExtra(EXTRA_OPEN_NOW_PLAYING, false) || openLyrics
        if (openNowPlaying) {
            widgetDeepLinkRequest = WidgetDeepLinkRequest(
                nonce = System.nanoTime(),
                openNowPlaying = true,
                openLyrics = openLyrics
            )
            intent.removeExtra(EXTRA_OPEN_NOW_PLAYING)
            intent.removeExtra(EXTRA_OPEN_LYRICS)
        }
    }

    override fun onStart() {
        super.onStart()
        viewModel.setAppInForeground(true)
    }

    override fun onStop() {
        viewModel.setAppInForeground(false)
        super.onStop()
    }

    private fun checkAndRequestPermissions() {
        val permissionsToRequest = mutableListOf<String>()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_AUDIO)
                != PackageManager.PERMISSION_GRANTED
            ) {
                permissionsToRequest.add(Manifest.permission.READ_MEDIA_AUDIO)
            }
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                permissionsToRequest.add(Manifest.permission.POST_NOTIFICATIONS)
            }
        } else {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED
            ) {
                permissionsToRequest.add(Manifest.permission.READ_EXTERNAL_STORAGE)
            }
        }

        if (permissionsToRequest.isNotEmpty()) {
            requestPermissionLauncher.launch(permissionsToRequest.toTypedArray())
        }
    }
}
