package com.example.download

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class NetworkState(
    val isConnected: Boolean = false,
    val isWifiOrUnmetered: Boolean = false,
    val isMetered: Boolean = false
)

class NetworkConstraintMonitor(context: Context) {
    private val connectivityManager =
        context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    private val _networkState = MutableStateFlow(readCurrentState())
    val networkState: StateFlow<NetworkState> = _networkState.asStateFlow()

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            _networkState.value = readCurrentState()
        }

        override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
            _networkState.value = readCurrentState()
        }

        override fun onLost(network: Network) {
            _networkState.value = readCurrentState()
        }
    }

    init {
        runCatching {
            val request = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            connectivityManager.registerNetworkCallback(request, callback)
        }
    }

    fun readCurrentState(): NetworkState {
        val active = connectivityManager.activeNetwork ?: return NetworkState()
        val caps = connectivityManager.getNetworkCapabilities(active) ?: return NetworkState()
        val connected = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        val unmetered = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
        return NetworkState(
            isConnected = connected,
            isWifiOrUnmetered = connected && unmetered,
            isMetered = connected && !unmetered
        )
    }

    fun isDownloadAllowed(wifiOnly: Boolean): Boolean {
        val state = readCurrentState()
        return isAllowedForPolicy(state, wifiOnly)
    }

    companion object {
        fun isAllowedForPolicy(state: NetworkState, wifiOnly: Boolean): Boolean {
            if (!state.isConnected) return false
            return if (wifiOnly) state.isWifiOrUnmetered else true
        }
    }
}
