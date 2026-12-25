package com.kterminal.app

import kotlin.math.min

/**
 * 캔들 몸통 폭. Android View에 의존하지 않아 JVM 단위 테스트가 가능하다.
 * 250~325봉 화면에서 최소 폭이 봉 간격보다 커져 겹치지 않도록
 * `min(maxBodyW, step * 0.72)`로 클램프하고 최소 1px을 유지한다.
 */
object ChartCandleBody {
    const val MIN_BODY_PX = 1f
    const val BODY_STEP_FRAC = 0.72f

    fun bodyWidthPx(step: Float, maxBodyW: Float): Float {
        if (!step.isFinite() || step <= 0f) return MIN_BODY_PX
        if (!maxBodyW.isFinite() || maxBodyW <= 0f) return MIN_BODY_PX
        return min(maxBodyW, step * BODY_STEP_FRAC).coerceAtLeast(MIN_BODY_PX)
    }

    fun halfBodyPx(step: Float, maxBodyW: Float): Float = bodyWidthPx(step, maxBodyW) * 0.5f
}
