package com.solocrew.crewcast.tv.net

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/** "Wi‑Fi" or "Ethernet", or "No network". Reading the Wi‑Fi's own name would need location permission. */
fun networkName(context: Context): Flow<String> = callbackFlow {
    val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    fun name(): String {
        val active = manager.activeNetwork?.let(manager::getNetworkCapabilities)
        return when {
            active == null -> "No network"
            active.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            active.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi‑Fi"
            else -> "Connected"
        }
    }
    val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) { trySend(name()) }
        override fun onLost(network: Network) { trySend(name()) }
        override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) { trySend(name()) }
    }
    trySend(name())
    val request = android.net.NetworkRequest.Builder()
        .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
        .addTransportType(NetworkCapabilities.TRANSPORT_ETHERNET)
        .build()
    manager.registerNetworkCallback(request, callback)
    awaitClose { manager.unregisterNetworkCallback(callback) }
}
