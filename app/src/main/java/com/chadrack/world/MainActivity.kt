package com.chadrack.world

import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.animation.ValueAnimator
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.net.TrafficStats
import android.net.Uri
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.Button
import android.widget.ImageView
import android.widget.PopupMenu
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.appcompat.widget.SwitchCompat
import com.google.firebase.firestore.FirebaseFirestore
import kotlin.concurrent.thread

class MainActivity : AppCompatActivity() {
    private val db = FirebaseFirestore.getInstance()
    private val servers = mutableListOf<Server>()
    private val nl = 10.toChar().toString()
    private var chosen: Server? = null
    private var adminPhone = "243832468552"
    private var devPhone = "243907488295"
    private var currentPage = 0
    private var lastRx = -1L
    private var lastTx = -1L
    private var baseRx = -1L
    private var baseTx = -1L
    private var shownState = -1
    private var lastLog = ""
    private var versionName = ""
    private var pulse: ObjectAnimator? = null
    private var gate: AlertDialog? = null
    private lateinit var prefs: SharedPreferences
    private lateinit var picker: ServerPicker
    private lateinit var btnConnect: View
    private lateinit var powerIcon: ImageView
    private lateinit var connectStatus: TextView
    private lateinit var timerText: TextView
    private lateinit var netInfo: TextView
    private lateinit var downText: TextView
    private lateinit var upText: TextView
    private lateinit var serverPill: TextView
    private lateinit var announcement: TextView
    private lateinit var emptyHint: TextView
    private lateinit var offlineBanner: TextView
    private lateinit var logText: TextView
    private lateinit var logScroll: ScrollView
    private lateinit var adminLabel: TextView
    private lateinit var devLabel: TextView
    private lateinit var pages: List<View>
    private lateinit var navItems: List<TextView>

    private val handler = Handler(Looper.getMainLooper())

    private val ticker = object : Runnable {
        override fun run() {
            updateTimer()
            updateSpeed()
            refreshUi()
            checkError()
            val text = ChadrackVpnService.logText()
            if (text != lastLog) {
                lastLog = text
                logText.text = text
                logScroll.post { logScroll.fullScroll(View.FOCUS_DOWN) }
            }
            val offline = NetInfo.networkType(this@MainActivity) == "Aucun"
            offlineBanner.visibility = if (offline) View.VISIBLE else View.GONE
            handler.postDelayed(this, 1000)
        }
    }

    private val stateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            shownState = -1
            refreshUi()
            when (ChadrackVpnService.state) {
                ChadrackVpnService.STATE_CONNECTED -> handler.postDelayed({ refreshIp(false) }, 2500L)
                ChadrackVpnService.STATE_OFF -> handler.postDelayed({ refreshIp(false) }, 600L)
                else -> {}
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val p = getSharedPreferences("chadrack", Context.MODE_PRIVATE)
        AppCompatDelegate.setDefaultNightMode(
            if (p.getBoolean("dark", true)) AppCompatDelegate.MODE_NIGHT_YES
            else AppCompatDelegate.MODE_NIGHT_NO
        )
        super.onCreate(savedInstanceState)
        prefs = p
        picker = ServerPicker(this, prefs)
        setContentView(R.layout.activity_main)

        btnConnect = findViewById(R.id.btnConnect)
        powerIcon = findViewById(R.id.powerIcon)
        connectStatus = findViewById(R.id.connectStatus)
        timerText = findViewById(R.id.timer)
        netInfo = findViewById(R.id.netInfo)
        downText = findViewById(R.id.downText)
        upText = findViewById(R.id.upText)
        serverPill = findViewById(R.id.serverPill)
        announcement = findViewById(R.id.announcement)
        emptyHint = findViewById(R.id.emptyHint)
        offlineBanner = findViewById(R.id.offlineBanner)
        logText = findViewById(R.id.logText)
        logScroll = findViewById(R.id.logScroll)
        adminLabel = findViewById(R.id.adminLabel)
        devLabel = findViewById(R.id.devLabel)

        pages = listOf(
            findViewById(R.id.pageMain),
            findViewById(R.id.pageLog),
            findViewById(R.id.pageContacts),
            findViewById(R.id.pageSettings)
        )
        navItems = listOf(
            findViewById(R.id.navMain),
            findViewById(R.id.navLog),
            findViewById(R.id.navContacts),
            findViewById(R.id.navSettings)
        )

        navItems.forEachIndexed { index, item ->
            item.setOnClickListener { showPage(index) }
        }
        showPage(savedInstanceState?.getInt("page") ?: 0)

        versionName = try {
            packageManager.getPackageInfo(packageName, 0).versionName ?: ""
        } catch (e: Exception) {
            ""
        }
        findViewById<TextView>(R.id.appVersion).text = "version $versionName"

        btnConnect.setOnClickListener { onConnectClicked() }
        serverPill.setOnClickListener { showServerDialog() }
        findViewById<View>(R.id.btnMenu).setOnClickListener { anchor -> showMenu(anchor) }

        findViewById<Button>(R.id.btnCopyLog).setOnClickListener {
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("journal", ChadrackVpnService.logText()))
            Toast.makeText(this, "Journal copie", Toast.LENGTH_SHORT).show()
        }

