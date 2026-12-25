package com.kterminal.app

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * 기업 뉴스 제목 정규화·중복 제거·당일/전일 시각 표기.
 * `java.time` 없이 Calendar/SimpleDateFormat만 쓰며 minSdk 24에서 동작한다.
 */
object NewsHeadline {
    private val KST: TimeZone = TimeZone.getTimeZone("Asia/Seoul")

    fun normalizeTitle(title: String, source: String = ""): String {
        var t = title.trim()
            .replace("…", " ")
            .replace("...", " ")
            .replace('\u00A0', ' ')
        t = t.split(WHITESPACE).filter { it.isNotEmpty() }.joinToString(" ")
        val src = source.trim()
        if (src.isNotEmpty()) {
            val suffix = " - $src"
            if (t.endsWith(suffix, ignoreCase = true)) {
                t = t.substring(0, t.length - suffix.length).trim()
            }
        } else {
            val dash = t.lastIndexOf(" - ")
            if (dash > 0) {
                t = t.substring(0, dash).trim()
            }
        }
        return t.lowercase(Locale.US)
    }

    fun dedup(items: List<NewsItemUi>): List<NewsItemUi> {
        if (items.size <= 1) return items
        val seen = HashSet<String>(items.size)
        val out = ArrayList<NewsItemUi>(items.size)
        for (item in items) {
            val key = normalizeTitle(item.title, item.source)
            if (key.isEmpty() || !seen.add(key)) continue
            out.add(item)
        }
        return out
    }

    fun formatListTime(
        pubTsSec: Long?,
        pubDate: String,
        nowMs: Long,
        timeZone: TimeZone = KST,
        compact: Boolean = false
    ): String {
        val ts = pubTsSec
        if (ts != null && ts > 0L) {
            val articleMs = ts * 1000L
            val sameDay = isSameKstDay(articleMs, nowMs, timeZone)
            val pattern = when {
                sameDay -> "HH:mm"
                compact -> "MM/dd"
                else -> "MM/dd HH:mm"
            }
            val fmt = SimpleDateFormat(pattern, Locale.US)
            fmt.timeZone = timeZone
            return fmt.format(Date(articleMs))
        }
        return Formatters.formatWireTime(pubDate)
    }

    private fun isSameKstDay(aMs: Long, bMs: Long, timeZone: TimeZone): Boolean {
        val a = Calendar.getInstance(timeZone)
        a.timeInMillis = aMs
        val b = Calendar.getInstance(timeZone)
        b.timeInMillis = bMs
        return a.get(Calendar.YEAR) == b.get(Calendar.YEAR) &&
            a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)
    }

    private val WHITESPACE = Regex("\\s+")
}
