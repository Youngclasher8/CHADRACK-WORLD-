package com.chadrack.world

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

class ServerAdapter(
    private val onPick: (Server) -> Unit,
    private val onFavorite: (Server) -> Unit
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    private val rows = ArrayList<Any>()
    var selectedId: String? = null
    var favorites: Set<String> = emptySet()

    class HeaderHolder(view: View) : RecyclerView.ViewHolder(view) {
        val title: TextView = view.findViewById(R.id.headerTitle)
    }

    class ServerHolder(view: View) : RecyclerView.ViewHolder(view) {
        val flag: TextView = view.findViewById(R.id.serverFlag)
        val name: TextView = view.findViewById(R.id.serverName)
        val info: TextView = view.findViewById(R.id.serverInfo)
        val star: TextView = view.findViewById(R.id.serverStar)
        val check: TextView = view.findViewById(R.id.serverCheck)
    }

    fun submit(servers: List<Server>, query: String) {
        rows.clear()
        val q = query.trim().lowercase()
        val list = servers.filter {
            q.isEmpty() || it.name.lowercase().contains(q) || it.category.lowercase().contains(q)
        }
        val favs = list.filter { favorites.contains(it.id) }
        if (favs.isNotEmpty()) {
            rows.add("Favoris")
            rows.addAll(favs)
        }
        val others = list.filter { !favorites.contains(it.id) }
        val groups = others.groupBy { if (it.category.isBlank()) "Serveurs" else it.category }
        for ((title, items) in groups) {
            rows.add(title)
            rows.addAll(items)
        }
        notifyDataSetChanged()
    }

    override fun getItemViewType(position: Int): Int {
        return if (rows[position] is String) 0 else 1
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return if (viewType == 0) {
            HeaderHolder(inflater.inflate(R.layout.item_header, parent, false))
        } else {
            ServerHolder(inflater.inflate(R.layout.item_server, parent, false))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val row = rows[position]
        if (holder is HeaderHolder && row is String) {
            holder.title.text = row.uppercase()
        } else if (holder is ServerHolder && row is Server) {
            val ctx = holder.itemView.context
            holder.flag.text = flagFor(row.country)
            holder.name.text = row.name
            val tags = ArrayList<String>()
            tags.add(row.protocol.uppercase())
            if (row.proxy.isNotBlank()) tags.add("PROXY")
            if (row.note.isNotBlank()) tags.add(row.note)
            val pingText = when {
                row.ping > 0L -> "  |  " + row.ping + " ms"
                row.ping < 0L -> "  |  hors ligne"
                else -> ""
            }
            holder.info.text = tags.joinToString(" - ") + pingText
            val color = when {
                row.ping < 0L -> R.color.bad
                row.ping == 0L -> R.color.muted
                row.ping < 150L -> R.color.ok
                row.ping < 400L -> R.color.warn
                else -> R.color.bad
            }
            holder.info.setTextColor(ctx.getColor(color))
            holder.star.text = if (favorites.contains(row.id)) "★" else "☆"
            holder.check.visibility = if (row.id == selectedId) View.VISIBLE else View.INVISIBLE
            holder.star.setOnClickListener { onFavorite(row) }
            holder.itemView.setOnClickListener { onPick(row) }
        }
    }

    override fun getItemCount(): Int = rows.size

    private fun flagFor(code: String): String {
        val c = code.trim().uppercase()
        if (c.length != 2 || !c.all { it in 'A'..'Z' }) return "🌐"
        val first = Character.toChars(0x1F1E6 + (c[0] - 'A'))
        val second = Character.toChars(0x1F1E6 + (c[1] - 'A'))
        return String(first) + String(second)
    }
}
