package com.kterminal.app

import org.json.JSONObject

/**
 * computeVolumeProfileJson 반환값을 Canvas 오버레이용 고정 버퍼로 옮긴다.
 * JSON 오류·ok=false·빈 bins 는 빈 프로필로 조용히 처리한다.
 */
object VolumeProfileParser {
    const val MAX_BINS = 64

    class Profile(
        val ok: Boolean,
        val count: Int,
        val lows: DoubleArray,
        val highs: DoubleArray,
        val ratios: FloatArray,
        val pocIndex: Int,
        val pocPrice: Double
    )

    val EMPTY = Profile(
        ok = false,
        count = 0,
        lows = DoubleArray(0),
        highs = DoubleArray(0),
        ratios = FloatArray(0),
        pocIndex = -1,
        pocPrice = Double.NaN
    )

    fun parse(raw: String?): Profile {
        if (raw.isNullOrBlank()) return EMPTY
        return try {
            parseObject(JSONObject(raw))
        } catch (_: Throwable) {
            EMPTY
        }
    }

    fun parseObject(root: JSONObject): Profile {
        if (!root.optBoolean("ok", false)) return EMPTY
        val bins = root.optJSONArray("bins") ?: return EMPTY
        val n = bins.length().coerceAtMost(MAX_BINS)
        if (n <= 0) return EMPTY

        val lows = DoubleArray(n)
        val highs = DoubleArray(n)
        val ratios = FloatArray(n)
        var filled = 0
        for (i in 0 until n) {
            val b = bins.optJSONObject(i) ?: continue
            val lo = b.optDouble("price_low", Double.NaN)
            val hi = b.optDouble("price_high", Double.NaN)
            if (!lo.isFinite() || !hi.isFinite()) continue
            val ratioRaw = when {
                b.has("ratio") && !b.isNull("ratio") -> b.optDouble("ratio", 0.0)
                b.has("normalized_volume") && !b.isNull("normalized_volume") ->
                    b.optDouble("normalized_volume", 0.0)
                else -> 0.0
            }
            val ratio = if (ratioRaw.isFinite()) ratioRaw.coerceIn(0.0, 1.0) else 0.0
            lows[filled] = if (lo <= hi) lo else hi
            highs[filled] = if (lo <= hi) hi else lo
            ratios[filled] = ratio.toFloat()
            filled++
        }
        if (filled <= 0) return EMPTY

        var pocIndex = root.optInt("poc_index", -1)
        if (pocIndex < 0 || pocIndex >= filled) {
            pocIndex = 0
            var best = ratios[0]
            for (i in 1 until filled) {
                if (ratios[i] > best) {
                    best = ratios[i]
                    pocIndex = i
                }
            }
        }
        val pocPrice = if (root.has("poc_price") && !root.isNull("poc_price")) {
            root.optDouble("poc_price", Double.NaN)
        } else {
            (lows[pocIndex] + highs[pocIndex]) * 0.5
        }

        return Profile(
            ok = true,
            count = filled,
            lows = if (filled == n) lows else lows.copyOf(filled),
            highs = if (filled == n) highs else highs.copyOf(filled),
            ratios = if (filled == n) ratios else ratios.copyOf(filled),
            pocIndex = pocIndex,
            pocPrice = pocPrice
        )
    }
}