        findViewById<Button>(R.id.btnAdmin).setOnClickListener { openUrl("https://wa.me/$adminPhone") }
        findViewById<Button>(R.id.btnDev).setOnClickListener { openUrl("https://wa.me/$devPhone") }
        findViewById<Button>(R.id.btnReport).setOnClickListener { reportBug() }
        findViewById<Button>(R.id.btnAbout).setOnClickListener { showAbout() }
        findViewById<Button>(R.id.btnBattery).setOnClickListener {
            try {
                startActivity(Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            } catch (e: Exception) {
                Toast.makeText(this, "Reglage indisponible", Toast.LENGTH_SHORT).show()
            }
        }

        val switchDark = findViewById<SwitchCompat>(R.id.switchDark)
        switchDark.isChecked = prefs.getBoolean("dark", true)
        switchDark.setOnCheckedChangeListener { _, checked ->
            prefs.edit().putBoolean("dark", checked).apply()
            AppCompatDelegate.setDefaultNightMode(
                if (checked) AppCompatDelegate.MODE_NIGHT_YES else AppCompatDelegate.MODE_NIGHT_NO
            )
        }

        val switchAuto = findViewById<SwitchCompat>(R.id.switchAuto)
        switchAuto.isChecked = prefs.getBoolean("autoReconnect", true)
        switchAuto.setOnCheckedChangeListener { _, checked ->
            prefs.edit().putBoolean("autoReconnect", checked).apply()
        }

        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 7)
        }

        db.collection("configs")
            .whereEqualTo("active", true)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    emptyHint.text = "Impossible de charger les serveurs"
                    emptyHint.visibility = View.VISIBLE
                    return@addSnapshotListener
                }
                servers.clear()
                snapshot?.documents?.forEach { doc ->
                    servers.add(
                        Server(
                            id = doc.id,
                            name = doc.getString("name") ?: "Serveur",
                            country = doc.getString("country") ?: "",
                            protocol = doc.getString("protocol") ?: "",
                            config = doc.getString("config") ?: "",
                            order = doc.getLong("order") ?: doc.getDouble("order")?.toLong() ?: 999L,
                            proxy = doc.getString("proxy") ?: "",
                            payload = doc.getString("payload") ?: "",
                            category = doc.getString("category") ?: "",
                            note = doc.getString("note") ?: "",
                            ping = picker.pings[doc.id] ?: 0L
                        )
                    )
                }
                servers.sortBy { it.order }
                val wantedId = chosen?.id ?: prefs.getString("chosenId", null)
                chosen = servers.find { it.id == wantedId }
                emptyHint.text = "Aucun serveur disponible pour le moment"
                emptyHint.visibility = if (servers.isEmpty()) View.VISIBLE else View.GONE
                updatePill()
            }

        db.collection("settings").document("app")
            .addSnapshotListener { doc, _ ->
                if (doc == null || !doc.exists()) return@addSnapshotListener
                adminPhone = doc.getString("adminPhone") ?: adminPhone
                devPhone = doc.getString("devPhone") ?: devPhone
                adminLabel.text = (doc.getString("adminName") ?: "Chadrack") + " (Admin) +$adminPhone"
                devLabel.text = (doc.getString("devName") ?: "Salomon") + " (Developpeur) +$devPhone"
                val message = doc.getString("announcement") ?: ""
                if (message.isBlank()) {
                    announcement.visibility = View.GONE
                } else {
                    announcement.text = message
                    announcement.visibility = View.VISIBLE
                }
                applyGate(
                    doc.getBoolean("maintenance") ?: false,
                    doc.getString("maintenanceMessage") ?: "Maintenance en cours. Reviens dans quelques instants.",
                    doc.getLong("minVersion") ?: doc.getDouble("minVersion")?.toLong() ?: 0L,
                    doc.getString("updateUrl") ?: ""
                )
            }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("page", currentPage)
    }

    override fun onStart() {
        super.onStart()
        val filter = IntentFilter("com.chadrack.world.STATE")
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(stateReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(stateReceiver, filter)
        }
        shownState = -1
        refreshUi()
        refreshIp(false)
        handler.post(ticker)
    }

    override fun onStop() {
        handler.removeCallbacks(ticker)
        unregisterReceiver(stateReceiver)
        super.onStop()
    }

    override fun onDestroy() {
        gate?.dismiss()
        pulse?.cancel()
        super.onDestroy()
    }

    private fun showPage(index: Int) {
        currentPage = index
        pages.forEachIndexed { i, v ->
            v.visibility = if (i == index) View.VISIBLE else View.GONE
        }
        navItems.forEachIndexed { i, v ->
            v.setTextColor(getColor(if (i == index) R.color.accent else R.color.muted))
        }
    }

    private fun applyGate(maintenance: Boolean, message: String, minVersion: Long, updateUrl: String) {
        gate?.dismiss()
        gate = null
        if (isFinishing) return
        if (minVersion > versionCode()) {
            gate = AlertDialog.Builder(this)
                .setTitle("Mise a jour requise")
                .setMessage("Une nouvelle version de Chadrack World est necessaire pour continuer.")
                .setCancelable(false)
                .setPositiveButton("Mettre a jour") { _, _ ->
                    if (updateUrl.isNotBlank()) openUrl(updateUrl)
                    finishAffinity()
                }
                .show()
        } else if (maintenance) {
            gate = AlertDialog.Builder(this)
                .setTitle("Maintenance")
                .setMessage(message)
                .setCancelable(false)
                .setPositiveButton("Quitter") { _, _ -> finishAffinity() }
                .show()
        }
    }

    @Suppress("DEPRECATION")
    private fun versionCode(): Long {
        return try {
            val info = packageManager.getPackageInfo(packageName, 0)
            if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
        } catch (e: Exception) {
            0L
        }
    }

    private fun showMenu(anchor: View) {
        val popup = PopupMenu(this, anchor)
        popup.menu.add(0, 1, 0, "Test de ping")
        popup.menu.add(0, 2, 1, "HTTP ping")
        popup.menu.add(0, 3, 2, "Meilleur serveur")
        popup.menu.add(0, 4, 3, "Mon adresse IP")
        popup.menu.add(0, 5, 4, "Share connect")
        popup.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                1 -> runPingTest(false)
                2 -> runHttpPing()
                3 -> runPingTest(true)
                4 -> refreshIp(true)
                5 -> shareApp()
                else -> {}
            }
            true
        }
        popup.show()
    }

    private fun flagFor(code: String): String {
        val c = code.trim().uppercase()
        if (c.length != 2 || !c.all { it in 'A'..'Z' }) return ""
        val first = Character.toChars(0x1F1E6 + (c[0] - 'A'))
        val second = Character.toChars(0x1F1E6 + (c[1] - 'A'))
        return String(first) + String(second)
    }

    private fun updatePill() {
        val s = chosen
        serverPill.text = if (s == null) {
            " Choisir un serveur ▾"
        } else {
            val pingText = if (s.ping > 0L) " (${s.ping} ms)" else ""
            "${flagFor(s.country)} ${s.name}$pingText ▾"
        }
    }

    private fun selectServer(server: Server) {
        val previous = chosen
        chosen = server
        prefs.edit().putString("chosenId", server.id).apply()
        updatePill()
        if (ChadrackVpnService.isActive && previous?.id != server.id) {
            Toast.makeText(this, "Deconnecte puis reconnecte pour utiliser ce serveur", Toast.LENGTH_LONG).show()
        }
    }

    private fun showServerDialog() {
        if (servers.isEmpty()) {
            Toast.makeText(this, "Aucun serveur disponible pour le moment", Toast.LENGTH_SHORT).show()
            return
        }
        picker.show(servers, chosen?.id,
            onPick = { server -> selectServer(server) },
            onPingDone = { updatePill() }
        )
    }

    private fun runPingTest(selectBest: Boolean) {
        if (servers.isEmpty()) {
            Toast.makeText(this, "Aucun serveur a tester", Toast.LENGTH_SHORT).show()
            return
        }
        if (ChadrackVpnService.isActive) {
            Toast.makeText(this, "Deconnecte le VPN pour mesurer la vraie vitesse", Toast.LENGTH_LONG).show()
            return
        }
        Toast.makeText(this, "Test en cours...", Toast.LENGTH_SHORT).show()
        picker.pingAll(servers) {
            val online = servers.count { it.ping > 0L }
            ChadrackVpnService.log("Test de ping : $online en ligne sur ${servers.size}")
            Toast.makeText(this, "$online serveur(s) en ligne sur ${servers.size}", Toast.LENGTH_LONG).show()
            if (selectBest) {
                val best = picker.best(servers)
                if (best == null) {
                    Toast.makeText(this, "Aucun serveur ne repond", Toast.LENGTH_LONG).show()
                } else {
                    selectServer(best)
                }
            }
            updatePill()
        }
    }

    private fun runHttpPing() {
        val viaVpn = ChadrackVpnService.isRunning
        Toast.makeText(this, "HTTP ping en cours...", Toast.LENGTH_SHORT).show()
        thread {
            val ms = PingTester.httpPing(viaVpn)
            runOnUiThread {
                val mode = if (viaVpn) " (via VPN)" else " (sans VPN)"
                val text = if (ms > 0L) "HTTP ping : $ms ms$mode" else "HTTP ping : pas de reponse$mode"
                ChadrackVpnService.log(text)
                Toast.makeText(this, text, Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun refreshIp(showToast: Boolean) {
        val viaVpn = ChadrackVpnService.isRunning
        val net = NetInfo.networkType(this)
        netInfo.text = "Reseau : $net | IP : ..."
        thread {
            val ip = NetInfo.publicIp(viaVpn)
            runOnUiThread {
                netInfo.text = "Reseau : $net | IP : $ip"
                if (showToast) {
                    Toast.makeText(this, "IP : $ip", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun shareApp() {
        val text = "Chadrack World : application VPN. Contacte l'administrateur sur WhatsApp : https://wa.me/$adminPhone"
        val send = Intent(Intent.ACTION_SEND)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_TEXT, text)
        startActivity(Intent.createChooser(send, "Partager Chadrack World"))
    }

    private fun reportBug() {
        val tail = ChadrackVpnService.logText().split(nl).takeLast(15).joinToString(nl)
        val message = "Probleme Chadrack World v$versionName$nl" +
                "Android ${Build.VERSION.RELEASE} - ${Build.MODEL}$nl" +
                "Serveur : ${chosen?.name ?: "-"}$nl$nl" +
                "Journal :$nl$tail"
        openUrl("https://wa.me/$devPhone?text=${Uri.encode(message)}")
    }

    private fun showAbout() {
        AlertDialog.Builder(this)
            .setTitle("About us")
            .setMessage(
                "Chadrack World, version $versionName$nl$nl" +
                        "Une application VPN simple et rapide.$nl$nl" +
                        "Admin : +$adminPhone$nl" +
                        "Developpeur : +$devPhone"
            )
            .setPositiveButton("OK", null)
            .show()
    }

    private fun openUrl(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (e: Exception) {
            Toast.makeText(this, "Impossible d'ouvrir le lien", Toast.LENGTH_SHORT).show()
        }
    }

    private fun updateTimer() {
        if (ChadrackVpnService.isRunning && ChadrackVpnService.startTime > 0) {
            val s = (System.currentTimeMillis() - ChadrackVpnService.startTime) / 1000
            timerText.text = String.format("%02d:%02d:%02d", s / 3600, (s % 3600) / 60, s % 60)
        } else {
            timerText.text = "00:00:00"
        }
    }

    private fun formatBytes(bytes: Long): String {
        val v = maxOf(0L, bytes).toDouble()
        return when {
            v >= 1073741824.0 -> String.format("%.2f Go", v / 1073741824.0)
            v >= 1048576.0 -> String.format("%.1f Mo", v / 1048576.0)
            else -> String.format("%.0f Ko", v / 1024.0)
        }
    }

    private fun updateSpeed() {
        val uid = android.os.Process.myUid()
        val rx = TrafficStats.getUidRxBytes(uid)
        val tx = TrafficStats.getUidTxBytes(uid)

        downText.text = formatBytes(rx)
                upText.text = formatBytes(tx)
    }
    private fun onConnectClicked() {
    if (ChadrackVpnService.isActive) {
        val intent = Intent(this, ChadrackVpnService::class.java)
        intent.action = ChadrackVpnService.ACTION_STOP
        startService(intent)
        return
    }

    val server = chosen
    if (server == null) {
        Toast.makeText(this, "Choisis d'abord un serveur", Toast.LENGTH_SHORT).show()
        return
    }

    val prepareIntent = VpnService.prepare(this)
    if (prepareIntent != null) {
        startActivityForResult(prepareIntent, 100)
        return
    }
    startVpn(server)
}

private fun startVpn(server: Server) {
    val intent = Intent(this, ChadrackVpnService::class.java).apply {
        action = ChadrackVpnService.ACTION_START
        putExtra(ChadrackVpnService.EXTRA_CONFIG, server.config)
        putExtra(ChadrackVpnService.EXTRA_NAME, server.name)
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        startForegroundService(intent)
    } else {
        startService(intent)
    }
}

private fun refreshUi() {
    val state = ChadrackVpnService.state
    if (shownState == state) return
    shownState = state
    
    when (state) {
        ChadrackVpnService.STATE_OFF -> {
            connectStatus.text = "Deconnecte"
            connectStatus.setTextColor(getColor(R.color.muted))
            powerIcon.setColorFilter(getColor(R.color.muted))
            stopPulse()
        }
        ChadrackVpnService.STATE_CONNECTING -> {
            connectStatus.text = "Connexion..."
            connectStatus.setTextColor(getColor(R.color.warn))
            powerIcon.setColorFilter(getColor(R.color.warn))
            startPulse()
        }
        ChadrackVpnService.STATE_CONNECTED -> {
            connectStatus.text = "Connecte"
            connectStatus.setTextColor(getColor(R.color.ok))
            powerIcon.setColorFilter(getColor(R.color.ok))
            stopPulse()
        }
        ChadrackVpnService.STATE_RECONNECTING -> {
            connectStatus.text = "Reconnexion..."
            connectStatus.setTextColor(getColor(R.color.warn))
            powerIcon.setColorFilter(getColor(R.color.warn))
            startPulse()
        }
    }
}

private fun checkError() {
    val error = ChadrackVpnService.lastError
    if (error.isNotEmpty() && shownState == ChadrackVpnService.STATE_OFF) {
        Toast.makeText(this, error, Toast.LENGTH_SHORT).show()
        ChadrackVpnService.lastError = ""
    }
}

private fun startPulse() {
    if (pulse != null) return
    pulse = ObjectAnimator.ofPropertyValuesHolder(
        btnConnect,
        PropertyValuesHolder.ofFloat(View.SCALE_X, 1f, 1.08f, 1f),
        PropertyValuesHolder.ofFloat(View.SCALE_Y, 1f, 1.08f, 1f)
    ).apply {
        duration = 1000
        repeatCount = ValueAnimator.INFINITE
        start()
    }
}

private fun stopPulse() {
    pulse?.cancel()
    pulse = null
    btnConnect.scaleX = 1f
    btnConnect.scaleY = 1f
}
}
