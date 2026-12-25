package com.kterminal.app

/**
 * `1D` 전일 종가 기준선의 노출·Y좌표·필 문구·POC 겹침 회피.
 * Android View에 의존하지 않아 JVM 단위 테스트가 가능하다.
 */
object ChartPrevClose {
    fun visible(range: String, prevClose: Double?, minPrice: Double, maxPrice: Double): Boolean {
        if (!range.trim().equals("1D", ignoreCase = true)) return false
        if (prevClose == null || !prevClose.isFinite() || prevClose <= 0.0) return false
        if (!minPrice.isFinite() || !maxPrice.isFinite()) return false
        return prevClose >= minPrice && prevClose <= maxPrice
    }

    fun yForPrice(
        price: Double,
        minPrice: Double,
        maxPrice: Double,
        padTop: Float,
        priceH: Float
    ): Float {
        val span = if (maxPrice - minPrice < 1e-9) 1.0 else (maxPrice - minPrice)
        return padTop + ((maxPrice - price) / span).toFloat() * priceH
    }

    fun formatPill(price: Double, currency: String): String {
        return "PREV " + ChartCrosshair.formatHudPrice(price, currency)
    }

    /** PREV·POC 필이 맞붙지 않도록 최소 세로 간격. 기본은 필 높이 + 4. */
    fun minPillGap(prevH: Float, pocH: Float, extra: Float): Float {
        val h = if (prevH >= pocH) prevH else pocH
        val pad = if (extra > 0f) extra else 0f
        return h + pad
    }

    /**
     * PREV 필이 POC 필과 겹치면 PREV를 위 또는 아래로 옮긴다.
     * [maxTop]은 필 상단이 갈 수 있는 최대 Y이다.
     */
    fun resolvePrevPillTop(
        prevNaturalTop: Float,
        prevH: Float,
        pocTop: Float,
        pocH: Float,
        minTop: Float,
        maxTop: Float,
        gap: Float,
        pocVisible: Boolean
    ): Float {
        val lo = if (minTop <= maxTop) minTop else maxTop
        val hi = if (maxTop >= minTop) maxTop else minTop
        val natural = prevNaturalTop.coerceIn(lo, hi)
        if (!pocVisible) return natural
        if (!pillsOverlap(natural, prevH, pocTop, pocH, gap)) return natural

        val above = pocTop - prevH - gap
        if (above >= lo && above <= hi && !pillsOverlap(above, prevH, pocTop, pocH, gap)) {
            return above
        }
        val below = pocTop + pocH + gap
        if (below >= lo && below <= hi && !pillsOverlap(below, prevH, pocTop, pocH, gap)) {
            return below
        }
        return natural
    }

    private fun pillsOverlap(
        prevTop: Float,
        prevH: Float,
        pocTop: Float,
        pocH: Float,
        gap: Float
    ): Boolean {
        val prevBot = prevTop + prevH
        val pocBot = pocTop + pocH
        return prevTop < pocBot + gap && pocTop < prevBot + gap
    }
}
