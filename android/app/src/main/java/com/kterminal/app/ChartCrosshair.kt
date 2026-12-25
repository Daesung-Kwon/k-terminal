package com.kterminal.app

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 터치 X → 캔들 인덱스, HUD 시각·가격·거래량 포맷.
 * Android View에 의존하지 않아 JVM 단위 테스트가 가능하다.
 */
object ChartCrosshair {
    private const val DAILY_GAP_SEC = 20L * 3_600L

    /** 빈 리스트는 -1, 단일 캔들은 0. 플롯 밖 X는 양 끝 봉으로 클램프한다. */
    fun nearestIndex(touchX: Float, padLeft: Float, plotWidth: Float, count: Int): Int {
        if (count <= 0) return -1
        if (count == 1 || plotWidth <= 0f) return 0
        val step = plotWidth / count.toFloat()
        val raw = ((touchX - padLeft) / step) - 0.5f
        return raw.roundToInt().coerceIn(0, count - 1)
    }

    /** 선택 봉이 좌측 절반이면 HUD를 우상단으로 보낸다. */
    fun hudOnRight(index: Int, count: Int): Boolean {
        return count > 0 && index >= 0 && index < count / 2
    }

    fun isDailySeries(timestamps: LongArray): Boolean {
        if (timestamps.size < 2) return true
        var gaps = 0
        var sum = 0L
        val n = minOf(timestamps.size, 8)
        for (i in 1 until n) {
            val d = timestamps[i] - timestamps[i - 1]
            if (d > 0L) {
                sum += d
                gaps++
            }
        }
        if (gaps == 0) return true
        return (sum / gaps) >= DAILY_GAP_SEC
    }

    fun formatHudTime(
        tsSec: Long,
        daily: Boolean,
        timeZone: TimeZone = TimeZone.getDefault()
    ): String {
        if (tsSec <= 0L) return ""
        val pattern = if (daily) "yyyy-MM-dd" else "MM-dd HH:mm"
        val fmt = SimpleDateFormat(pattern, Locale.US)
        fmt.timeZone = timeZone
        return fmt.format(Date(tsSec * 1000L))
    }

    /** `1D`만 장중 시계를 쓰고, `1W`/`1M`/`3M`/`1Y`/`5Y`/`MAX`는 날짜만 표시한다. */
    fun hudUsesIntradayClock(range: String): Boolean {
        return range.trim().equals("1D", ignoreCase = true)
    }

    fun hudUsesMonthLabel(range: String): Boolean {
        return range.trim().equals("MAX", ignoreCase = true)
    }

    /** HUD 시각은 KST 고정. `1D`는 `MM-dd HH:mm`, `MAX`는 `yyyy-MM`, 그 외는 `yyyy-MM-dd`. */
    fun formatHudTimeForRange(tsSec: Long, range: String): String {
        if (tsSec <= 0L) return ""
        if (hudUsesMonthLabel(range)) {
            val fmt = SimpleDateFormat("yyyy-MM", Locale.US)
            fmt.timeZone = KST
            return fmt.format(Date(tsSec * 1000L))
        }
        return formatHudTime(
            tsSec,
            daily = !hudUsesIntradayClock(range),
            timeZone = KST
        )
    }

    private val KST: TimeZone = TimeZone.getTimeZone("Asia/Seoul")

    fun formatHudPrice(price: Double, currency: String): String {
        if (!price.isFinite()) return "-"
        return if (currency.equals("KRW", ignoreCase = true) || price >= 10000.0) {
            String.format(Locale.US, "%,.0f", price)
        } else {
            String.format(Locale.US, "%,.2f", price)
        }
    }

    /** HUD 거래량: 1.2M / 45K 축약. */
    fun formatHudVolume(volume: Long): String {
        if (volume <= 0L) return "0"
        return when {
            volume >= 1_000_000_000L -> String.format(Locale.US, "%.1fB", volume / 1_000_000_000.0)
            volume >= 1_000_000L -> String.format(Locale.US, "%.1fM", volume / 1_000_000.0)
            volume >= 1_000L -> {
                if (volume % 1_000L == 0L) {
                    String.format(Locale.US, "%dK", volume / 1_000L)
                } else {
                    String.format(Locale.US, "%.1fK", volume / 1_000.0)
                }
            }
            else -> volume.toString()
        }
    }

    fun changePct(close: Double, ref: Double): Double {
        if (!close.isFinite() || !ref.isFinite() || abs(ref) < 1e-12) return 0.0
        return (close - ref) / ref * 100.0
    }

    fun formatHudChangePct(pct: Double): String {
        return when {
            pct > 0.005 -> String.format(Locale.US, "▲ +%.2f%%", pct)
            pct < -0.005 -> String.format(Locale.US, "▼ -%.2f%%", abs(pct))
            else -> "0.00%"
        }
    }

    fun formatOhlcvLine(
        open: Double,
        high: Double,
        low: Double,
        close: Double,
        volume: Long,
        currency: String
    ): String {
        return "시 " + formatHudPrice(open, currency) +
            "  고 " + formatHudPrice(high, currency) +
            "  저 " + formatHudPrice(low, currency) +
            "  종 " + formatHudPrice(close, currency) +
            "  량 " + formatHudVolume(volume)
    }

    fun formatHudLine1(timeLabel: String, changePct: Double): String {
        val pct = formatHudChangePct(changePct)
        return if (timeLabel.isEmpty()) pct else "$timeLabel  $pct"
    }
}
