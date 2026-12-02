package com.chadrack.world

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.TrafficStats
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import libv2ray.CoreCallbackHandler
import libv2ray.CoreController
import libv2ray.Libv2ray
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.concurrent.thread

class ChadrackVpnService : VpnService() {

    companion object {
        const val ACTION_START = "com.chadrack.world.START"
        const val ACTION_STOP = "com.chadrack.world.STOP"
        const val EXTRA_CONFIG = "config_json"
        const val EXTRA_NAME = "server_name"
        const val STATE_OFF = 0
        const val STATE_CONNECTING = 1
        const val STATE_CONNECTED = 2
        const val STATE_RECONNECTING = 3
        const val PROBE_URL = "https://www.gstatic.com/generate_204"

        @Volatile
        var state = STATE_OFF

        @Volatile
        var startTime = 0L

        @Volatile
        var lastError = ""

        @Volatile
        var lastLatency = 0L

        val isRunning: Boolean
            get() = state == STATE_CONNECTED

        val isActive: Boolean
            get() = state != STATE_OFF

        private val logLines = ArrayList<String>()
        private val clock = SimpleDateFormat("HH:mm:ss", Locale.getDefault())

        @Synchronized
        fun log(message: String) {
            logLines.add("[" + clock.format(Date()) + "] " + message)
            if (logLines.size > 300) logLines.removeAt(0)
        }

        @Synchronized
        fun logText(): String {
            return if (logLines.isEmpty()) "Le journal est vide." else logLines.joinToString(10.toChar().toString())
        }
    }

    private var tun: ParcelFileDescriptor? = null

    @Volatile
    private var controller: CoreController? = null
    private var configJson = ""
    private var serverName = "VPN"

    @Volatile
    private var session = 0

