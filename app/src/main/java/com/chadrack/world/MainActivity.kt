package com.chadrack.world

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
    private val pings = HashMap<String, Long>()
    private var chosen: Server? = null
    private var adminPhone = "243832468552"
    private var devPhone = "243907488295"
    private var testing = false
    private var connecting = false
    private var currentPage = 0
    private var lastRx = -1L
    private var lastTx = -1L
    private var versionName = ""

    private lateinit var prefs: SharedPreferences
    private lateinit var btnConnect: View
    private lateinit var powerIcon: ImageView
    private lateinit var connectStatus: TextView
    private lateinit var timerText: TextView
    private lateinit var netInfo: TextView
    private lateinit var downText: TextView
    private lateinit var upText: TextView
    private lateinit var serverPill: TextView
    private lateinit var announcement: TextView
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
            logText.text = ChadrackVpnService.logText()
            logScroll.post { logScroll.fullScroll(View.FOCUS_DOWN) }
            handler.postDelayed(this, 1000)
        }
    }

    private val stateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            connecting = false
            refreshUi()
            val delay = if (ChadrackVpnService.isRunning) 2500L else 500L
            handler.postDelayed({ refreshIp(false) }, delay)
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
        logText = findViewById(R.id.logText)
        logScroll = findViewById(R.id.logScroll)
        adminLabel = findViewById(R.id.adminLabel)
        devLabel = findViewById(R.id.devLabel)

        pages = listOf<View>(
            findViewById(R.id.pageMain),
            findViewById(R.id.pageLog),
            findViewById(R.id.pageContacts),
            findViewById(R.id.pageSettings)
        )
        navItems = listOf<TextView>(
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
        findViewById<TextView>(R.id.appVersion).text = "version " + versionName

        btnConnect.setOnClickListener { onConnectClicked() }
        serverPill.setOnClickListener { showServerDialog() }
        findViewById<View>(R.id.btnMenu).setOnClickListener { anchor -> showMenu(anchor) }

        findViewById<Button>(R.id.btnCopyLog).setOnClickListener {
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("journal", ChadrackVpnService.logText()))
            Toast.makeText(this, "Journal copie", Toast.LENGTH_SHORT).show()
        }
        findViewById<Button>(R.id.btnAdmin).setOnClickListener { openWhatsApp(adminPhone) }
        findViewById<Button>(R.id.btnDev).setOnClickListener { openWhatsApp(devPhone) }

        val switchDark = findViewById<SwitchCompat>(R.id.switchDark)
        switchDark.isChecked = prefs.getBoolean("dark", true)
        switchDark.setOnCheckedChangeListener { _, checked ->
            prefs.edit().putBoolean("dark", checked).apply()
            AppCompatDelegate.setDefaultNightMode(
                if (checked) AppCompatDelegate.MODE_NIGHT_YES
                else AppCompatDelegate.MODE_NIGHT_NO
            )
        }
        findViewById<Button>(R.id.btnAbout).setOnClickListener { showAbout() }

        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 7)
        }

        db.collection("configs")
            .whereEqualTo("active", true)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    Toast.makeText(this, "Erreur de chargement : " + error.message, Toast.LENGTH_LONG).show()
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
                            ping = pings[doc.id] ?: 0L
                        )
                    )
                }
                servers.sortBy { it.order }
                val wantedId = chosen?.id ?: prefs.getString("chosenId", null)
                chosen = servers.find { it.id == wantedId }
                updatePill()
            }

        db.collection("settings").document("app")
            .addSnapshotListener { doc, _ ->
                if (doc == null || !doc.exists()) return@addSnapshotListener
                adminPhone = doc.getString("adminPhone") ?: adminPhone
                devPhone = doc.getString("devPhone") ?: devPhone
                adminLabel.text = (doc.getString("adminName") ?: "Chadrack") + " (Admin)  +" + adminPhone
                devLabel.text = (doc.getString("devName") ?: "Salomon") + " (Developpeur)  +" + devPhone
                val message = doc.getString("announcement") ?: ""
                if (message.isBlank()) {
                    announcement.visibility = View.GONE
                } else {
                    announcement.text = message
                    announcement.visibility = View.VISIBLE
                }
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
        refreshUi()
        refreshIp(false)
        handler.post(ticker)
    }

    override fun onStop() {
        handler.removeCallbacks(ticker)
        unregisterReceiver(stateReceiver)
        super.onStop()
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
        if (c.length != 2 || !c.all { it in 'A'..'Z' }) return "🌐"
        val first = Character.toChars(0x1F1E6 + (c[0] - 'A'))
        val second = Character.toChars(0x1F1E6 + (c[1] - 'A'))
        return String(first) + String(second)
    }

    private fun pingSuffix(server: Server): String {
        return when {
            server.ping > 0L -> "  -  " + server.ping + " ms"
            server.ping < 0L -> "  -  hors ligne"
            else -> ""
        }
    }

    private fun updatePill() {
        val s = chosen
        serverPill.text = if (s == null) {
            "🌐  Choisir un serveur  ▾"
        } else {
            flagFor(s.country) + "  " + s.name + pingSuffix(s) + "  ▾"
        }
    }

    private fun selectServer(server: Server) {
        chosen = server
        prefs.edit().putString("chosenId", server.id).apply()
        updatePill()
    }

    private fun showServerDialog() {
        if (servers.isEmpty()) {
            Toast.makeText(this, "Aucun serveur disponible pour le moment", Toast.LENGTH_SHORT).show()
            return
        }
        val labels = servers.map { flagFor(it.country) + "  " + it.name + pingSuffix(it) }.toTypedArray()
        val checked = servers.indexOfFirst { it.id == chosen?.id }
        AlertDialog.Builder(this)
            .setTitle("Choix serveur")
            .setSingleChoiceItems(labels, checked) { dialog, which ->
                selectServer(servers[which])
                dialog.dismiss()
            }
            .setNegativeButton("Annuler", null)
            .show()
    }

    private fun runPingTest(selectBest: Boolean) {
        if (testing) return
        if (servers.isEmpty()) {
            Toast.makeText(this, "Aucun serveur a tester", Toast.LENGTH_SHORT).show()
            return
        }
        if (ChadrackVpnService.isRunning) {
            Toast.makeText(this, "Deconnecte le VPN pour mesurer la vraie vitesse", Toast.LENGTH_LONG).show()
            return
        }
        testing = true
        Toast.makeText(this, "Test en cours...", Toast.LENGTH_SHORT).show()
        val snapshot = servers.toList()
        thread {
            val results = snapshot.map { Pair(it.id, PingTester.measure(it)) }
            runOnUiThread {
                results.forEach { (id, ms) ->
                    pings[id] = ms
                    servers.find { it.id == id }?.ping = ms
                }
                val best = servers.filter { it.ping > 0L }.minByOrNull { it.ping }
                servers.sortWith(
                    compareBy<Server>(
                        { if (it.ping > 0L) 0 else 1 },
                        { if (it.ping > 0L) it.ping else Long.MAX_VALUE }
                    )
                )
                testing = false
                val online = servers.count { it.ping > 0L }
                ChadrackVpnService.log("Test de ping : " + online + " en ligne sur " + servers.size)
                Toast.makeText(
                    this,
                    online.toString() + " serveur(s) en ligne sur " + servers.size,
                    Toast.LENGTH_LONG
                ).show()
                if (selectBest) {
                    if (best == null) {
                        Toast.makeText(this, "Aucun serveur ne repond", Toast.LENGTH_LONG).show()
                    } else {
                        selectServer(best)
                    }
                }
                updatePill()
            }
        }
    }

    private fun runHttpPing() {
        val viaVpn = ChadrackVpnService.isRunning
        Toast.makeText(this, "HTTP ping en cours...", Toast.LENGTH_SHORT).show()
        thread {
            val ms = PingTester.httpPing(viaVpn)
            runOnUiThread {
                val mode = if (viaVpn) " (via VPN)" else " (sans VPN)"
                val text = if (ms > 0L) "HTTP ping : " + ms + " ms" + mode else "HTTP ping : pas de reponse" + mode
                ChadrackVpnService.log(text)
                Toast.makeText(this, text, Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun refreshIp(showToast: Boolean) {
        val viaVpn = ChadrackVpnService.isRunning
        val net = NetInfo.networkType(this)
        netInfo.text = "Reseau : " + net + "  |  IP : ..."
        thread {
            val ip = NetInfo.publicIp(viaVpn)
            runOnUiThread {
                netInfo.text = "Reseau : " + net + "  |  IP : " + ip
                if (showToast) {
                    Toast.makeText(this, "IP : " + ip, Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun shareApp() {
        val text = "Chadrack World : application VPN. Contacte l'administrateur sur WhatsApp : https://wa.me/" + adminPhone
        val send = Intent(Intent.ACTION_SEND)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_TEXT, text)
        startActivity(Intent.createChooser(send, "Partager Chadrack World"))
    }

    private fun showAbout() {
        AlertDialog.Builder(this)
            .setTitle("About us")
            .setMessage("Chadrack World, version " + versionName + "\n\nUne application VPN simple et rapide.\n\nAdmin : +" + adminPhone + "\nDeveloppeur : +" + devPhone)
            .setPositiveButton("OK", null)
            .show()
    }

    private fun updateTimer() {
        if (ChadrackVpnService.isRunning && ChadrackVpnService.startTime > 0) {
            val s = (System.currentTimeMillis() - ChadrackVpnService.startTime) / 1000
            timerText.text = String.format("%02d:%02d:%02d", s / 3600, (s % 3600) / 60, s % 60)
        } else {
            timerText.text = "00:00:00"
        }
    }

    private fun updateSpeed() {
        val uid = android.os.Process.myUid()
        val rx = TrafficStats.getUidRxBytes(uid)
        val tx = TrafficStats.getUidTxBytes(uid)
        if (ChadrackVpnService.isRunning && lastRx >= 0L && lastTx >= 0L && rx >= 0L && tx >= 0L) {
            downText.text = NetInfo.formatSpeed(maxOf(0L, rx - lastRx))
            upText.text = NetInfo.formatSpeed(maxOf(0L, tx - lastTx))
        } else {
            downText.text = "-"
            upText.text = "-"
        }
        lastRx = rx
        lastTx = tx
    }

    private fun refreshUi() {
        val on = ChadrackVpnService.isRunning
        btnConnect.setBackgroundResource(if (on) R.drawable.bg_connect_on else R.drawable.bg_connect)
        powerIcon.setColorFilter(getColor(if (on) R.color.ok else R.color.accent))
        connectStatus.text = when {
            on -> "Connecte"
            connecting -> "Connexion..."
            else -> "Deconnecte"
        }
        connectStatus.setTextColor(getColor(if (on) R.color.ok else R.color.muted))
    }

    private fun onConnectClicked() {
        if (ChadrackVpnService.isRunning) {
            startService(
                Intent(this, ChadrackVpnService::class.java)
                    .setAction(ChadrackVpnService.ACTION_STOP)
            )
            return
        }
        if (chosen == null) {
            showServerDialog()
            return
        }
        val prepare = VpnService.prepare(this)
        if (prepare != null) {
            startActivityForResult(prepare, 100)
        } else {
            launchVpn()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 100 && resultCode == Activity.RESULT_OK) {
            launchVpn()
        }
    }

    private fun launchVpn() {
        val server = chosen ?: return
        val json = LinkParser.toXrayJson(server.config, server.proxy, server.payload)
        if (json == null) {
            ChadrackVpnService.log("Configuration non reconnue pour " + server.name)
            Toast.makeText(this, "Configuration non reconnue", Toast.LENGTH_LONG).show()
            return
        }
        if (server.proxy.isNotBlank()) {
            ChadrackVpnService.log("Mode proxy : " + server.proxy + " avec payload")
        }
        connecting = true
        refreshUi()
        val intent = Intent(this, ChadrackVpnService::class.java)
            .setAction(ChadrackVpnService.ACTION_START)
            .putExtra(ChadrackVpnService.EXTRA_CONFIG, json)
            .putExtra(ChadrackVpnService.EXTRA_NAME, server.name)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent)
        } else {
            startService(intent)
        }
    }

    private fun openWhatsApp(phone: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/" + phone)))
        } catch (e: Exception) {
            Toast.makeText(this, "WhatsApp introuvable", Toast.LENGTH_SHORT).show()
        }
    }
}
