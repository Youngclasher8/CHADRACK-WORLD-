package com.chadrack.world

import android.net.Uri
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject

object LinkParser {

    fun toXrayJson(link: String): String? {
        val trimmed = link.trim()
        return try {
            when {
                trimmed.startsWith("vless://") -> buildVless(trimmed)
                trimmed.startsWith("vmess://") -> buildVmess(trimmed)
                else -> null
            }
        } catch (e: Exception) {
            null
        }
    }

    private fun buildVless(link: String): String {
        val uri = Uri.parse(link)
        val uuid = uri.userInfo ?: ""
        val host = uri.host ?: ""
        val port = if (uri.port > 0) uri.port else 443
        val q = { k: String -> uri.getQueryParameter(k) }

        val network = q("type") ?: "tcp"
        val security = q("security") ?: "none"

        val user = JSONObject()
            .put("id", uuid)
            .put("encryption", q("encryption") ?: "none")
        q("flow")?.let { if (it.isNotEmpty()) user.put("flow", it) }

        val vnext = JSONObject()
            .put("address", host)
            .put("port", port)
            .put("users", JSONArray().put(user))

        val settings = JSONObject().put("vnext", JSONArray().put(vnext))
        val stream = buildStream(
            network, security,
            q("sni") ?: q("host") ?: host,
            q("host"), q("path"), q("alpn"), q("fp"),
            q("pbk"), q("sid"), q("serviceName")
        )
        return buildConfig("vless", settings, stream)
    }

    private fun buildVmess(link: String): String {
        val raw = link.removePrefix("vmess://")
        val decoded = String(Base64.decode(raw, Base64.DEFAULT or Base64.URL_SAFE))
        val j = JSONObject(decoded)

        val host = j.optString("add")
        val port = j.optString("port", "443").toIntOrNull() ?: 443
        val network = j.optString("net", "tcp")
        val security = if (j.optString("tls") == "tls") "tls" else "none"

        val user = JSONObject()
            .put("id", j.optString("id"))
            .put("alterId", j.optString("aid", "0").toIntOrNull() ?: 0)
            .put("security", j.optString("scy", "auto"))

        val vnext = JSONObject()
            .put("address", host)
            .put("port", port)
            .put("users", JSONArray().put(user))

        val settings = JSONObject().put("vnext", JSONArray().put(vnext))
        val sni = j.optString("sni").ifEmpty { j.optString("host").ifEmpty { host } }
        val stream = buildStream(
            network, security, sni,
            j.optString("host").ifEmpty { null },
            j.optString("path").ifEmpty { null },
            j.optString("alpn").ifEmpty { null },
            j.optString("fp").ifEmpty { null },
            null, null, null
        )
        return buildConfig("vmess", settings, stream)
    }

    private fun buildStream(
        network: String, security: String, sni: String,
        host: String?, path: String?, alpn: String?, fp: String?,
        pbk: String?, sid: String?, serviceName: String?
    ): JSONObject {
        val stream = JSONObject().put("network", network).put("security", security)

        when (security) {
            "tls" -> {
                val tls = JSONObject().put("serverName", sni).put("allowInsecure", false)
                alpn?.let { tls.put("alpn", JSONArray(it.split(","))) }
                fp?.let { tls.put("fingerprint", it) }
                stream.put("tlsSettings", tls)
            }
            "reality" -> {
                val r = JSONObject().put("serverName", sni)
                fp?.let { r.put("fingerprint", it) }
                pbk?.let { r.put("publicKey", it) }
                sid?.let { r.put("shortId", it) }
                stream.put("realitySettings", r)
            }
        }

        when (network) {
            "ws" -> {
                val ws = JSONObject().put("path", path ?: "/")
                host?.let { ws.put("headers", JSONObject().put("Host", it)) }
                stream.put("wsSettings", ws)
            }
            "grpc" -> {
                stream.put("grpcSettings", JSONObject().put("serviceName", serviceName ?: ""))
            }
            "httpupgrade" -> {
                val h = JSONObject().put("path", path ?: "/")
                host?.let { h.put("host", it) }
                stream.put("httpupgradeSettings", h)
            }
        }
        return stream
    }

    private fun buildConfig(protocol: String, settings: JSONObject, stream: JSONObject): String {
        val proxyOut = JSONObject()
            .put("tag", "proxy")
            .put("protocol", protocol)
            .put("settings", settings)
            .put("streamSettings", stream)

        val direct = JSONObject().put("tag", "direct").put("protocol", "freedom")

        val inbound = JSONObject()
            .put("tag", "tun-in")
            .put("port", 10808)
            .put("protocol", "socks")
            .put("settings", JSONObject().put("udp", true))
            .put(
                "sniffing",
                JSONObject().put("enabled", true)
                    .put("destOverride", JSONArray().put("http").put("tls"))
            )

        val dns = JSONObject()
            .put("servers", JSONArray().put("1.1.1.1").put("8.8.8.8"))

        return JSONObject()
            .put("log", JSONObject().put("loglevel", "warning"))
            .put("dns", dns)
            .put("inbounds", JSONArray().put(inbound))
            .put("outbounds", JSONArray().put(proxyOut).put(direct))
            .toString()
    }
}
