package com.kterminal.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChartPrevCloseTest {

    @Test
    fun showsOnlyOnOneDayWhenPrevCloseIsPositiveAndInsidePlot() {
        assertTrue(ChartPrevClose.visible("1D", 394.02, 380.0, 410.0))
        assertFalse(ChartPrevClose.visible("1W", 394.02, 380.0, 410.0))
        assertFalse(ChartPrevClose.visible("1M", 394.02, 380.0, 410.0))
        assertFalse(ChartPrevClose.visible("3M", 394.02, 380.0, 410.0))
        assertFalse(ChartPrevClose.visible("1Y", 394.02, 380.0, 410.0))
        assertFalse(ChartPrevClose.visible("5Y", 394.02, 380.0, 410.0))
        assertFalse(ChartPrevClose.visible("MAX", 394.02, 380.0, 410.0))
        assertFalse(ChartPrevClose.visible("1D", null, 380.0, 410.0))
        assertFalse(ChartPrevClose.visible("1D", 0.0, 380.0, 410.0))
        assertFalse(ChartPrevClose.visible("1D", -1.0, 380.0, 410.0))
        assertFalse(ChartPrevClose.visible("1D", Double.NaN, 380.0, 410.0))
        assertFalse(ChartPrevClose.visible("1D", 370.0, 380.0, 410.0))
        assertFalse(ChartPrevClose.visible("1D", 420.0, 380.0, 410.0))
        assertTrue(ChartPrevClose.visible("1d", 380.0, 380.0, 410.0))
        assertTrue(ChartPrevClose.visible("1D", 410.0, 380.0, 410.0))
    }

    @Test
    fun mapsPrevCloseToPlotY() {
        val y = ChartPrevClose.yForPrice(
            price = 400.0,
            minPrice = 380.0,
            maxPrice = 420.0,
            padTop = 20f,
            priceH = 100f
        )
        assertEquals(70f, y, 1e-4f)

        val top = ChartPrevClose.yForPrice(420.0, 380.0, 420.0, 20f, 100f)
        assertEquals(20f, top, 1e-4f)
        val bot = ChartPrevClose.yForPrice(380.0, 380.0, 420.0, 20f, 100f)
        assertEquals(120f, bot, 1e-4f)
    }

    @Test
    fun formatsPrevPillWithHudPriceStyle() {
        assertEquals("PREV 394.02", ChartPrevClose.formatPill(394.02, "USD"))
        assertEquals("PREV 71,200", ChartPrevClose.formatPill(71200.0, "KRW"))
    }

    @Test
    fun leavesPillsWhenTheyDoNotOverlap() {
        val prevTop = ChartPrevClose.resolvePrevPillTop(
            prevNaturalTop = 40f,
            prevH = 12f,
            pocTop = 80f,
            pocH = 12f,
            minTop = 21f,
            maxTop = 200f,
            gap = 2f,
            pocVisible = true
        )
        assertEquals(40f, prevTop, 1e-4f)
    }

    @Test
    fun offsetsPrevPillWhenItOverlapsPoc() {
        val shifted = ChartPrevClose.resolvePrevPillTop(
            prevNaturalTop = 50f,
            prevH = 12f,
            pocTop = 52f,
            pocH = 12f,
            minTop = 21f,
            maxTop = 200f,
            gap = 2f,
            pocVisible = true
        )
        val prevBot = shifted + 12f
        val pocBot = 52f + 12f
        val overlap = shifted < pocBot + 2f && 52f < prevBot + 2f
        assertFalse(overlap)
        assertTrue(shifted >= 21f)
        assertTrue(shifted <= 200f)
    }

    @Test
    fun separatesPrevAndPocByAtLeastPillHeightPlusFour() {
        val prevH = 12f
        val pocH = 12f
        val gap = ChartPrevClose.minPillGap(prevH, pocH, 4f)
        assertTrue(gap >= prevH + 4f)
        assertTrue(gap >= 16f)

        val shifted = ChartPrevClose.resolvePrevPillTop(
            prevNaturalTop = 50f,
            prevH = prevH,
            pocTop = 52f,
            pocH = pocH,
            minTop = 21f,
            maxTop = 200f,
            gap = gap,
            pocVisible = true
        )
        val prevBot = shifted + prevH
        val pocBot = 52f + pocH
        val separated = prevBot + gap <= 52f + 1e-3f || shifted >= pocBot + gap - 1e-3f
        assertTrue("shifted=$shifted gap=$gap", separated)
        assertTrue(shifted >= 21f)
        assertTrue(shifted <= 200f)
    }

    @Test
    fun keepsPrevPillWhenPocIsHidden() {
        val prevTop = ChartPrevClose.resolvePrevPillTop(
            prevNaturalTop = 50f,
            prevH = 12f,
            pocTop = 52f,
            pocH = 12f,
            minTop = 21f,
            maxTop = 200f,
            gap = 2f,
            pocVisible = false
        )
        assertEquals(50f, prevTop, 1e-4f)
    }
}
