package com.chadrack.world

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

class ServerAdapter(
    private val items: List<Server>,
    private val onClick: (Server) -> Unit
) : RecyclerView.Adapter<ServerAdapter.Holder>() {

    var selectedId: String? = null

    class Holder(view: View) : RecyclerView.ViewHolder(view) {
        val flag: TextView = view.findViewById(R.id.serverFlag)
        val name: TextView = view.findViewById(R.id.serverName)
        val info: TextView = view.findViewById(R.id.serverInfo)
        val check: TextView = view.findViewById(R.id.serverCheck)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_server, parent, false)
        return Holder(view)
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val server = items[position]
        holder.flag.text = flagFor(server.country)
        holder.name.text = server.name
        holder.info.text = server.protocol.uppercase()
        holder.check.visibility =
            if (server.id == selectedId) View.VISIBLE else View.INVISIBLE
        holder.itemView.setOnClickListener {
            selectedId = server.id
            notifyDataSetChanged()
            onClick(server)
        }
    }

    override fun getItemCount() = items.size

    private fun flagFor(code: String): String {
        val c = code.trim().uppercase()
        if (c.length != 2 || !c.all { it in 'A'..'Z' }) return "🌐"
        val first = Character.toChars(0x1F1E6 + (c[0] - 'A'))
        val second = Character.toChars(0x1F1E6 + (c[1] - 'A'))
        return String(first) + String(second)
    }
}
