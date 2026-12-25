package com.kterminal.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.TimeZone

class ChartCrosshairTest {

    @Test
    fun emptyListReturnsMinusOne() {
        assertEquals(-1, ChartCrosshair.nearestIndex(40f, 8f, 200f, 0))
        assertEquals(-1, ChartCrosshair.nearestIndex(0f, 0f, 0f, 0))
    }

    @Test
    fun singleCandleAlwaysMapsToZero() {
        assertEquals(0, ChartCrosshair.nearestIndex(-10f, 8f, 200f, 1))
        assertEquals(0, ChartCrosshair.nearestIndex(8f, 8f, 200f, 1))
        assertEquals(0, ChartCrosshair.nearestIndex(108f, 8f, 200f, 1))
        assertEquals(0, ChartCrosshair.nearestIndex(400f, 8f, 200f, 1))
        assertEquals(0, ChartCrosshair.nearestIndex(50f, 8f, 0f, 1))
    }

    @Test
    fun mapsTouchXToNearestCandleAndClampsBounds() {
        val padLeft = 8f
        val plotW = 100f
        val n = 10
        // step = 10, candle i center = 8 + (i + 0.5) * 10
        assertEquals(0, ChartCrosshair.nearestIndex(padLeft, padLeft, plotW, n))
        assertEquals(0, ChartCrosshair.nearestIndex(padLeft + 5f, padLeft, plotW, n))
        assertEquals(0, ChartCrosshair.nearestIndex(-20f, padLeft, plotW, n))
        assertEquals(1, ChartCrosshair.nearestIndex(padLeft + 15f, padLeft, plotW, n))
        assertEquals(4, ChartCrosshair.nearestIndex(padLeft + 45f, padLeft, plotW, n))
        assertEquals(9, ChartCrosshair.nearestIndex(padLeft + 95f, padLeft, plotW, n))
        assertEquals(9, ChartCrosshair.nearestIndex(padLeft + plotW, padLeft, plotW, n))
        assertEquals(9, ChartCrosshair.nearestIndex(padLeft + plotW + 40f, padLeft, plotW, n))
    }

    @Test
    fun hudAvoidsSelectedCandleOnLeftHalf() {
        assertTrue(ChartCrosshair.hudOnRight(0, 10))
        assertTrue(ChartCrosshair.hudOnRight(4, 10))
        assertFalse(ChartCrosshair.hudOnRight(5, 10))
        assertFalse(ChartCrosshair.hudOnRight(9, 10))
        assertFalse(ChartCrosshair.hudOnRight(0, 1))
        assertFalse(ChartCrosshair.hudOnRight(-1, 10))
    }

    @Test
    fun formatsVolumeCompactMk() {
        assertEquals("0", ChartCrosshair.formatHudVolume(0L))
        assertEquals("0", ChartCrosshair.formatHudVolume(-3L))
        assertEquals("850", ChartCrosshair.formatHudVolume(850L))
        assertEquals("45K", ChartCrosshair.formatHudVolume(45_000L))
        assertEquals("1.2K", ChartCrosshair.formatHudVolume(1_200L))
        assertEquals("1.2M", ChartCrosshair.formatHudVolume(1_200_000L))
        assertEquals("2.0B", ChartCrosshair.formatHudVolume(2_000_000_000L))
    }

    @Test
    fun formatsOhlcvWithKrwAndUsdPriceStyle() {
        val usd = ChartCrosshair.formatOhlcvLine(190.5, 192.0, 189.25, 191.1, 1_200_000L, "USD")
        assertEquals("시 190.50  고 192.00  저 189.25  종 191.10  량 1.2M", usd)

        val krw = ChartCrosshair.formatOhlcvLine(71200.0, 72000.0, 70800.0, 71500.0, 45_000L, "KRW")
        assertEquals("시 71,200  고 72,000  저 70,800  종 71,500  량 45K", krw)
    }

    @Test
    fun formatsHudTimeAndChangeLine() {
        val utc = TimeZone.getTimeZone("UTC")
        // 2026-12-24 06:30:00 UTC
        val ts = 1_798_093_800L
        assertEquals("12-24 06:30", ChartCrosshair.formatHudTime(ts, daily = false, timeZone = utc))
        assertEquals("2026-12-24", ChartCrosshair.formatHudTime(ts, daily = true, timeZone = utc))
        assertEquals("", ChartCrosshair.formatHudTime(0L, daily = false, timeZone = utc))

        assertEquals("▲ +1.25%", ChartCrosshair.formatHudChangePct(1.25))
        assertEquals("▼ -0.80%", ChartCrosshair.formatHudChangePct(-0.80))
        assertEquals("0.00%", ChartCrosshair.formatHudChangePct(0.0))
        assertEquals("12-24 06:30  ▲ +1.25%", ChartCrosshair.formatHudLine1("12-24 06:30", 1.25))
        assertEquals("▼ -0.80%", ChartCrosshair.formatHudLine1("", -0.80))
        assertEquals(1.0, ChartCrosshair.changePct(101.0, 100.0), 1e-9)
        assertEquals(0.0, ChartCrosshair.changePct(101.0, 0.0), 0.0)
    }

    @Test
    fun detectsDailySeriesFromTimestampGaps() {
        assertTrue(ChartCrosshair.isDailySeries(LongArray(0)))
        assertTrue(ChartCrosshair.isDailySeries(longArrayOf(100L)))
        assertTrue(ChartCrosshair.isDailySeries(longArrayOf(1_000L, 1_000L + 86_400L, 1_000L + 172_800L)))
        assertFalse(ChartCrosshair.isDailySeries(longArrayOf(1_000L, 1_000L + 3_600L, 1_000L + 7_200L)))
    }

    @Test
    fun oneDayHudUsesKstIntradayClockWhileLongerRangesKeepDate() {
        // 2026-12-24 06:30:00 UTC = 2026-12-24 15:30:00 KST
        val ts = 1_798_093_800L
        assertEquals("12-24 15:30", ChartCrosshair.formatHudTimeForRange(ts, "1D"))
        assertEquals("2026-12-24", ChartCrosshair.formatHudTimeForRange(ts, "1W"))
        assertEquals("2026-12-24", ChartCrosshair.formatHudTimeForRange(ts, "1M"))
        assertEquals("2026-12-24", ChartCrosshair.formatHudTimeForRange(ts, "3M"))
        assertEquals("2026-12-24", ChartCrosshair.formatHudTimeForRange(ts, "1Y"))
        assertEquals("2026-12-24", ChartCrosshair.formatHudTimeForRange(ts, "5Y"))
        assertEquals("2026-12", ChartCrosshair.formatHudTimeForRange(ts, "MAX"))
        assertEquals("12-24 15:30", ChartCrosshair.formatHudTimeForRange(ts, "1d"))
        assertEquals("", ChartCrosshair.formatHudTimeForRange(0L, "1D"))
        assertTrue(ChartCrosshair.hudUsesIntradayClock("1D"))
        assertFalse(ChartCrosshair.hudUsesIntradayClock("1W"))
        assertFalse(ChartCrosshair.hudUsesIntradayClock("1M"))
        assertFalse(ChartCrosshair.hudUsesIntradayClock("3M"))
        assertFalse(ChartCrosshair.hudUsesIntradayClock("1Y"))
        assertFalse(ChartCrosshair.hudUsesIntradayClock("5Y"))
        assertFalse(ChartCrosshair.hudUsesIntradayClock("MAX"))
    }
}
