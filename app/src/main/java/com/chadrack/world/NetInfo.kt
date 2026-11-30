package com.chadrack.world

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.URL

object NetInfo {

    fun connect(address: String, viaVpn: Boolean): HttpURLConnection {
        val url = URL(address)
        val conn = if (viaVpn) {
            url.openConnection(Proxy(Proxy.Type.SOCKS, InetSocketAddress("127.0.0.1", 10808)))
        } else {
            url.openConnection()
        }
        return conn as HttpURLConnection
    }

    fun publicIp(viaVpn: Boolean): String {
        return try {
            val conn = connect("https://ipinfo.io/json", viaVpn)
            conn.connectTimeout = 6000
            conn.readTimeout = 6000
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            conn.disconnect()
            val json = JSONObject(body)
            val ip = json.optString("ip", "?")
            val country = json.optString("country", "")
            if (country.isEmpty()) ip else ip + " (" + country + ")"
        } catch (e: Exception) {
            "indisponible"
        }
    }

    fun networkType(context: Context): String {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val caps = cm.getNetworkCapabilities(cm.activeNetwork)
            when {
                caps == null -> "Aucun"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
                else -> "Autre"
            }
        } catch (e: Exception) {
            "?"
        }
    }

    fun formatSpeed(bytesPerSec: Long): String {
        val bits = bytesPerSec * 8.0
        return when {
            bits >= 1000000.0 -> String.format("%.1f Mbps", bits / 1000000.0)
            bits >= 1000.0 -> String.format("%.0f Kbps", bits / 1000.0)
            else -> String.format("%.0f bps", bits)
        }
    }
}
