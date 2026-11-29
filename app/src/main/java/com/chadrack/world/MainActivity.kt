package com.chadrack.world

import android.content.Intent
import android.net.Uri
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

    private var adminPhone = "243832468552"
    private var devPhone = "243907488295"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        val list = findViewById<RecyclerView>(R.id.list)
        val status = findViewById<TextView>(R.id.status)
        val announcement = findViewById<TextView>(R.id.announcement)

        adapter = ServerAdapter(servers) { server ->
            Toast.makeText(
                this,
                "Connexion a " + server.name + " bientot disponible",
                Toast.LENGTH_SHORT
            ).show()
        }
        list.layoutManager = LinearLayoutManager(this)
        list.adapter = adapter

        findViewById<Button>(R.id.btnAdmin).setOnClickListener { openWhatsApp(adminPhone) }
        findViewById<Button>(R.id.btnDev).setOnClickListener { openWhatsApp(devPhone) }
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

    private fun openWhatsApp(phone: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/" + phone)))
        } catch (e: Exception) {
            Toast.makeText(this, "WhatsApp introuvable", Toast.LENGTH_SHORT).show()
        }
    }
}
