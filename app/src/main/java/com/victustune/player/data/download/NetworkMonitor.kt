package com.victustune.player.data.download

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Observes live device network connectivity so offline UI and playback bypasses
 * respond immediately in Airplane Mode without stalling on network timeouts.
 */
class NetworkMonitor(context: Context) {

    private val connectivityManager =
        context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

    private val availableNetworks = mutableSetOf<Network>()
    private val lock = Any()

    private val _isOnline = MutableStateFlow(checkCurrentConnectivity())
    val isOnline: StateFlow<Boolean> = _isOnline.asStateFlow()

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            synchronized(lock) {
                availableNetworks.add(network)
            }
            refreshState()
        }

        override fun onLost(network: Network) {
            synchronized(lock) {
                availableNetworks.remove(network)
            }
            refreshState()
        }

        override fun onCapabilitiesChanged(
            network: Network,
            networkCapabilities: NetworkCapabilities
        ) {
            synchronized(lock) {
                if (networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
                    availableNetworks.add(network)
                } else {
                    availableNetworks.remove(network)
                }
            }
            refreshState()
        }

        override fun onUnavailable() {
            refreshState()
        }
    }

    init {
        try {
            connectivityManager?.registerDefaultNetworkCallback(callback)
        } catch (_: Exception) {
            // Fallback gracefully to synchronous activeNetwork checks if registration fails
        }
    }

    private fun refreshState() {
        _isOnline.value = checkCurrentConnectivity()
    }

    private fun checkCurrentConnectivity(): Boolean {
        val cm = connectivityManager ?: return false
        val activeNetwork = cm.activeNetwork
        val capabilities = cm.getNetworkCapabilities(activeNetwork)
        if (capabilities != null && capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
            return true
        }
        synchronized(lock) {
            return availableNetworks.any { net ->
                cm.getNetworkCapabilities(net)
                    ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
            }
        }
    }
}
