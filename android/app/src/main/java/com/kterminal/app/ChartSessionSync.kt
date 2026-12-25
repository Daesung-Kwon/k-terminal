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
            "1D", "1W", "1M", "3M" -> range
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
}
