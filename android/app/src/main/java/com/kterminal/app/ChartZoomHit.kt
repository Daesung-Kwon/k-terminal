package com.kterminal.app

import kotlin.math.max

/**
 * 줌 초기화 배지 히트 판정. Android View에 의존하지 않아 JVM 단위 테스트가 가능하다.
 * 시각 배지 중심을 기준으로 가로·세로 각각 max(배지 크기, 44dp) 히트 박스를 쓴다.
 */
object ChartZoomHit {
    const val MIN_HIT_DP = 44f

    fun minHitPx(density: Float): Float = MIN_HIT_DP * density

    fun hits(
        x: Float,
        y: Float,
        pillLeft: Float,
        pillTop: Float,
        pillRight: Float,
        pillBottom: Float,
        minHitPx: Float
    ): Boolean {
        if (pillRight <= pillLeft || pillBottom <= pillTop) return false
        val cx = (pillLeft + pillRight) * 0.5f
        val cy = (pillTop + pillBottom) * 0.5f
        val halfW = max(pillRight - pillLeft, minHitPx) * 0.5f
        val halfH = max(pillBottom - pillTop, minHitPx) * 0.5f
        return x >= cx - halfW && x <= cx + halfW && y >= cy - halfH && y <= cy + halfH
    }
}
