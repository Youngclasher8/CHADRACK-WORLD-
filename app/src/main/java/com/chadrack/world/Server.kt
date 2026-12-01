package com.chadrack.world

data class Server(
    val id: String,
    val name: String,
    val country: String,
    val protocol: String,
    val config: String,
    val order: Long,
    val proxy: String = "",
    val payload: String = "",
    val category: String = "",
    val note: String = "",
    var ping: Long = 0L
)
