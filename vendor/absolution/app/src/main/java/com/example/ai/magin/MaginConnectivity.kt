package com.example.ai.magin

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Live online/offline signal for MAGIN-X engine routing (ConnectivityManager default-network
 * callback). Online → keyless cloud cores; offline → Gemini Nano / Transformers.js / local.
 */
object MaginConnectivity {
    private const val TAG = "MaginConnectivity"
    private val _online = MutableStateFlow(true)
    val online: StateFlow<Boolean> = _online.asStateFlow()
    @Volatile private var registered = false
    private var cm: ConnectivityManager? = null

    val isOnline: Boolean get() = _online.value

    fun init(context: Context) {
        if (registered) return
        val manager = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        cm = manager
        _online.value = currentlyOnline(manager)
        runCatching {
            manager.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    _online.value = currentlyOnline(manager, network)
                }

                override fun onLost(network: Network) {
                    _online.value = currentlyOnline(manager)
                }

                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                    _online.value = hasInternet(caps)
                }

                override fun onUnavailable() {
                    _online.value = false
                }
            })
            registered = true
        }.onFailure { Log.w(TAG, "Connectivity callback unavailable: ${it.message}") }
    }

    /** Re-reads the current state (used right before routing a request). */
    fun refresh(): Boolean {
        val manager = cm ?: return _online.value
        val now = currentlyOnline(manager)
        _online.value = now
        return now
    }

    private fun currentlyOnline(manager: ConnectivityManager, network: Network? = null): Boolean = runCatching {
        val n = network ?: manager.activeNetwork ?: return@runCatching false
        val caps = manager.getNetworkCapabilities(n) ?: return@runCatching false
        hasInternet(caps)
    }.getOrDefault(true)

    private fun hasInternet(caps: NetworkCapabilities): Boolean {
        val internet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        val validated = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        } else true
        return internet && validated
    }
}
