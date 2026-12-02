package com.chadrack.world

import android.content.SharedPreferences
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

object UsageStore {

    private fun day(offset: Int): String {
        val c = Calendar.getInstance()
        c.add(Calendar.DAY_OF_YEAR, -offset)
        return SimpleDateFormat("yyyyMMdd", Locale.US).format(c.time)
    }

    fun add(prefs: SharedPreferences, rx: Long, tx: Long) {
        if (rx <= 0L && tx <= 0L) return
        val d = day(0)
        prefs.edit()
            .putLong("u_rx_" + d, prefs.getLong("u_rx_" + d, 0L) + rx)
            .putLong("u_tx_" + d, prefs.getLong("u_tx_" + d, 0L) + tx)
            .putLong("u_rx_total", prefs.getLong("u_rx_total", 0L) + rx)
            .putLong("u_tx_total", prefs.getLong("u_tx_total", 0L) + tx)
            .apply()
    }

    fun days(prefs: SharedPreferences, count: Int): Pair<Long, Long> {
        var rx = 0L
        var tx = 0L
        for (i in 0 until count) {
            rx += prefs.getLong("u_rx_" + day(i), 0L)
            tx += prefs.getLong("u_tx_" + day(i), 0L)
        }
        return Pair(rx, tx)
    }

    fun total(prefs: SharedPreferences): Pair<Long, Long> {
        return Pair(prefs.getLong("u_rx_total", 0L), prefs.getLong("u_tx_total", 0L))
    }

    fun reset(prefs: SharedPreferences) {
        val editor = prefs.edit()
        for (key in prefs.all.keys) {
            if (key.startsWith("u_")) editor.remove(key)
        }
        editor.apply()
    }
}
