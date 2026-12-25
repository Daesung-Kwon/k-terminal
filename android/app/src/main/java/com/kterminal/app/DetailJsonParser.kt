package com.kterminal.app

import org.json.JSONArray
import org.json.JSONObject

/**
 * F5 상세 JSON을 UI 스레드 밖에서 모델로 변환한다.
 * Android View에 의존하지 않아 JVM 단위 테스트가 가능하다.
 */
object DetailJsonParser {
    data class Metric(
        val code: String,
        val labelKo: String,
        val value: String,
        val guideKo: String
    )

    data class Parsed(
        val ok: Boolean,
        val error: String,
        val parseError: Boolean,
        val nameKo: String?,
        val symbol: String?,
        val currency: String,
        val price: Double?,
        val change: Double?,
        val changePct: Double?,
        val session: String?,
        val prevClose: Double?,
        val volume: Long?,
        val dayHigh: Double?,
        val dayLow: Double?,
        val payloadOpen: Double?,
        val opens: DoubleArray?,
        val highs: DoubleArray?,
        val lows: DoubleArray?,
        val closes: DoubleArray?,
        val vols: LongArray?,
        val timestamps: LongArray?,
        val firstCandleOpen: Double?,
        val lastCandleOpen: Double?,
        val candlesJson: String?,
        val metrics: List<Metric>,
        val news: List<NewsItemUi>
    )

    fun parse(raw: String): Parsed {
        return try {
            val root = JSONObject(raw)
            val ok = root.optBoolean("ok", false)
            val error = root.optString("error", "조회 실패")
            val quoteObj = root.optJSONObject("quote")
            val currency = quoteObj?.optString("currency", "") ?: ""
            val nameKo = quoteObj?.optString("name_ko", "")?.takeIf { it.isNotEmpty() }
            val symbol = quoteObj?.optString("symbol", "")?.takeIf { it.isNotEmpty() }
            val price = if (quoteObj != null) quoteObj.optDouble("price", 0.0) else null
            val change = if (quoteObj != null && quoteObj.has("change") && !quoteObj.isNull("change")) {
                quoteObj.optDouble("change")
            } else null
            val changePct = if (quoteObj != null) quoteObj.optDouble("change_pct", 0.0) else null
            val session = quoteObj?.optString("session", "")?.takeIf { it.isNotEmpty() && it != "null" }

            val rawPrevClose = if (root.has("prev_close") && !root.isNull("prev_close")) {
                root.optDouble("prev_close")
            } else null
            val prevClose = ChartSessionSync.resolvePrevClose(rawPrevClose, price, change)
            val volume = if (root.has("volume") && !root.isNull("volume")) {
                root.optLong("volume", 0L)
            } else null
            val dayHigh = optFinite(root, "day_high")
            val dayLow = optFinite(root, "day_low")
            val payloadOpen = optFinite(root, "open")

            var opens: DoubleArray? = null
            var highs: DoubleArray? = null
            var lows: DoubleArray? = null
            var closes: DoubleArray? = null
            var vols: LongArray? = null
            var timestamps: LongArray? = null
            var candlesJson: String? = null

            val candlesArr = root.optJSONArray("candles")
            if (candlesArr != null && candlesArr.length() >= 2) {
                val n = candlesArr.length()
                opens = DoubleArray(n)
                highs = DoubleArray(n)
                lows = DoubleArray(n)
                closes = DoubleArray(n)
                vols = LongArray(n)
                timestamps = LongArray(n)
                for (i in 0 until n) {
                    val c = candlesArr.optJSONObject(i) ?: continue
                    opens[i] = c.optDouble("open", 0.0)
                    highs[i] = c.optDouble("high", 0.0)
                    lows[i] = c.optDouble("low", 0.0)
                    closes[i] = c.optDouble("close", 0.0)
                    vols[i] = c.optLong("volume", 0L)
                    timestamps[i] = c.optLong("ts", 0L)
                }
                candlesJson = candlesArr.toString()
            } else {
                val pointsArr = root.optJSONArray("points")
                if (pointsArr != null && pointsArr.length() >= 2) {
                    val n = pointsArr.length()
                    val vals = DoubleArray(n) { i -> pointsArr.optJSONObject(i)?.optDouble("close", 0.0) ?: 0.0 }
                    opens = vals
                    highs = vals
                    lows = vals
                    closes = vals
                    vols = LongArray(n)
                    timestamps = LongArray(n) { i -> pointsArr.optJSONObject(i)?.optLong("ts", 0L) ?: 0L }
                }
            }

            val firstCandleOpen = opens?.firstOrNull { it.isFinite() && it > 0.0 }
            val lastCandleOpen = opens?.lastOrNull { it.isFinite() && it > 0.0 }

            Parsed(
                ok = ok,
                error = error,
                parseError = false,
                nameKo = nameKo,
                symbol = symbol,
                currency = currency,
                price = price,
                change = change,
                changePct = changePct,
                session = session,
                prevClose = prevClose,
                volume = volume,
                dayHigh = dayHigh,
                dayLow = dayLow,
                payloadOpen = payloadOpen,
                opens = opens,
                highs = highs,
                lows = lows,
                closes = closes,
                vols = vols,
                timestamps = timestamps,
                firstCandleOpen = firstCandleOpen,
                lastCandleOpen = lastCandleOpen,
                candlesJson = candlesJson,
                metrics = parseMetrics(root.optJSONArray("metrics")),
                news = parseNews(root.optJSONArray("news"))
            )
        } catch (_: Exception) {
            Parsed(
                ok = false,
                error = "상세 데이터 파싱 오류",
                parseError = true,
                nameKo = null,
                symbol = null,
                currency = "",
                price = null,
                change = null,
                changePct = null,
                session = null,
                prevClose = null,
                volume = null,
                dayHigh = null,
                dayLow = null,
                payloadOpen = null,
                opens = null,
                highs = null,
                lows = null,
                closes = null,
                vols = null,
                timestamps = null,
                firstCandleOpen = null,
                lastCandleOpen = null,
                candlesJson = null,
                metrics = emptyList(),
                news = emptyList()
            )
        }
    }

