package com.kterminal.app

import java.util.Locale
import kotlin.math.roundToInt

/**
 * 캔들 차트 인덱스 슬라이싱 뷰포트.
 * Android View에 의존하지 않아 JVM 단위 테스트가 가능하다.
 *
 * [visibleStart, visibleEnd) 정수 구간만 그리며, Canvas 확대·리스트 복사를 쓰지 않는다.
 * [panBy]의 양수 [deltaFraction]은 창을 뒤쪽(최근 봉)으로 민다.
 */
class ChartViewport {
    var totalCount: Int = 0
        private set
    var visibleStart: Int = 0
        private set
    var visibleEnd: Int = 0
        private set
    var zoomLabel: String = ""
        private set

    val visibleCount: Int
        get() = (visibleEnd - visibleStart).coerceAtLeast(0)

    val minVisible: Int
        get() = if (totalCount <= 0) 0 else minOf(MIN_VISIBLE_BARS, totalCount)

    val isZoomed: Boolean
        get() = totalCount > 0 && visibleCount in 1 until totalCount

    private var panCarry = 0f

    fun setTotalCount(count: Int) {
        totalCount = count.coerceAtLeast(0)
        panCarry = 0f
        if (totalCount <= 0) {
            visibleStart = 0
            visibleEnd = 0
            refreshZoomLabel()
            return
        }
        if (visibleEnd <= visibleStart || visibleStart < 0 || visibleEnd > totalCount) {
            reset()
            return
        }
        clampWindow(visibleStart, visibleCount.coerceIn(minVisible, totalCount))
        refreshZoomLabel()
    }

    /**
     * [scaleFactor] > 1 이면 확대(표시 봉 수 감소).
     * [focusFraction] 0..1 위치의 봉이 화면에서 최대한 고정되도록 창을 다시 잡는다.
     * 구간이 바뀌면 true.
     */
    fun zoomAt(scaleFactor: Float, focusFraction: Float): Boolean {
        if (totalCount < 2) return false
        if (!scaleFactor.isFinite() || scaleFactor <= 0f) return false
        val oldCount = visibleCount
        if (oldCount <= 0) return false

        val focus = focusFraction.coerceIn(0f, 1f)
        val anchor = visibleStart + focus * oldCount
        var newCount = (oldCount / scaleFactor).roundToInt()
        newCount = newCount.coerceIn(minVisible, totalCount)

        val rawStart = (anchor - focus * newCount).roundToInt()
        val changed = applyWindow(rawStart, newCount)
        if (changed) {
            panCarry = 0f
            refreshZoomLabel()
        }
        return changed
    }

    /**
     * 줌인 상태에서만 창을 이동한다. [deltaFraction]은 플롯 너비 대비 이동 비율.
     * 1.0× 이거나 구간이 그대로면 false.
     */
    fun panBy(deltaFraction: Float): Boolean {
        if (!isZoomed) {
            panCarry = 0f
            return false
        }
        if (!deltaFraction.isFinite() || deltaFraction == 0f) return false
        panCarry += deltaFraction * visibleCount
        val shift = panCarry.toInt()
        if (shift == 0) return false
        panCarry -= shift.toFloat()
        val changed = applyWindow(visibleStart + shift, visibleCount)
        if (!changed) {
            panCarry = 0f
        } else {
            refreshZoomLabel()
        }
        return changed
    }

    fun reset() {
        panCarry = 0f
        visibleStart = 0
        visibleEnd = totalCount.coerceAtLeast(0)
        refreshZoomLabel()
    }

    private fun clampWindow(start: Int, count: Int) {
        applyWindow(start, count)
    }

    private fun applyWindow(start: Int, count: Int): Boolean {
        val n = totalCount
        if (n <= 0) {
            val changed = visibleStart != 0 || visibleEnd != 0
            visibleStart = 0
            visibleEnd = 0
            return changed
        }
        val vis = count.coerceIn(minVisible, n)
        var s = start
        if (s < 0) s = 0
        if (s + vis > n) s = n - vis
        if (s < 0) s = 0
        val e = (s + vis).coerceAtMost(n)
        val changed = s != visibleStart || e != visibleEnd
        visibleStart = s
        visibleEnd = e
        return changed
    }

    private fun refreshZoomLabel() {
        if (!isZoomed) {
            zoomLabel = ""
            return
        }
        val factor = totalCount.toDouble() / visibleCount.toDouble()
        zoomLabel = String.format(Locale.US, "%.1f× ↺", factor)
    }

    companion object {
        const val MIN_VISIBLE_BARS = 10
    }
}
