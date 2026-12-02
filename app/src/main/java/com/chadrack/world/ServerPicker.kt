package com.chadrack.world

import android.content.SharedPreferences
import android.text.Editable
import android.text.TextWatcher
import android.widget.EditText
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import kotlin.concurrent.thread

class ServerPicker(
    private val activity: AppCompatActivity,
    private val prefs: SharedPreferences
) {

    val pings = HashMap<String, Long>()
    private var testing = false

    fun favorites(): Set<String> {
        return prefs.getStringSet("favorites", emptySet()) ?: emptySet()
    }

    fun toggleFavorite(id: String) {
        val set = HashSet<String>(favorites())
        if (!set.add(id)) set.remove(id)
        prefs.edit().putStringSet("favorites", set).apply()
    }

    fun best(servers: List<Server>): Server? {
        return servers.filter { it.ping > 0L }.minByOrNull { it.ping }
    }

    fun pingAll(servers: MutableList<Server>, done: () -> Unit) {
        if (testing || servers.isEmpty()) return
        testing = true
        val snapshot = servers.toList()
        thread {
            val pool = Executors.newFixedThreadPool(6)
            val futures = snapshot.map { s ->
                pool.submit(Callable { Pair(s.id, PingTester.measure(s)) })
            }
            val results = futures.map { it.get() }
            pool.shutdown()
            activity.runOnUiThread {
                results.forEach { (id, ms) ->
                    pings[id] = ms
                    servers.find { it.id == id }?.ping = ms
                }
                testing = false
                done()
            }
        }
    }

    fun show(
        servers: MutableList<Server>,
        selectedId: String?,
        onPick: (Server) -> Unit,
        onPingDone: () -> Unit
    ) {
        val dialog = BottomSheetDialog(activity)
        val view = activity.layoutInflater.inflate(R.layout.dialog_servers, null)
        val list = view.findViewById<RecyclerView>(R.id.serverList)
        val search = view.findViewById<EditText>(R.id.serverSearch)

        lateinit var adapter: ServerAdapter
        adapter = ServerAdapter(
            onPick = { server ->
                dialog.dismiss()
                onPick(server)
            },
            onFavorite = { server ->
                toggleFavorite(server.id)
                adapter.favorites = favorites()
                adapter.submit(servers, search.text.toString())
            }
        )
        adapter.selectedId = selectedId
        adapter.favorites = favorites()
        list.layoutManager = LinearLayoutManager(activity)
        list.adapter = adapter
        adapter.submit(servers, "")

        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                adapter.submit(servers, s?.toString() ?: "")
            }
        })

        dialog.setContentView(view)
        dialog.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        dialog.show()

        if (!ChadrackVpnService.isActive) {
            pingAll(servers) {
                adapter.submit(servers, search.text.toString())
                onPingDone()
            }
        }
    }
}
