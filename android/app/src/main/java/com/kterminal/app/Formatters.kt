package com.kterminal.app

import android.content.Context
import androidx.core.content.ContextCompat
import java.text.DecimalFormat
import kotlin.math.abs
import kotlin.math.roundToLong

data class QuoteItem(
    val symbol: String,
    val nameKo: String,
    val price: Double,
    val change: Double,
    val changePct: Double,
    val currency: String,
    val delayed: Boolean,
    val updatedTs: Long,
    val volume: Long? = null,
    val sparkline: DoubleArray = DoubleArray(0),
    val session: String? = null
)

data class NewsItemUi(
    val title: String,
    val pubDate: String,
    val summary: String = "",
    val link: String = "",
    val source: String = "",
    val pubTs: Long? = null
)

data class SearchResultItem(
    val symbol: String,
    val nameKo: String,
    val board: String,
    val source: String
)

data class ThemeSummaryUi(
    val id: String,
    val nameKo: String,
    val symbols: List<String>,
    val avgChangePct: Double,
    val count: Int
)

data class EcoEventUi(
    val date: String,
    val mmDd: String,
    val titleKo: String,
    val importance: String,
    val dDay: Long,
    val dDayLabel: String,
    val category: String = "MACRO",
    val symbol: String? = null
)

object Formatters {
    private val krwFmt = DecimalFormat("#,##0")
    private val usdFmt = DecimalFormat("#,##0.00")

    fun formatPrice(price: Double, currency: String): String {
        return when {
            currency.equals("KRW", ignoreCase = true) || price >= 10000.0 -> krwFmt.format(price)
            else -> usdFmt.format(price)
        }
    }

    fun formatPriceDisplay(price: Double, currency: String, krwMode: Boolean, usdKrw: Double): String {
        if (krwMode && currency.equals("USD", ignoreCase = true) && usdKrw > 0.0) {
            return "₩" + krwFmt.format((price * usdKrw).roundToLong())
        }
        return formatPrice(price, currency)
    }

    fun formatChangeDiff(change: Double, changePct: Double, currency: String): String {
        val diff = formatPrice(abs(change), currency)
        return when {
            changePct > 0.005 -> "+$diff"
            changePct < -0.005 -> "-$diff"
            else -> "0"
        }
    }

    fun formatChangeDiffDisplay(
        change: Double,
        changePct: Double,
        currency: String,
        krwMode: Boolean,
        usdKrw: Double
    ): String {
        val diff = if (krwMode && currency.equals("USD", ignoreCase = true) && usdKrw > 0.0) {
            krwFmt.format((abs(change) * usdKrw).roundToLong())
        } else {
            formatPrice(abs(change), currency)
        }
        return when {
            changePct > 0.005 -> "+$diff"
            changePct < -0.005 -> "-$diff"
            else -> "0"
        }
    }

    fun formatChangePct(changePct: Double): String {
        return when {
            changePct > 0.005 -> String.format("▲ +%.2f%%", changePct)
            changePct < -0.005 -> String.format("▼ -%.2f%%", abs(changePct))
            else -> "0.00%"
        }
    }

    fun formatChangeFull(change: Double, changePct: Double, currency: String): String {
        val diff = formatPrice(abs(change), currency)
        return when {
            changePct > 0.005 -> String.format("▲ +%s (+%.2f%%)", diff, changePct)
            changePct < -0.005 -> String.format("▼ -%s (-%.2f%%)", diff, abs(changePct))
            else -> "0.00%"
        }
    }

    fun formatChangeFullDisplay(
        change: Double,
        changePct: Double,
        currency: String,
        krwMode: Boolean,
        usdKrw: Double
    ): String {
        val diff = if (krwMode && currency.equals("USD", ignoreCase = true) && usdKrw > 0.0) {
            "₩" + krwFmt.format((abs(change) * usdKrw).roundToLong())
        } else {
            formatPrice(abs(change), currency)
        }
        return when {
            changePct > 0.005 -> String.format("▲ +%s (+%.2f%%)", diff, changePct)
            changePct < -0.005 -> String.format("▼ -%s (-%.2f%%)", diff, abs(changePct))
            else -> "0.00%"
        }
    }

