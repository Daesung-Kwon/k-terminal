package com.kterminal.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class ChartViewportTest {

    @Test
    fun initialStateShowsFullRangeAndIsNotZoomed() {
        val vp = ChartViewport()
        vp.setTotalCount(80)

        assertEquals(80, vp.totalCount)
        assertEquals(0, vp.visibleStart)
        assertEquals(80, vp.visibleEnd)
        assertEquals(80, vp.visibleCount)
        assertEquals(10, vp.minVisible)
        assertFalse(vp.isZoomed)
        assertEquals("", vp.zoomLabel)
    }

    @Test
    fun pinchZoomInShrinksVisibleCountAndClampsToMinVisible() {
        val vp = ChartViewport()
        vp.setTotalCount(80)

        assertTrue(vp.zoomAt(2f, 0.5f))
        assertTrue(vp.visibleCount < 80)
        assertTrue(vp.isZoomed)
        assertEquals(40, vp.visibleCount)

        assertTrue(vp.zoomAt(8f, 0.5f))
        assertEquals(10, vp.visibleCount)
        assertEquals(10, vp.minVisible)

        val start = vp.visibleStart
        val end = vp.visibleEnd
        assertFalse(vp.zoomAt(4f, 0.5f))
        assertEquals(start, vp.visibleStart)
        assertEquals(end, vp.visibleEnd)
        assertEquals(10, vp.visibleCount)
    }

    @Test
    fun pinchZoomOutClampsToTotalCountAndClearsZoom() {
        val vp = ChartViewport()
        vp.setTotalCount(80)
        vp.zoomAt(2f, 0.5f)
        assertTrue(vp.isZoomed)

        assertTrue(vp.zoomAt(0.25f, 0.5f))
        assertEquals(0, vp.visibleStart)
        assertEquals(80, vp.visibleEnd)
        assertEquals(80, vp.visibleCount)
        assertFalse(vp.isZoomed)
        assertEquals("", vp.zoomLabel)

        assertFalse(vp.zoomAt(0.5f, 0.5f))
        assertEquals(80, vp.visibleCount)
        assertFalse(vp.isZoomed)
    }

    @Test
    fun zoomAtKeepsFocusCandleAnchoredOnLeftCenterAndRight() {
        assertFocusPreserved(focus = 0f)
        assertFocusPreserved(focus = 0.5f)
        assertFocusPreserved(focus = 1f)
    }

    @Test
    fun panClampsToSeriesBoundsWhenZoomedAndDoesNothingAtFullRange() {
        val vp = ChartViewport()
        vp.setTotalCount(100)
        assertFalse(vp.panBy(0.4f))
        assertEquals(0, vp.visibleStart)
        assertEquals(100, vp.visibleEnd)

        vp.zoomAt(2f, 0.5f)
        assertEquals(50, vp.visibleCount)
        val zoomedStart = vp.visibleStart

        assertTrue(vp.panBy(0.2f))
        assertEquals(zoomedStart + 10, vp.visibleStart)
        assertEquals(vp.visibleStart + 50, vp.visibleEnd)

        assertTrue(vp.panBy(-10f))
        assertEquals(0, vp.visibleStart)
        assertEquals(50, vp.visibleEnd)

        assertTrue(vp.panBy(10f))
        assertEquals(50, vp.visibleStart)
        assertEquals(100, vp.visibleEnd)

        assertFalse(vp.panBy(1f))
        assertEquals(50, vp.visibleStart)
        assertEquals(100, vp.visibleEnd)
        assertFalse(vp.panBy(-1f) && vp.visibleStart < 0)
        vp.panBy(-1f)
        assertEquals(0, vp.visibleStart)
        assertTrue(vp.visibleEnd <= vp.totalCount)
        assertTrue(vp.visibleStart >= 0)
    }

    @Test
    fun resetAndShrinkingSeriesClampViewportSafely() {
        val vp = ChartViewport()
        vp.setTotalCount(100)
        vp.zoomAt(2f, 1f)
        vp.panBy(-0.1f)
        assertTrue(vp.isZoomed)

        vp.reset()
        assertEquals(0, vp.visibleStart)
        assertEquals(100, vp.visibleEnd)
        assertFalse(vp.isZoomed)
        assertEquals("", vp.zoomLabel)

        vp.zoomAt(2f, 0.5f)
        vp.setTotalCount(40)
        assertEquals(40, vp.totalCount)
        assertTrue(vp.visibleStart >= 0)
        assertTrue(vp.visibleEnd <= 40)
        assertTrue(vp.visibleCount <= 40)
        assertTrue(vp.visibleCount >= vp.minVisible)
        assertEquals(vp.visibleStart + vp.visibleCount, vp.visibleEnd)

        vp.setTotalCount(6)
        assertEquals(6, vp.totalCount)
        assertEquals(6, vp.minVisible)
        assertEquals(0, vp.visibleStart)
        assertEquals(6, vp.visibleEnd)
        assertFalse(vp.isZoomed)

        vp.setTotalCount(0)
        assertEquals(0, vp.totalCount)
        assertEquals(0, vp.visibleStart)
        assertEquals(0, vp.visibleEnd)
        assertFalse(vp.isZoomed)
        assertFalse(vp.zoomAt(2f, 0.5f))
        assertFalse(vp.panBy(0.3f))
    }

    @Test
    fun zoomLabelIsCachedWhenRangeChanges() {
        val vp = ChartViewport()
        vp.setTotalCount(84)
        vp.zoomAt(2f, 0.5f)
        assertEquals("2.0× ↺", vp.zoomLabel)

        val cached = vp.zoomLabel
        assertFalse(vp.zoomAt(1.001f, 0.5f))
        assertEquals(cached, vp.zoomLabel)
    }

    @Test
    fun minVisibleUsesTenOrTotalWhenSeriesIsShort() {
        val vp = ChartViewport()
        vp.setTotalCount(7)
        assertEquals(7, vp.minVisible)
        assertFalse(vp.zoomAt(3f, 0.5f))
        assertEquals(7, vp.visibleCount)
        assertFalse(vp.isZoomed)
    }

    private fun assertFocusPreserved(focus: Float) {
        val vp = ChartViewport()
        vp.setTotalCount(100)
        val before = candleAt(vp, focus)
        assertTrue(vp.zoomAt(2f, focus))
        val after = candleAt(vp, focus)
        assertTrue(
            "focus=$focus before=$before after=$after start=${vp.visibleStart} end=${vp.visibleEnd}",
            abs(after - before) <= 1.01f
        )
        if (focus <= 0f) {
            assertEquals(0, vp.visibleStart)
        }
        if (focus >= 1f) {
            assertEquals(vp.totalCount, vp.visibleEnd)
        }
    }

    private fun candleAt(vp: ChartViewport, focus: Float): Float {
        return vp.visibleStart + focus.coerceIn(0f, 1f) * vp.visibleCount
    }
}
