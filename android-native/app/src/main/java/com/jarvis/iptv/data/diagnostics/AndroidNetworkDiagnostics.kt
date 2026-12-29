package com.jarvis.iptv.data.diagnostics

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import java.net.NetworkInterface
import java.util.Collections

/** Best-effort device connection type without requesting additional permissions. */
object AndroidNetworkDiagnostics {
    fun connectionSummary(context: Context): String {
        val viaConnectivity = runCatching {
            val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return@runCatching null
            val network = manager.activeNetwork ?: return@runCatching null
            val caps = manager.getNetworkCapabilities(network) ?: return@runCatching null
            when {
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Cellular"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_BLUETOOTH) -> "Bluetooth"
                else -> "Other"
            }
        }.getOrNull()
        if (!viaConnectivity.isNullOrBlank()) return viaConnectivity

        val names = runCatching {
            Collections.list(NetworkInterface.getNetworkInterfaces()).mapNotNull { iface ->
                runCatching {
                    if (iface.isUp && !iface.isLoopback) iface.name.lowercase() else null
                }.getOrNull()
            }
        }.getOrDefault(emptyList())
        return when {
            names.any { it.startsWith("eth") } -> "Ethernet"
            names.any { it.startsWith("wlan") || it.startsWith("wifi") } -> "Wi-Fi"
            names.any {
                it.startsWith("rmnet") || it.startsWith("ccmni") ||
                    it.startsWith("wwan") || it.startsWith("radio")
            } -> "Cellular"
            names.any { it.startsWith("tun") || it.startsWith("ppp") } -> "VPN"
            names.isNotEmpty() -> "Other"
            else -> "Offline"
        }
    }
}
