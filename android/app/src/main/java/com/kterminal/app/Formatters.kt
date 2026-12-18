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
    val pubDate: String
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

    fun formatVolumeCompact(volume: Long?, currency: String): String {
        if (volume == null || volume <= 0L) return ""
        return if (currency.equals("KRW", ignoreCase = true)) {
            when {
                volume >= 100_000_000L -> String.format("%.1f억", volume / 100_000_000.0)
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


    fun formatWireTime(raw: String): String {
        val s = raw.trim()
        if (s.isEmpty()) return "--:--"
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