    private fun optFinite(root: JSONObject, key: String): Double? {
        if (!root.has(key) || root.isNull(key)) return null
        val v = root.optDouble(key, Double.NaN)
        return if (v.isFinite()) v else null
    }

    private fun parseMetrics(metricsArr: JSONArray?): List<Metric> {
        if (metricsArr == null || metricsArr.length() == 0) return emptyList()
        val out = ArrayList<Metric>(metricsArr.length())
        for (i in 0 until metricsArr.length()) {
            val m = metricsArr.optJSONObject(i) ?: continue
            val code = m.optString("code", "").uppercase()
            out.add(
                Metric(
                    code = code,
                    labelKo = m.optString("label_ko", code),
                    value = m.optString("value", "-"),
                    guideKo = m.optString("guide_ko", "")
                )
            )
        }
        return out
    }

    private fun parseNews(newsArr: JSONArray?): List<NewsItemUi> {
        if (newsArr == null) return emptyList()
        val parsed = ArrayList<NewsItemUi>(newsArr.length())
        for (i in 0 until newsArr.length()) {
            val n = newsArr.optJSONObject(i) ?: continue
            val title = n.optString("title", "").trim()
            if (title.isEmpty()) continue
            val pubTs = if (n.has("pub_ts") && !n.isNull("pub_ts")) n.optLong("pub_ts") else null
            parsed.add(
                NewsItemUi(
                    title = title,
                    pubDate = n.optString("pub_date", "").trim(),
                    summary = n.optString("summary", "").trim(),
                    link = n.optString("link", "").trim(),
                    source = n.optString("source", "").trim(),
                    pubTs = pubTs?.takeIf { it > 0L }
                )
            )
        }
        return parsed
    }
}
