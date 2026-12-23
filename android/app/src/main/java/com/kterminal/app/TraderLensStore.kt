package com.kterminal.app

import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicBoolean

data class PriceLevel(
    val price: Double,
    val label: String,
    val kind: String
)

data class ChartPreset(
    val id: String,
    val ticker: String,
    val normalizedTicker: String,
    val stance: String,
    val titleKo: String,
    val summaryKo: String,
    val indicators: List<String>,
    val levels: List<PriceLevel>,
    val authorHandle: String,
    val authorName: String = "",
    val postedAtKst: String,
    val sourceUrl: String,
    val ageDays: Int,
    val stale: Boolean
)

object TraderLensStore {
    @Volatile
    private var cachedPresets: List<ChartPreset> = emptyList()

    @Volatile
    private var loaded: Boolean = false

    /** v1.4.0 프리셋 updated_at 표시 문구 (예: 업데이트 12/21 10:47 KST) */
    @Volatile
    var updatedLabel: String = ""
        private set

    fun localizeIndicators(items: List<String>): List<String> {
        if (items.isEmpty()) return items
        return try {
            val arr = org.json.JSONArray(CoreBridge.localizeIndicatorsJson(org.json.JSONArray(items).toString()))
            List(arr.length()) { i -> arr.optString(i, items.getOrElse(i) { "" }) }
        } catch (_: Throwable) {
            items
        }
    }

    private val loading = AtomicBoolean(false)

    fun normalizeTicker(raw: String): String {
        val s = raw.trim().uppercase(Locale.US)
        return when {
            s.startsWith("KRW-") -> s.removePrefix("KRW-")
            s.endsWith("-USD") -> s.removeSuffix("-USD")
            s.endsWith("USDT") && s.length > 4 -> s.removeSuffix("USDT")
            s.endsWith(".KS") -> s.removeSuffix(".KS")
            s.endsWith(".KQ") -> s.removeSuffix(".KQ")
            else -> s
        }
    }

    fun presetsForSymbol(symbol: String): List<ChartPreset> {
        val norm = normalizeTicker(symbol)
        if (norm.isEmpty()) return emptyList()
        return cachedPresets.filter { it.normalizedTicker == norm }
    }

    fun isLoaded(): Boolean = loaded

    fun loadAsync(executor: Executor, onLoaded: () -> Unit) {
        if (loaded) {
            onLoaded()
            return
        }
        if (!loading.compareAndSet(false, true)) return
        executor.execute {
            try {
                val raw = CoreBridge.getPresetFeedJson()
                cachedPresets = parseFeedJson(raw)
                updatedLabel = try {
                    CoreBridge.formatPresetUpdatedLabel(JSONObject(raw).optString("updated_at", ""))
                } catch (_: Throwable) {
                    ""
                }
                loaded = true
            } catch (_: Throwable) {
                // Keep empty or previous cache without crashing
            } finally {
                loading.set(false)
                onLoaded()
            }
        }
    }

    fun parseFeedJson(raw: String): List<ChartPreset> {
        val root = JSONObject(raw)
        val arr = root.optJSONArray("presets") ?: return emptyList()
        val out = ArrayList<ChartPreset>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val ticker = obj.optString("ticker", "")
            val norm = obj.optString("normalized_ticker", "").ifEmpty { normalizeTicker(ticker) }
            val indArr = obj.optJSONArray("indicators")
            val indicators = ArrayList<String>(indArr?.length() ?: 0)
            if (indArr != null) {
                for (j in 0 until indArr.length()) {
                    val v = indArr.optString(j, "")
                    if (v.isNotEmpty()) indicators.add(v)
                }
            }
            val lvlArr = obj.optJSONArray("levels")
            val levels = ArrayList<PriceLevel>(lvlArr?.length() ?: 0)
            if (lvlArr != null) {
                for (j in 0 until lvlArr.length()) {
                    val lo = lvlArr.optJSONObject(j) ?: continue
                    val price = lo.optDouble("price", Double.NaN)
                    if (price.isNaN() || price <= 0.0) continue
                    levels.add(
                        PriceLevel(
                            price = price,
                            label = lo.optString("label", ""),
                            kind = lo.optString("kind", "resistance")
                        )
                    )
                }
            }
            out.add(
                ChartPreset(
                    id = obj.optString("id", ""),
                    ticker = ticker,
                    normalizedTicker = norm,
                    stance = obj.optString("stance", "neutral"),
                    titleKo = obj.optString("title_ko", ""),
                    summaryKo = obj.optString("summary_ko", ""),
                    indicators = indicators,
                    levels = levels,
                    authorHandle = obj.optString("author_handle", ""),
                    authorName = obj.optString("author_name", ""),
                    postedAtKst = obj.optString("posted_at_kst", ""),
                    sourceUrl = obj.optString("source_url", ""),
                    ageDays = obj.optInt("age_days", 0),
                    stale = obj.optBoolean("stale", false)
                )
            )
        }
        return out
    }
}

