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

data class SpotifyDeepLinkRequest(
    val nonce: Long,
    val sharedUrl: String? = null,
    val openAccountTab: Boolean = false
)

class MainActivity : ComponentActivity() {

    companion object {
        const val EXTRA_OPEN_NOW_PLAYING = "com.victustune.player.extra.OPEN_NOW_PLAYING"
        const val EXTRA_OPEN_LYRICS = "com.victustune.player.extra.OPEN_LYRICS"
    }

    private var widgetDeepLinkRequest by mutableStateOf<WidgetDeepLinkRequest?>(null)
    private var spotifyDeepLinkRequest by mutableStateOf<SpotifyDeepLinkRequest?>(null)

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
        handleSpotifyIntent(intent)
        checkAndRequestPermissions()

        setContent {
            VictusTuneTheme {
                MainScreen(
                    viewModel = viewModel,
                    widgetDeepLinkRequest = widgetDeepLinkRequest,
                    onConsumeWidgetDeepLink = { widgetDeepLinkRequest = null },
                    spotifyDeepLinkRequest = spotifyDeepLinkRequest,
                    onConsumeSpotifyDeepLink = { spotifyDeepLinkRequest = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleWidgetDeepLinkIntent(intent)
        handleSpotifyIntent(intent)
    }

    private fun handleSpotifyIntent(intent: Intent?) {
        if (intent == null) return
        val dataUri = intent.data
        if (dataUri != null && viewModel.isSpotifyAuthRedirectUri(dataUri)) {
            viewModel.handleSpotifyAuthRedirect(dataUri)
            spotifyDeepLinkRequest = SpotifyDeepLinkRequest(
                nonce = System.nanoTime(),
                openAccountTab = true
            )
            intent.data = null
            return
        }

        val sharedText = when (intent.action) {
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)
            Intent.ACTION_VIEW -> dataUri?.toString()
            else -> null
        }
        val extracted = viewModel.extractSpotifyShareInput(sharedText)
        if (!extracted.isNullOrBlank()) {
            spotifyDeepLinkRequest = SpotifyDeepLinkRequest(
                nonce = System.nanoTime(),
                sharedUrl = extracted,
                openAccountTab = false
            )
            if (intent.action == Intent.ACTION_SEND) {
                intent.removeExtra(Intent.EXTRA_TEXT)
            }
        }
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
