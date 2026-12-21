package com.kterminal.app

import android.content.Context
import org.json.JSONObject
import java.util.Locale

/**
 * v1.3.0 수동 포지션 로컬 저장소.
 * SharedPreferences("kterm_positions")에 대문자 티커 키로 JSON 저장.
 * 기본값은 완전 빈 상태이며 외부 전송은 없다.
 */
data class Position(
    val avgPrice: Double,
    val qty: Double?,
    val targetPrice: Double?,
    val stopPrice: Double?,
    val updatedAt: Long
)

object PositionStore {
    private const val PREFS = "kterm_positions"

    fun normalizeTicker(raw: String): String = raw.trim().uppercase(Locale.US)

    fun get(context: Context, symbol: String): Position? {
        val key = normalizeTicker(symbol)
        if (key.isEmpty()) return null
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(key, null) ?: return null
        return try {
            val o = JSONObject(raw)
            val avg = o.optDouble("avgPrice", Double.NaN)
            if (avg.isNaN() || avg <= 0.0) return null
            Position(
                avgPrice = avg,
                qty = optPositive(o, "qty"),
                targetPrice = optPositive(o, "targetPrice"),
                stopPrice = optPositive(o, "stopPrice"),
                updatedAt = o.optLong("updatedAt", 0L)
            )
        } catch (_: Throwable) {
            null
        }
    }

    private fun optPositive(o: JSONObject, key: String): Double? {
        if (!o.has(key) || o.isNull(key)) return null
        val v = o.optDouble(key, Double.NaN)
        return if (v.isNaN() || v <= 0.0) null else v
    }

    fun save(context: Context, symbol: String, p: Position) {
        val key = normalizeTicker(symbol)
        if (key.isEmpty() || p.avgPrice <= 0.0) return
        val o = JSONObject()
        o.put("avgPrice", p.avgPrice)
        if (p.qty != null) o.put("qty", p.qty)
        if (p.targetPrice != null) o.put("targetPrice", p.targetPrice)
        if (p.stopPrice != null) o.put("stopPrice", p.stopPrice)
        o.put("updatedAt", p.updatedAt)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(key, o.toString()).apply()
    }

    fun delete(context: Context, symbol: String) {
        val key = normalizeTicker(symbol)
        if (key.isEmpty()) return
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(key).apply()
    }
}