    @Volatile
    private var networkChanged = false
    private var lostNetwork = false
    private var netCallback: ConnectivityManager.NetworkCallback? = null
    private var lastUsageRx = -1L
    private var lastUsageTx = -1L
    private var pendingRx = 0L
    private var pendingTx = 0L
    private var usageTicks = 0

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                log("Deconnexion demandee")
                shutdown()
                return START_NOT_STICKY
            }
            ACTION_START -> {
                val json = intent.getStringExtra(EXTRA_CONFIG) ?: return START_NOT_STICKY
                configJson = json
                serverName = intent.getStringExtra(EXTRA_NAME) ?: "VPN"
                lastError = ""
                startForeground(1, buildNotification("Connexion..."))
                begin()
            }
        }
        return START_NOT_STICKY
    }

    override fun onRevoke() {
        log("Autorisation VPN retiree")
        shutdown()
    }

    override fun onDestroy() {
        session++
        flushUsage()
        stopEngine()
        try {
            tun?.close()
        } catch (e: Exception) {
        }
        tun = null
        unwatchNetwork()
        super.onDestroy()
    }

    private fun begin() {
        session++
        val token = session
        setState(STATE_CONNECTING)
        watchNetwork()
        thread { sessionLoop(token) }
    }

    private fun sessionLoop(token: Int) {
        val auto = getSharedPreferences("chadrack", Context.MODE_PRIVATE)
            .getBoolean("autoReconnect", true)
        var everConnected = false
        var attempt = 0
        while (token == session) {
            val ok = connectOnce(token)
            if (token != session) {
                stopEngine()
                return
            }
            if (ok) {
                everConnected = true
                attempt = 0
                setState(STATE_CONNECTED)
                monitor(token)
                flushUsage()
                if (token != session) {
                    stopEngine()
                    return
                }
                stopEngine()
                if (!auto) {
                    fail(token, "Connexion perdue")
                    return
                }
                setState(STATE_RECONNECTING)
                log("Connexion perdue, reconnexion...")
            } else {
                stopEngine()
                attempt++
                val maxAttempts = if (everConnected) 5 else 2
                if (!auto || attempt >= maxAttempts) {
                    fail(token, if (lastError.isEmpty()) "Impossible de se connecter" else lastError)
                    return
                }
                setState(STATE_RECONNECTING)
                log("Nouvelle tentative " + attempt + "/" + maxAttempts)
                if (!pause(token, 3000L * attempt)) return
            }
        }
    }

    private fun connectOnce(token: Int): Boolean {
        try {
            if (tun == null) {
                val builder = Builder()
                    .setSession("Chadrack World")
                    .setMtu(1500)
                    .addAddress("10.10.14.1", 24)
                    .addRoute("0.0.0.0", 0)
                    .addDnsServer("1.1.1.1")
                    .addDnsServer("8.8.8.8")
                try {
                    builder.addDisallowedApplication(packageName)
                } catch (e: Exception) {
                    log("Impossible d'exclure l'application")
                }
                tun = builder.establish()
                if (tun == null) {
                    lastError = "Autorisation VPN refusee"
                    log("Echec : " + lastError)
                    return false
                }
                log("Tunnel cree")
            }

            val config = prepareConfig(configJson)
            Libv2ray.initCoreEnv(filesDir.absolutePath, "")
            try {
                log("Moteur : " + Libv2ray.checkVersionX())
            } catch (e: Throwable) {
            }

            val handler = object : CoreCallbackHandler {
                override fun startup(): Long {
                    return 0
                }

                override fun shutdown(): Long {
                    return 0
                }

                override fun onEmitStatus(code: Long, message: String?): Long {
                    if (!message.isNullOrBlank()) log("Moteur : " + message)
                    return 0
                }
            }
            val ctl = Libv2ray.newCoreController(handler)
            controller = ctl
            val fd = tun!!.dup().detachFd()
            log("Connexion au serveur...")
            ctl.startLoop(config, fd)

            log("Verification de la connexion...")
            for (i in 1..2) {
                if (token != session) return false
                val ms = probe()
                if (ms > 0L) {
                    lastLatency = ms
                    log("Connexion verifiee : " + ms + " ms")
                    lastUsageRx = -1L
                    lastUsageTx = -1L
                    return true
                }
                Thread.sleep(1000)
            }
            lastError = "Le serveur ne repond pas"
            log("Echec : " + lastError)
            return false
        } catch (e: Exception) {
            lastError = "Erreur : " + (e.message ?: "inconnue")
            log(lastError)
            return false
        }
    }

    private fun prepareConfig(json: String): String {
        val share = getSharedPreferences("chadrack", Context.MODE_PRIVATE)
            .getBoolean("shareProxy", false)
        val cfg = JSONObject(json)
        val inbounds = cfg.optJSONArray("inbounds") ?: JSONArray()
        for (i in 0 until inbounds.length()) {
            val inbound = inbounds.optJSONObject(i) ?: continue
            if (inbound.optString("protocol") == "socks") {
                inbound.put("tag", "socks-in")
                inbound.put("listen", if (share) "0.0.0.0" else "127.0.0.1")
            }
        }
        if (share) {
            inbounds.put(
                JSONObject()
                    .put("tag", "http-in")
                    .put("port", 10809)
                    .put("listen", "0.0.0.0")
                    .put("protocol", "http")
                    .put("settings", JSONObject())
            )
            log("Partage Hotspot actif (HTTP 10809, SOCKS5 10808)")
        }
        inbounds.put(
            JSONObject()
                .put("tag", "tun-device")
                .put("port", 0)
                .put("protocol", "tun")
                .put("settings", JSONObject().put("name", "xray0"))
                .put(
                    "sniffing",
                    JSONObject().put("enabled", true)
                        .put("destOverride", JSONArray().put("http").put("tls"))
                )
        )
        cfg.put("inbounds", inbounds)
        return cfg.toString()
    }

    private fun probe(): Long {
        return try {
            controller?.measureDelay(PROBE_URL) ?: -1L
        } catch (e: Exception) {
            -1L
        }
    }

    private fun monitor(token: Int) {
        var fails = 0
        while (token == session) {
            var waited = 0
            while (waited < 15 && token == session && !networkChanged) {
                if (!pause(token, 1000L)) return
                trackUsage()
                waited++
            }
            if (token != session) return
            if (networkChanged) {
                networkChanged = false
                log("Changement de reseau detecte")
                return
            }
            val ms = probe()
            if (ms > 0L) {
                fails = 0
                lastLatency = ms
            } else {
                fails++
                log("Test de connexion echoue (" + fails + "/2)")
                if (fails >= 2) return
            }
        }
    }

    @Synchronized
    private fun trackUsage() {
        val uid = android.os.Process.myUid()
        val rx = TrafficStats.getUidRxBytes(uid)
        val tx = TrafficStats.getUidTxBytes(uid)
        if (rx < 0L || tx < 0L) return
        if (lastUsageRx >= 0L) {
            pendingRx += maxOf(0L, rx - lastUsageRx)
            pendingTx += maxOf(0L, tx - lastUsageTx)
        }
        lastUsageRx = rx
        lastUsageTx = tx
        usageTicks++
        if (usageTicks % 10 == 0) flushUsage()
    }

    @Synchronized
    private fun flushUsage() {
        if (pendingRx > 0L || pendingTx > 0L) {
            UsageStore.add(
                getSharedPreferences("chadrack", Context.MODE_PRIVATE),
                pendingRx, pendingTx
            )
        }
        pendingRx = 0L
        pendingTx = 0L
    }

    private fun pause(token: Int, ms: Long): Boolean {
        return try {
            Thread.sleep(ms)
            token == session
        } catch (e: InterruptedException) {
            false
        }
    }

    private fun stopEngine() {
        try {
            controller?.stopLoop()
        } catch (e: Exception) {
        }
        controller = null
    }

    private fun fail(token: Int, message: String) {
        if (token != session) return
        lastError = message
        log("Echec : " + message)
        shutdown()
    }

    private fun shutdown() {
        session++
        flushUsage()
        stopEngine()
        try {
            tun?.close()
        } catch (e: Exception) {
        }
        tun = null
        unwatchNetwork()
        if (state != STATE_OFF) log("Deconnecte")
        setState(STATE_OFF)
        stopForeground(true)
        stopSelf()
    }

    private fun setState(newState: Int) {
        state = newState
        if (newState == STATE_CONNECTED && startTime == 0L) startTime = System.currentTimeMillis()
        if (newState == STATE_OFF) startTime = 0L
        if (newState == STATE_CONNECTED) log("Connecte a " + serverName)
        if (newState != STATE_OFF) {
            val label = when (newState) {
                STATE_CONNECTED -> "Connecte"
                STATE_RECONNECTING -> "Reconnexion..."
                else -> "Connexion..."
            }
            val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
            manager.notify(1, buildNotification(label))
        }
        sendBroadcast(Intent("com.chadrack.world.STATE").setPackage(packageName))
    }

    private fun watchNetwork() {
        unwatchNetwork()
        try {
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val cb = object : ConnectivityManager.NetworkCallback() {
                override fun onLost(network: Network) {
                    lostNetwork = true
                    log("Reseau perdu")
                }

                override fun onAvailable(network: Network) {
                    if (lostNetwork) {
                        lostNetwork = false
                        log("Reseau retabli")
                        networkChanged = true
                    }
                }
            }
            cm.registerDefaultNetworkCallback(cb)
            netCallback = cb
        } catch (e: Exception) {
            log("Surveillance du reseau indisponible")
        }
    }

    private fun unwatchNetwork() {
        val cb = netCallback ?: return
        try {
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            cm.unregisterNetworkCallback(cb)
        } catch (e: Exception) {
        }
        netCallback = null
        lostNetwork = false
    }

    @Suppress("DEPRECATION")
    private fun buildNotification(label: String): Notification {
        val channelId = "chadrack_vpn"
        val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(channelId, "VPN", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = Intent(this, ChadrackVpnService::class.java).setAction(ACTION_STOP)
        val stop = PendingIntent.getService(this, 1, stopIntent, PendingIntent.FLAG_IMMUTABLE)
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, channelId)
        } else {
            Notification.Builder(this)
        }
        return builder
            .setContentTitle("Chadrack World")
            .setContentText(label + " : " + serverName)
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentIntent(open)
            .setOngoing(true)
            .addAction(
                Notification.Action.Builder(
                    android.R.drawable.ic_menu_close_clear_cancel, "Deconnecter", stop
                ).build()
            )
            .build()
    }
}
