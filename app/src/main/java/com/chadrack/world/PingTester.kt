package com.chadrack.world

import android.net.Uri
import android.util.Base64
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Socket

object PingTester {

    fun hostPort(text: String): Pair<String, Int>? {
        val t = text.trim()
        val idx = t.lastIndexOf(':')
        if (idx <= 0) return null
        val port = t.substring(idx + 1).toIntOrNull() ?: return null
        return Pair(t.substring(0, idx), port)
    }

    fun linkHostPort(link: String): Pair<String, Int>? {
        return try {
            val l = link.trim()
            when {
                l.startsWith("vless://") -> {
                    val uri = Uri.parse(l)
                    val host = uri.host ?: return null
                    Pair(host, if (uri.port > 0) uri.port else 443)
                }
                l.startsWith("vmess://") -> {
                    val raw = l.removePrefix("vmess://")
                    val json = JSONObject(String(Base64.decode(raw, Base64.DEFAULT or Base64.URL_SAFE)))
                    val host = json.optString("add")
                    if (host.isEmpty()) return null
                    Pair(host, json.optString("port", "443").toIntOrNull() ?: 443)
                }
                else -> null
            }
        } catch (e: Exception) {
            null
        }
    }

    fun measure(server: Server): Long {
        val target = hostPort(server.proxy) ?: linkHostPort(server.config) ?: return -1L
        return try {
            val start = System.currentTimeMillis()
            Socket().use { socket ->
                socket.connect(InetSocketAddress(target.first, target.second), 3000)
            }
            System.currentTimeMillis() - start
        } catch (e: Exception) {
            -1L
        }
    }

    fun httpPing(viaVpn: Boolean): Long {
        return try {
            val conn: HttpURLConnection = NetInfo.connect("https://www.gstatic.com/generate_204", viaVpn)
            conn.connectTimeout = 5000
            conn.readTimeout = 5000
            conn.instanceFollowRedirects = false
            val start = System.currentTimeMillis()
            conn.responseCode
            val elapsed = System.currentTimeMillis() - start
            conn.disconnect()
            elapsed
        } catch (e: Exception) {
            -1L
        }
    }
}
