package io.wanjuan.app.receiver

import android.annotation.SuppressLint
import android.net.ConnectivityManager
import android.net.Network
import splitties.systemservices.connectivityManager

class NetworkChangedListener : ConnectivityManager.NetworkCallback() {
    var onNetworkChanged: (() -> Unit)? = null

    override fun onAvailable(network: Network) {
        onNetworkChanged?.invoke()
    }

    @SuppressLint("MissingPermission")
    fun register() = connectivityManager.registerDefaultNetworkCallback(this)

    fun unRegister() = connectivityManager.unregisterNetworkCallback(this)
}
