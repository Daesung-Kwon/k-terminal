package com.kterminal.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChartSessionSyncTest {

    @Test
    fun normalizesKnownChartRangesAndFallsBackToOneDay() {
        assertEquals("1D", ChartSessionSync.normalizeRange("1D"))
        assertEquals("1W", ChartSessionSync.normalizeRange("1w"))
        assertEquals("1M", ChartSessionSync.normalizeRange(" 1M "))
        assertEquals("3M", ChartSessionSync.normalizeRange("3M"))
        assertEquals("1Y", ChartSessionSync.normalizeRange("1y"))
        assertEquals("5Y", ChartSessionSync.normalizeRange(" 5Y "))
        assertEquals("MAX", ChartSessionSync.normalizeRange("max"))
        assertEquals("1D", ChartSessionSync.normalizeRange(null))
        assertEquals("1D", ChartSessionSync.normalizeRange(""))
        assertEquals("1D", ChartSessionSync.normalizeRange("2Y"))
    }

    @Test
    fun fullscreenOpensWithTheSameRangeAsTheGpPanel() {
        assertEquals("1W", ChartSessionSync.fullscreenRange("1W"))
        assertEquals("1Y", ChartSessionSync.fullscreenRange("1Y"))
        assertEquals("5Y", ChartSessionSync.fullscreenRange("5Y"))
        assertEquals("MAX", ChartSessionSync.fullscreenRange("MAX"))
        assertEquals("1D", ChartSessionSync.fullscreenRange(null))
        assertEquals("extra_chart_range", ChartSessionSync.EXTRA_CHART_RANGE)
    }

    @Test
    fun detectsVpToggleDriftBetweenPanelAndPrefs() {
        assertTrue(ChartSessionSync.vpNeedsRefresh(localOn = false, prefsOn = true))
        assertTrue(ChartSessionSync.vpNeedsRefresh(localOn = true, prefsOn = false))
        assertFalse(ChartSessionSync.vpNeedsRefresh(localOn = true, prefsOn = true))
        assertFalse(ChartSessionSync.vpNeedsRefresh(localOn = false, prefsOn = false))
    }

    @Test
    fun resolvesPrevCloseFromQuoteWhenPayloadOmitsIt() {
        assertEquals(394.02, ChartSessionSync.resolvePrevClose(394.02, 400.0, 5.98)!!, 1e-9)
        assertEquals(394.02, ChartSessionSync.resolvePrevClose(null, 400.0, 5.98)!!, 1e-9)
        assertEquals(394.02, ChartSessionSync.resolvePrevClose(0.0, 400.0, 5.98)!!, 1e-9)
        assertEquals(null as Double?, ChartSessionSync.resolvePrevClose(null, null, 5.98))
        assertEquals(null as Double?, ChartSessionSync.resolvePrevClose(null, 400.0, null))
    }

    @Test
    fun oneDayOpenUsesFirstCandleWhenPayloadMatchesLastPrice() {
        val open = ChartSessionSync.resolveSessionOpen(
            range = "1D",
            payloadOpen = 393.52,
            firstCandleOpen = 388.10,
            lastCandleOpen = 393.40,
            lastPrice = 393.52
        )
        assertEquals(388.10, open!!, 1e-9)
    }

    @Test
    fun oneDayOpenPrefersFirstCandleOverLastBarOpen() {
        val open = ChartSessionSync.resolveSessionOpen(
            range = "1d",
            payloadOpen = 393.40,
            firstCandleOpen = 388.10,
            lastCandleOpen = 393.40,
            lastPrice = 393.52
        )
        assertEquals(388.10, open!!, 1e-9)
    }

    @Test
    fun threeMonthOpenKeepsSessionOpenFromPayloadOrLastDailyBar() {
        val fromPayload = ChartSessionSync.resolveSessionOpen(
            range = "3M",
            payloadOpen = 388.10,
            firstCandleOpen = 250.00,
            lastCandleOpen = 388.10,
            lastPrice = 393.52
        )
        assertEquals(388.10, fromPayload!!, 1e-9)

        val fromLast = ChartSessionSync.resolveSessionOpen(
            range = "3M",
            payloadOpen = null,
            firstCandleOpen = 250.00,
            lastCandleOpen = 388.10,
            lastPrice = 393.52
        )
        assertEquals(388.10, fromLast!!, 1e-9)
    }
}
