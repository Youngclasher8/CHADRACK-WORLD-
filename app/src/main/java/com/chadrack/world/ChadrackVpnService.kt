package com.chadrack.world

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.Log
import libv2ray.CoreCallbackHandler
import libv2ray.CoreController
import libv2ray.Libv2ray
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ChadrackVpnService : VpnService() {

    companion object {
        const val ACTION_START = "com.chadrack.world.START"
        const val ACTION_STOP = "com.chadrack.world.STOP"
        const val EXTRA_CONFIG = "config_json"
        const val EXTRA_NAME = "server_name"
        const val TAG = "ChadrackVpn"

        @Volatile
        var isRunning = false

        @Volatile
        var startTime = 0L

        private val logLines = ArrayList<String>()
        private val clock = SimpleDateFormat("HH:mm:ss", Locale.getDefault())

        @Synchronized
        fun log(message: String) {
            logLines.add("[" + clock.format(Date()) + "] " + message)
            if (logLines.size > 300) logLines.removeAt(0)
        }

        @Synchronized
        fun logText(): String {
            return if (logLines.isEmpty()) "Le journal est vide." else logLines.joinToString("\n")
        }
    }

    private var tun: ParcelFileDescriptor? = null
    private var controller: CoreController? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopVpn()
                return START_NOT_STICKY
            }
            ACTION_START -> {
                val json = intent.getStringExtra(EXTRA_CONFIG) ?: return START_NOT_STICKY
                val name = intent.getStringExtra(EXTRA_NAME) ?: "VPN"
                startForeground(1, buildNotification(name))
                log("Demarrage vers " + name)
                startVpn(json)
            }
        }
        return START_NOT_STICKY
    }

    private fun startVpn(json: String) {
        try {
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
            val fd = tun?.fd ?: run {
                log("Le tunnel n'a pas pu etre cree")
                stopVpn()
                return
            }
            log("Tunnel cree")

            Libv2ray.initCoreEnv(filesDir.absolutePath, "")
            controller = Libv2ray.newCoreController(object : CoreCallbackHandler {
                override fun startup(): Long {
                    log("Moteur demarre")
                    return 0
                }

                override fun shutdown(): Long {
                    log("Moteur arrete")
                    return 0
                }

                override fun onEmitStatus(code: Long, message: String?): Long {
                    log("Moteur : " + message)
                    return 0
                }
            })
            log("Connexion au serveur...")
            controller?.startLoop(json, fd)
            isRunning = true
            startTime = System.currentTimeMillis()
            log("Connexion etablie")
            sendBroadcast(Intent("com.chadrack.world.STATE").setPackage(packageName))
        } catch (e: Exception) {
            Log.e(TAG, "Erreur de demarrage", e)
            log("Erreur : " + e.message)
            stopVpn()
        }
    }

    private fun stopVpn() {
        try {
            controller?.stopLoop()
        } catch (e: Exception) {
            log("Arret du moteur : " + e.message)
        }
        controller = null
        try {
            tun?.close()
        } catch (e: Exception) {
        }
        tun = null
        if (isRunning) log("Deconnecte")
        isRunning = false
        startTime = 0L
        sendBroadcast(Intent("com.chadrack.world.STATE").setPackage(packageName))
        stopForeground(true)
        stopSelf()
    }

    override fun onDestroy() {
        stopVpn()
        super.onDestroy()
    }

    private fun buildNotification(name: String): Notification {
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
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, channelId)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        return builder
            .setContentTitle("Chadrack World")
            .setContentText("Connecte : " + name)
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentIntent(open)
            .setOngoing(true)
            .build()
    }
}
