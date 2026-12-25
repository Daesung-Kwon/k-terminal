package com.kterminal.app

import java.util.Locale

/**
 * Q2 GP 차트와 F5 전체화면(`DetailActivity`)이 같은 기간·전일종가·VP 상태를 쓰도록 맞춘다.
 */
object ChartSessionSync {
    const val EXTRA_CHART_RANGE = "extra_chart_range"

    fun normalizeRange(raw: String?): String {
        val range = raw?.trim()?.uppercase(Locale.US).orEmpty()
        return when (range) {
            "1D", "1W", "1M", "3M", "1Y", "5Y", "MAX" -> range
            else -> "1D"
        }
    }

    fun fullscreenRange(gpRange: String?): String = normalizeRange(gpRange)

    fun vpNeedsRefresh(localOn: Boolean, prefsOn: Boolean): Boolean = localOn != prefsOn

    /** 페이로드 `prev_close`가 없으면 기존 시세 모델 `price - change`로 복원한다. */
    fun resolvePrevClose(prevClose: Double?, price: Double?, change: Double?): Double? {
        if (prevClose != null && prevClose.isFinite() && prevClose > 0.0) return prevClose
        if (price != null && change != null && price.isFinite() && change.isFinite()) {
            val derived = price - change
            if (derived.isFinite() && derived > 0.0) return derived
        }
        return null
    }

    /**
     * 헤더 `시가`는 당일/세션 시가여야 한다.
     * `1D` 장중 봉은 첫 봉 시가를 쓰고, 일봉 구간은 페이로드 또는 마지막 봉 시가를 쓴다.
     * 페이로드가 현재가와 같으면 마지막 장중 봉 시가로 오염된 값으로 보고 첫 봉을 우선한다.
     */
    fun resolveSessionOpen(
        range: String,
        payloadOpen: Double?,
        firstCandleOpen: Double?,
        lastCandleOpen: Double?,
        lastPrice: Double?
    ): Double? {
        val first = validPrice(firstCandleOpen)
        val last = validPrice(lastCandleOpen)
        val payload = validPrice(payloadOpen)
        val price = validPrice(lastPrice)
        if (normalizeRange(range) == "1D") {
            if (first != null) return first
            if (payload != null && price != null && kotlin.math.abs(payload - price) < 1e-6) {
                return last ?: payload
            }
            return payload ?: last
        }
        if (payload != null && (price == null || kotlin.math.abs(payload - price) >= 1e-4 || last == null || kotlin.math.abs(payload - last) < 1e-4)) {
            return payload
        }
        return last ?: payload ?: first
    }

    private fun validPrice(v: Double?): Double? {
        if (v == null || !v.isFinite() || v <= 0.0) return null
        return v
    }
}
