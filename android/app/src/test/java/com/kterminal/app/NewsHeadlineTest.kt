package com.kterminal.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class NewsHeadlineTest {

    private val kst: TimeZone = TimeZone.getTimeZone("Asia/Seoul")

    @Test
    fun normalizeCollapsesWhitespaceEllipsisAndOutletSuffix() {
        assertEquals(
            "테슬라 실적 발표",
            NewsHeadline.normalizeTitle("  테슬라   실적 발표...  ", "한국경제")
        )
        assertEquals(
            "테슬라 실적 발표",
            NewsHeadline.normalizeTitle("테슬라 실적 발표 - 한국경제", "한국경제")
        )
        assertEquals(
            "테슬라 실적 발표",
            NewsHeadline.normalizeTitle("테슬라 실적 발표…", "")
        )
    }

    @Test
    fun dedupKeepsFirstNormalizedTitleOnly() {
        val items = listOf(
            NewsItemUi("테슬라 실적 발표 - 한국경제", "13:50", source = "한국경제"),
            NewsItemUi("테슬라  실적 발표...", "14:44", source = "매일경제"),
            NewsItemUi("테슬라 신공장", "12:10", source = "연합뉴스")
        )
        val out = NewsHeadline.dedup(items)
        assertEquals(2, out.size)
        assertEquals("테슬라 실적 발표 - 한국경제", out[0].title)
        assertEquals("테슬라 신공장", out[1].title)
    }

    @Test
    fun formatsTodayAsHourMinuteAndEarlierDaysWithMonthDay() {
        val now = kstMillis(2026, 12, 25, 16, 0)
        val todayTs = kstMillis(2026, 12, 25, 13, 50) / 1000L
        val yesterdayTs = kstMillis(2026, 12, 24, 14, 44) / 1000L

        assertEquals("13:50", NewsHeadline.formatListTime(todayTs, "13:50", now, kst))
        assertEquals("12/24 14:44", NewsHeadline.formatListTime(yesterdayTs, "14:44", now, kst))
        assertEquals("12/24 14:44", NewsHeadline.formatListTime(yesterdayTs, "14:44", now, kst, compact = false))
        assertEquals("12/24", NewsHeadline.formatListTime(yesterdayTs, "14:44", now, kst, compact = true))
    }

    @Test
    fun fallsBackToPubDateWhenTimestampMissing() {
        val now = kstMillis(2026, 12, 25, 16, 0)
        assertEquals("13:50", NewsHeadline.formatListTime(null, "13:50", now, kst))
        assertEquals("--:--", NewsHeadline.formatListTime(null, "", now, kst))
        assertTrue(NewsHeadline.formatListTime(0L, "09:01", now, kst).isNotEmpty())
    }

    private fun kstMillis(year: Int, month: Int, day: Int, hour: Int, minute: Int): Long {
        val cal = Calendar.getInstance(kst)
        cal.set(Calendar.YEAR, year)
        cal.set(Calendar.MONTH, month - 1)
        cal.set(Calendar.DAY_OF_MONTH, day)
        cal.set(Calendar.HOUR_OF_DAY, hour)
        cal.set(Calendar.MINUTE, minute)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }
}
