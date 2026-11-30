package com.chadrack.world

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.firebase.firestore.FirebaseFirestore

class MainActivity : AppCompatActivity() {

    private val db = FirebaseFirestore.getInstance()
    private val servers = mutableListOf<Server>()
    private lateinit var adapter: ServerAdapter
    private lateinit var btnConnect: Button
    private lateinit var selectedText: TextView

    private var chosen: Server? = null
    private var adminPhone = "243832468552"
    private var devPhone = "243907488295"

    private val stateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            refreshButton()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        val list = findViewById<RecyclerView>(R.id.list)
        val status = findViewById<TextView>(R.id.status)
        val announcement = findViewById<TextView>(R.id.announcement)
        btnConnect = findViewById(R.id.btnConnect)
        selectedText = findViewById(R.id.selected)

        adapter = ServerAdapter(servers) { server ->
            chosen = server
            selectedText.text = "Serveur choisi : " + server.name
        }
        list.layoutManager = LinearLayoutManager(this)
        list.adapter = adapter

        btnConnect.setOnClickListener { onConnectClicked() }
        findViewById<Button>(R.id.btnAdmin).setOnClickListener { openWhatsApp(adminPhone) }
        findViewById<Button>(R.id.btnDev).setOnClickListener { openWhatsApp(devPhone) }

        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 7)
        }

        db.collection("configs")
            .whereEqualTo("active", true)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    status.text = "Erreur de chargement : " + error.message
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
                            order = doc.getLong("order") ?: 999L
                        )
                    )
                }
                servers.sortBy { it.order }
                adapter.notifyDataSetChanged()
                status.text = if (servers.isEmpty()) {
                    "Aucun serveur disponible pour le moment"
                } else {
                    servers.size.toString() + " serveur(s) disponible(s)"
                }
            }

        db.collection("settings").document("app")
            .addSnapshotListener { doc, _ ->
                if (doc == null || !doc.exists()) return@addSnapshotListener
                adminPhone = doc.getString("adminPhone") ?: adminPhone
                devPhone = doc.getString("devPhone") ?: devPhone
                val message = doc.getString("announcement") ?: ""
                if (message.isBlank()) {
                    announcement.visibility = View.GONE
                } else {
                    announcement.text = message
                    announcement.visibility = View.VISIBLE
                }
            }
    }

    override fun onStart() {
        super.onStart()
        val filter = IntentFilter("com.chadrack.world.STATE")
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(stateReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(stateReceiver, filter)
        }
        refreshButton()
    }

    override fun onStop() {
        unregisterReceiver(stateReceiver)
        super.onStop()
    }

    private fun refreshButton() {
        btnConnect.text = if (ChadrackVpnService.isRunning) "Deconnecter" else "Connecter"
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
            Toast.makeText(this, "Choisis d'abord un serveur", Toast.LENGTH_SHORT).show()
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
        val json = LinkParser.toXrayJson(server.config)
        if (json == null) {
            Toast.makeText(this, "Configuration non reconnue", Toast.LENGTH_LONG).show()
            return
        }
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
