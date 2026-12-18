package com.kterminal.app

import android.content.Context

object WatchlistStore {
    private const val PREF_NAME = "kterminal_prefs"
    private const val KEY_PINS = "pinned_symbols"
    private const val KEY_INITIALIZED = "pins_initialized"
    private val DEFAULT_PINS = listOf("TSLA", "005930.KS", "KRW-BTC")

    fun getPinned(context: Context): List<String> {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        if (!prefs.getBoolean(KEY_INITIALIZED, false)) {
            prefs.edit()
                .putString(KEY_PINS, DEFAULT_PINS.joinToString(","))
                .putBoolean(KEY_INITIALIZED, true)
                .apply()
            return DEFAULT_PINS
        }
        val raw = prefs.getString(KEY_PINS, "") ?: ""
        return raw.split(",").map { it.trim() }.filter { it.isNotEmpty() }
    }

    fun isPinned(context: Context, symbol: String): Boolean {
        return getPinned(context).any { it.equals(symbol, ignoreCase = true) }
    }

    fun toggle(context: Context, symbol: String): Boolean {
        val current = getPinned(context).toMutableList()
        val idx = current.indexOfFirst { it.equals(symbol, ignoreCase = true) }
        val pinnedNow = if (idx >= 0) {
            current.removeAt(idx)
            false
        } else {
            current.add(symbol)
            true
        }
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_PINS, current.joinToString(","))
            .putBoolean(KEY_INITIALIZED, true)
            .apply()
        return pinnedNow
    }
}
