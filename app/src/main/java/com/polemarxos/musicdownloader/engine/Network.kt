package com.polemarxos.musicdownloader.engine

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities

object Network {
    /** True on Wi-Fi / Ethernet (an unmetered network), false on mobile data or offline. */
    fun onWifi(context: Context): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return true
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
    }
}
