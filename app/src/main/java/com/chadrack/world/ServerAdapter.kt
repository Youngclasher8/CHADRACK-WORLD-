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

    class Holder(view: View) : RecyclerView.ViewHolder(view) {
        val name: TextView = view.findViewById(R.id.serverName)
        val info: TextView = view.findViewById(R.id.serverInfo)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_server, parent, false)
        return Holder(view)
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val server = items[position]
        holder.name.text = server.name
        holder.info.text = server.country + "  -  " + server.protocol.uppercase()
        holder.itemView.setOnClickListener { onClick(server) }
    }

    override fun getItemCount() = items.size
}