    fun formatVolumeCompact(volume: Long?, currency: String, symbol: String = ""): String {
        if (volume == null || volume <= 0L) return ""
        val upperSym = symbol.uppercase()
        if (upperSym.startsWith("KRW-")) {
            val coin = upperSym.removePrefix("KRW-")
            val base = when {
                volume >= 100_000_000L -> String.format("%.1f억", volume / 100_000_000.0)
                volume >= 10_000_000L -> String.format("%d만", volume / 10_000L)
                volume >= 10_000L -> String.format("%.1f만", volume / 10_000.0)
                else -> krwFmt.format(volume)
            }
            return "$base $coin"
        }
        return if (currency.equals("KRW", ignoreCase = true)) {
            when {
                volume >= 100_000_000L -> String.format("%.1f억", volume / 100_000_000.0)
                volume >= 10_000_000L -> String.format("%d만", volume / 10_000L)
                volume >= 10_000L -> String.format("%.1f만", volume / 10_000.0)
                else -> krwFmt.format(volume)
            }
        } else {
            when {
                volume >= 1_000_000_000L -> String.format("%.1fB", volume / 1_000_000_000.0)
                volume >= 1_000_000L -> String.format("%.1fM", volume / 1_000_000.0)
                volume >= 1_000L -> String.format("%.1fK", volume / 1_000.0)
                else -> krwFmt.format(volume)
            }
        }
    }

    fun formatMarketCapDisplay(rawMcap: String, currency: String, krwMode: Boolean, usdKrw: Double): String {
        val s = rawMcap.trim()
        if (s.isEmpty() || s == "-") return "-"
        val isUsdVal = s.contains("USD", ignoreCase = true) || s.startsWith("$") ||
            (currency.equals("USD", ignoreCase = true) && !s.contains("원"))
        if (!krwMode || usdKrw <= 0.0 || !isUsdVal) {
            return s
        }
        val usdAmount = parseUsdMarketCap(s) ?: return s
        val krwAmount = usdAmount * usdKrw
        return when {
            krwAmount >= 1_000_000_000_000.0 -> "₩" + krwFmt.format((krwAmount / 1_000_000_000_000.0).roundToLong()) + "조"
            krwAmount >= 100_000_000.0 -> "₩" + krwFmt.format((krwAmount / 100_000_000.0).roundToLong()) + "억"
            else -> "₩" + krwFmt.format(krwAmount.roundToLong())
        }
    }

    private fun parseUsdMarketCap(s: String): Double? {
        val cleaned = s.replace(",", "").replace("USD", "", ignoreCase = true).replace("$", "").trim()
        if (cleaned.contains("조") || cleaned.contains("억")) {
            var total = 0.0
            var matched = false
            val joMatch = Regex("""([0-9]+(?:\.[0-9]+)?)\s*조""").find(cleaned)
            if (joMatch != null) {
                total += (joMatch.groupValues[1].toDoubleOrNull() ?: 0.0) * 1_000_000_000_000.0
                matched = true
            }
            val eokMatch = Regex("""([0-9]+(?:\.[0-9]+)?)\s*억""").find(cleaned)
            if (eokMatch != null) {
                total += (eokMatch.groupValues[1].toDoubleOrNull() ?: 0.0) * 100_000_000.0
                matched = true
            }
            return if (matched && total > 0.0) total else null
        }
        val suffixMatch = Regex("""^([0-9]+(?:\.[0-9]+)?)\s*([TBMK])$""", RegexOption.IGNORE_CASE).find(cleaned)
        if (suffixMatch != null) {
            val num = suffixMatch.groupValues[1].toDoubleOrNull() ?: return null
            val mult = when (suffixMatch.groupValues[2].uppercase()) {
                "T" -> 1_000_000_000_000.0
                "B" -> 1_000_000_000.0
                "M" -> 1_000_000.0
                "K" -> 1_000.0
                else -> 1.0
            }
            return num * mult
        }
        return null
    }


    fun formatWireTime(raw: String): String {
        val s = raw.trim()
        if (s.isEmpty()) return "--:--"
        val dated = Regex("""(\d{2}/\d{2}(?:\s+\d{2}:\d{2})?)""").find(s)
        if (dated != null) return dated.groupValues[1]
        val timeRegex = Regex("""(\d{2}:\d{2})""")
        val m = timeRegex.find(s)
        if (m != null) return m.groupValues[1]
        return if (s.length > 5) s.takeLast(5) else s
    }

    fun changeColor(context: Context, changePct: Double): Int {
        val resId = when {
            changePct > 0.005 -> R.color.kt_up
            changePct < -0.005 -> R.color.kt_down
            else -> R.color.kt_flat
        }
        return ContextCompat.getColor(context, resId)
    }
}
