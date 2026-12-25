package com.kterminal.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChartCandleBodyTest {

    @Test
    fun clampsBodyToStepFractionAndKeepsMinimumPixel() {
        val maxBodyW = 28f
        assertEquals(1f, ChartCandleBody.bodyWidthPx(0.5f, maxBodyW), 1e-4f)
        assertEquals(1f, ChartCandleBody.bodyWidthPx(1.2f, maxBodyW), 1e-4f)
        assertEquals(2.88f, ChartCandleBody.bodyWidthPx(4.0f, maxBodyW), 1e-4f)
        assertEquals(maxBodyW, ChartCandleBody.bodyWidthPx(80f, maxBodyW), 1e-4f)
    }

    @Test
    fun oneYearAndMaxCandleBodiesDoNotOverlapNeighbors() {
        val maxBodyW = 28f
        val oneYearStep = 4.3f
        val maxStep = 3.3f
        val oneYearBody = ChartCandleBody.bodyWidthPx(oneYearStep, maxBodyW)
        val maxBody = ChartCandleBody.bodyWidthPx(maxStep, maxBodyW)
        assertTrue(oneYearBody < oneYearStep)
        assertTrue(maxBody < maxStep)
        assertEquals(oneYearStep * 0.72f, oneYearBody, 1e-4f)
        assertEquals(maxStep * 0.72f, maxBody, 1e-4f)
    }

    @Test
    fun invalidStepFallsBackToMinimumPixel() {
        assertEquals(1f, ChartCandleBody.bodyWidthPx(Float.NaN, 28f), 1e-4f)
        assertEquals(1f, ChartCandleBody.bodyWidthPx(-2f, 28f), 1e-4f)
        assertEquals(1f, ChartCandleBody.bodyWidthPx(10f, Float.NaN), 1e-4f)
    }
}
