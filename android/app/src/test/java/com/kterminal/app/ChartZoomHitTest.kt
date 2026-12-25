package com.kterminal.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChartZoomHitTest {

    @Test
    fun expandsSmallPillToAtLeastFortyFourDpHitBox() {
        val density = 2f
        val minHit = ChartZoomHit.minHitPx(density)
        // 시각 배지 28×14px (14×7dp) — 중심 (100, 40)
        val left = 86f
        val top = 33f
        val right = 114f
        val bottom = 47f

        assertTrue(ChartZoomHit.hits(100f, 40f, left, top, right, bottom, minHit))
        // 배지 밖이지만 44dp(88px) 박스 안: 중심에서 40px
        assertTrue(ChartZoomHit.hits(100f, 40f + 40f, left, top, right, bottom, minHit))
        assertTrue(ChartZoomHit.hits(100f - 40f, 40f, left, top, right, bottom, minHit))
        // 44dp 박스 밖
        assertFalse(ChartZoomHit.hits(100f, 40f + 50f, left, top, right, bottom, minHit))
        assertFalse(ChartZoomHit.hits(100f + 50f, 40f, left, top, right, bottom, minHit))
    }

    @Test
    fun keepsPillSizeWhenAlreadyLargerThanFortyFourDp() {
        val minHit = 44f
        val left = 10f
        val top = 10f
        val right = 80f
        val bottom = 70f
        assertTrue(ChartZoomHit.hits(12f, 12f, left, top, right, bottom, minHit))
        assertFalse(ChartZoomHit.hits(9f, 40f, left, top, right, bottom, minHit))
        assertFalse(ChartZoomHit.hits(45f, 71f, left, top, right, bottom, minHit))
    }

    @Test
    fun rejectsEmptyPill() {
        assertFalse(ChartZoomHit.hits(10f, 10f, 0f, 0f, 0f, 0f, 44f))
        assertFalse(ChartZoomHit.hits(10f, 10f, 20f, 20f, 10f, 30f, 44f))
    }
}
