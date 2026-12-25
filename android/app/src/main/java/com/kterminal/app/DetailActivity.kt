package com.kterminal.app

import android.annotation.SuppressLint

import android.graphics.Color
import android.graphics.Typeface
import android.content.Intent
import android.os.Bundle
import android.os.Debug
import android.os.Handler
import android.os.Looper
import android.text.Layout
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Executors

class DetailActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_SYMBOL = "extra_symbol"
        const val EXTRA_NAME_KO = "extra_name_ko"
        private const val ZOOM_STATUS_HINT = "드래그: 이동 · 길게: 수치 · 더블탭: 1×"
    }

    private val ioExecutor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    private lateinit var tvDetailName: TextView
    private lateinit var tvDetailSymbol: TextView
    private lateinit var tvDetailSession: TextView
    private lateinit var btnAlertDetail: TextView
    private var krwMode: Boolean = false
    private var usdKrw: Double = 0.0
    private var lastPrice: Double? = null
    private var lastCurrency: String = "USD" 
    private lateinit var tvDetailPrice: TextView
    private lateinit var tvDetailChange: TextView
    private lateinit var btnPinDetail: TextView
    private lateinit var candleChartView: CandleChartView
    private lateinit var btnDetailLens: TextView
    private lateinit var btnDetailVp: TextView
    private lateinit var detailLensBar: LinearLayout
    private lateinit var detailLensDivider: View
    private lateinit var tvDetailLensStance: TextView
    private lateinit var tvDetailLensSummary: TextView
    private lateinit var tvDetailLensMeta: TextView
    private lateinit var btnDetailLensSource: TextView
    private lateinit var btnDetailLensDetail: TextView
    private var detailLensPresets: List<ChartPreset> = emptyList()
    private var detailLensIndex: Int = -1
    private var initialLensOn: Boolean = false
    private lateinit var tvChartStatus: TextView
    private lateinit var tvOhlcOpen: TextView
    private lateinit var tvOhlcHigh: TextView
    private lateinit var tvOhlcLow: TextView
    private lateinit var tvOhlcPrev: TextView
    private lateinit var tvOhlcVol: TextView
    private lateinit var metricsGridContainer: LinearLayout
    private lateinit var tvSelectedMetricGuide: TextView
    private lateinit var newsContainer: LinearLayout
    private lateinit var tvDetailStatus: TextView
    private lateinit var rangeButtons: Map<String, TextView>

    private var symbol: String = "TSLA"
    private var currentRange: String = "1D"
    private var selectedMetricIndex = 0
    private val metricCells = mutableListOf<Pair<LinearLayout, View>>()
    private var detailVpOn = false
    private var detailVpSeq = 0
    private var detailCandlesJson: String? = null
    private var chartZoomed = false
    private var lastDetailStatusText = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_detail)

        symbol = intent.getStringExtra(EXTRA_SYMBOL) ?: "TSLA"
        val initialName = intent.getStringExtra(EXTRA_NAME_KO) ?: symbol
        currentRange = ChartSessionSync.fullscreenRange(
            intent.getStringExtra(ChartSessionSync.EXTRA_CHART_RANGE)
        )

        tvDetailName = findViewById(R.id.tvDetailName)
        tvDetailSymbol = findViewById(R.id.tvDetailSymbol)
        tvDetailSession = findViewById(R.id.tvDetailSession)
        btnAlertDetail = findViewById(R.id.btnAlertDetail)
        krwMode = intent.getBooleanExtra("krw_mode", false)
        usdKrw = intent.getDoubleExtra("usd_krw", 0.0)
        btnAlertDetail.setOnClickListener {
            AlertStore.showAlertDialog(this, symbol, tvDetailName.text.toString().ifEmpty { initialName }, lastPrice, lastCurrency) {
                updateAlertBtnLabel()
            }
        }
        updateAlertBtnLabel()
        tvDetailPrice = findViewById(R.id.tvDetailPrice)
        tvDetailChange = findViewById(R.id.tvDetailChange)
        btnPinDetail = findViewById(R.id.btnPinDetail)
        candleChartView = findViewById(R.id.candleChartView)
        candleChartView.setChartRange(currentRange)
        candleChartView.onZoomChanged = { zoomed ->
            chartZoomed = zoomed
            applyDetailStatusBar()
        }
        btnDetailLens = findViewById(R.id.btnDetailLens)
        btnDetailVp = findViewById(R.id.btnDetailVp)
        detailLensBar = findViewById(R.id.detailLensBar)
        detailLensDivider = findViewById(R.id.detailLensDivider)
        tvDetailLensStance = findViewById(R.id.tvDetailLensStance)
        tvDetailLensSummary = findViewById(R.id.tvDetailLensSummary)
        tvDetailLensMeta = findViewById(R.id.tvDetailLensMeta)
        btnDetailLensSource = findViewById(R.id.btnDetailLensSource)
        btnDetailLensDetail = findViewById(R.id.btnDetailLensDetail)
        initialLensOn = intent.getBooleanExtra("extra_lens_on", false)
        tvChartStatus = findViewById(R.id.tvChartStatus)
        tvOhlcOpen = findViewById(R.id.tvOhlcOpen)
        tvOhlcHigh = findViewById(R.id.tvOhlcHigh)
        tvOhlcLow = findViewById(R.id.tvOhlcLow)
        tvOhlcPrev = findViewById(R.id.tvOhlcPrev)
        tvOhlcVol = findViewById(R.id.tvOhlcVol)
        metricsGridContainer = findViewById(R.id.metricsGridContainer)
        tvSelectedMetricGuide = findViewById(R.id.tvSelectedMetricGuide)
        newsContainer = findViewById(R.id.newsContainer)
        tvDetailStatus = findViewById(R.id.tvDetailStatus)

        tvDetailName.text = initialName
        tvDetailSymbol.text = symbol

        findViewById<TextView>(R.id.btnBack).setOnClickListener { finish() }

        updatePinButton()
        btnPinDetail.setOnClickListener {
            WatchlistStore.toggle(this, symbol)
            updatePinButton()
        }

        rangeButtons = mapOf(
            "1D" to findViewById(R.id.btnRange1D),
            "1W" to findViewById(R.id.btnRange1W),
            "1M" to findViewById(R.id.btnRange1M),
            "3M" to findViewById(R.id.btnRange3M)
        )
        rangeButtons.forEach { (range, btn) ->
            btn.setOnClickListener {
                if (currentRange != range) {
                    currentRange = range
                    candleChartView.setChartRange(currentRange)
                    updateRangeButtons()
                    loadDetail()
                }
            }
        }
        updateRangeButtons()
        btnDetailLens.setOnClickListener { toggleDetailLens() }
        setupDetailVolumeProfile()
        val openDetailLensPopup = View.OnClickListener {
            val preset = detailLensPresets.getOrNull(detailLensIndex) ?: return@OnClickListener
            DetailPopup.showLensDetail(this, preset, lastCurrency)
        }
        detailLensBar.setOnClickListener(openDetailLensPopup)
        btnDetailLensDetail.setOnClickListener(openDetailLensPopup)
        btnDetailLensSource.setOnClickListener {
            val preset = detailLensPresets.getOrNull(detailLensIndex) ?: return@setOnClickListener
            if (preset.sourceUrl.isNotEmpty()) {
                try {
                    startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(preset.sourceUrl)))
                } catch (_: Exception) {
                }
            }
        }
        TraderLensStore.loadAsync(ioExecutor) {
            mainHandler.post {
                if (!isFinishing && !isDestroyed) {
                    refreshDetailLens()
                }
            }
        }
        loadDetail()
    }

    private fun refreshDetailLens() {
        detailLensPresets = TraderLensStore.presetsForSymbol(symbol)
        if (detailLensPresets.isEmpty()) {
            detailLensIndex = -1
            btnDetailLens.visibility = View.GONE
            detailLensBar.visibility = View.GONE
            detailLensDivider.visibility = View.GONE
            candleChartView.clearOverlayLevels()
            return
        }
        btnDetailLens.visibility = View.VISIBLE
        if (initialLensOn) {
            detailLensIndex = 0
            initialLensOn = false
        } else if (detailLensIndex >= detailLensPresets.size) {
            detailLensIndex = -1
        }
        applyDetailLensState()
    }

    private fun toggleDetailLens() {
        if (detailLensPresets.isEmpty()) return
        detailLensIndex = if (detailLensIndex + 1 >= detailLensPresets.size) -1 else detailLensIndex + 1
        applyDetailLensState()
    }

    private fun applyDetailLensState() {
        val activePreset = detailLensPresets.getOrNull(detailLensIndex)
        if (activePreset == null) {
            btnDetailLens.text = "렌즈"
            btnDetailLens.setBackgroundResource(R.drawable.bg_fn_key_off)
            btnDetailLens.setTextColor(ContextCompat.getColor(this, R.color.kt_text_body))
            detailLensBar.visibility = View.GONE
            detailLensDivider.visibility = View.GONE
            candleChartView.clearOverlayLevels()
        } else {
            btnDetailLens.text = if (detailLensPresets.size > 1) "렌즈 " + (detailLensIndex + 1) + "/" + detailLensPresets.size else "렌즈"
            btnDetailLens.setBackgroundResource(R.drawable.bg_fn_key_on)
            btnDetailLens.setTextColor(ContextCompat.getColor(this, R.color.kt_amber))
            candleChartView.setOverlayLevels(activePreset.levels)

            val (stanceText, stanceColor) = when (activePreset.stance.lowercase(java.util.Locale.US)) {
                "bull" -> "[강세]" to ContextCompat.getColor(this, R.color.kt_up)
                "bear" -> "[약세]" to ContextCompat.getColor(this, R.color.kt_down)
                else -> "[중립]" to ContextCompat.getColor(this, R.color.kt_text_secondary)
            }
            tvDetailLensStance.text = stanceText
            tvDetailLensStance.setTextColor(stanceColor)
            tvDetailLensSummary.text = activePreset.summaryKo
            val staleMark = if (activePreset.stale) " 지연" else ""
            tvDetailLensMeta.text = activePreset.authorHandle + " (D+" + activePreset.ageDays + staleMark + ")"
            detailLensBar.visibility = View.VISIBLE
            detailLensDivider.visibility = View.VISIBLE
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        ioExecutor.shutdownNow()
    }

    private fun updatePinButton() {
        val pinned = WatchlistStore.isPinned(this, symbol)
        btnPinDetail.text = if (pinned) "★ 고정됨" else "☆ 관심고정"
        btnPinDetail.setBackgroundResource(if (pinned) R.drawable.bg_fn_key_on else R.drawable.bg_toggle_off)
        btnPinDetail.setTextColor(
            ContextCompat.getColor(
                this,
                if (pinned) R.color.kt_amber else R.color.kt_text_body
            )
        )
    }

    private fun updateRangeButtons() {
        rangeButtons.forEach { (range, btn) ->
            val active = range == currentRange
            btn.setBackgroundResource(if (active) R.drawable.bg_fn_key_on else R.drawable.bg_fn_key_off)
            btn.setTextColor(
                ContextCompat.getColor(
                    this,
                    if (active) R.color.kt_amber else R.color.kt_text_body
                )
            )
        }
    }

    private fun loadDetail() {
        tvChartStatus.visibility = View.VISIBLE
        tvChartStatus.text = "차트 불러오는 중"
        val reqRange = currentRange
        detailVpSeq++
        ioExecutor.execute {
            val raw = try {
                CoreBridge.fetchDetailJson(symbol, reqRange)
            } catch (_: Throwable) {
                """{"ok":false,"error":"브리지 호출 오류"}"""
            }
            val candlesJson = VolumeProfilePrefs.extractCandlesJson(raw)
            mainHandler.post {
                if (isFinishing || isDestroyed) return@post
                if (currentRange == reqRange) {
                    applyDetailJson(raw)
                    detailCandlesJson = candlesJson
                    refreshDetailVolumeProfile()
                }
            }
        }
    }

    private fun applyDetailJson(raw: String) {
        try {
            val root = JSONObject(raw)
            val ok = root.optBoolean("ok", false)
            val quoteObj = root.optJSONObject("quote")
            var currency = ""

            if (quoteObj != null) {
                currency = quoteObj.optString("currency", "")
                val nameKo = quoteObj.optString("name_ko", symbol)
                val price = quoteObj.optDouble("price", 0.0)
                val change = quoteObj.optDouble("change", 0.0)
                val changePct = quoteObj.optDouble("change_pct", 0.0)

                tvDetailName.text = nameKo
                tvDetailSymbol.text = quoteObj.optString("symbol", symbol)
                lastPrice = price
                lastCurrency = currency
                val sess = quoteObj.optString("session", "")
                if (sess.isNotEmpty() && sess != "null") {
                    tvDetailSession.text = sess
                    tvDetailSession.visibility = View.VISIBLE
                } else {
                    tvDetailSession.visibility = View.GONE
                }
                tvDetailPrice.text = Formatters.formatPriceDisplay(price, currency, krwMode, usdKrw)
                tvDetailChange.text = Formatters.formatChangeFullDisplay(change, changePct, currency, krwMode, usdKrw)
                tvDetailChange.setTextColor(Formatters.changeColor(this, changePct))
            }

            val rawPrevClose = if (root.has("prev_close") && !root.isNull("prev_close")) {
                root.optDouble("prev_close")
            } else null
            val quotePrice = quoteObj?.optDouble("price", Double.NaN)?.takeIf { it.isFinite() }
            val quoteChange = if (quoteObj != null && quoteObj.has("change") && !quoteObj.isNull("change")) {
                quoteObj.optDouble("change")
            } else null
            val prevClose = ChartSessionSync.resolvePrevClose(rawPrevClose, quotePrice, quoteChange)

            val vol = if (root.has("volume") && !root.isNull("volume")) {
                root.optLong("volume", 0L)
            } else null

            tvOhlcHigh.text = formatOptNum(root, "day_high", currency)
            tvOhlcLow.text = formatOptNum(root, "day_low", currency)
            tvOhlcPrev.text = prevClose?.let { Formatters.formatPrice(it, currency) } ?: "-"
            tvOhlcVol.text = Formatters.formatVolumeCompact(vol, currency, symbol).ifEmpty { "-" }

            val payloadOpen = if (root.has("open") && !root.isNull("open")) {
                root.optDouble("open")
            } else null
            var firstCandleOpen: Double? = null
            var lastCandleOpen: Double? = null

            val candlesArr = root.optJSONArray("candles")
            if (candlesArr != null && candlesArr.length() >= 2) {
                val n = candlesArr.length()
                val opens = DoubleArray(n)
                val highs = DoubleArray(n)
                val lows = DoubleArray(n)
                val closes = DoubleArray(n)
                val vols = LongArray(n)
                val timestamps = LongArray(n)
                for (i in 0 until n) {
                    val c = candlesArr.optJSONObject(i) ?: continue
                    opens[i] = c.optDouble("open", 0.0)
                    highs[i] = c.optDouble("high", 0.0)
                    lows[i] = c.optDouble("low", 0.0)
                    closes[i] = c.optDouble("close", 0.0)
                    vols[i] = c.optLong("volume", 0L)
                    timestamps[i] = c.optLong("ts", 0L)
                }
                firstCandleOpen = opens.firstOrNull { it.isFinite() && it > 0.0 }
                lastCandleOpen = opens.lastOrNull { it.isFinite() && it > 0.0 }
                tvChartStatus.visibility = View.GONE
                candleChartView.setChartRange(currentRange)
                candleChartView.setCandles(opens, highs, lows, closes, vols, prevClose, currency, timestamps)
            } else {
                val pointsArr = root.optJSONArray("points")
                if (pointsArr != null && pointsArr.length() >= 2) {
                    val n = pointsArr.length()
                    val vals = DoubleArray(n) { i -> pointsArr.optJSONObject(i)?.optDouble("close", 0.0) ?: 0.0 }
                    val zeros = LongArray(n)
                    val pointTs = LongArray(n) { i -> pointsArr.optJSONObject(i)?.optLong("ts", 0L) ?: 0L }
                    firstCandleOpen = vals.firstOrNull { it.isFinite() && it > 0.0 }
                    lastCandleOpen = vals.lastOrNull { it.isFinite() && it > 0.0 }
                    tvChartStatus.visibility = View.GONE
                    candleChartView.setChartRange(currentRange)
                    candleChartView.setCandles(vals, vals, vals, vals, zeros, prevClose, currency, pointTs)
                } else {
                    tvChartStatus.visibility = View.VISIBLE
                    tvChartStatus.text = if (ok) "차트 데이터 부족" else root.optString("error", "조회 실패")
                }
            }
            val sessionOpen = ChartSessionSync.resolveSessionOpen(
                currentRange, payloadOpen, firstCandleOpen, lastCandleOpen, quotePrice
            )
            tvOhlcOpen.text = sessionOpen?.let { Formatters.formatPrice(it, currency) } ?: "-"

            renderMetricsGrid(root.optJSONArray("metrics"))
            renderRelatedNews(root.optJSONArray("news"))

            val ramMb = (Debug.getPss() / 1024L).coerceAtLeast(1L)
            lastDetailStatusText = "| $symbol ($currentRange) | GP / DES / CN | RAM ${ramMb}MB | K-TERMINAL v${BuildConfig.VERSION_NAME}"
            applyDetailStatusBar()
        } catch (_: Exception) {
            tvChartStatus.visibility = View.VISIBLE
            tvChartStatus.text = "상세 데이터 파싱 오류"
        }
    }

    private fun renderMetricsGrid(metricsArr: JSONArray?) {
        metricsGridContainer.removeAllViews()
        metricCells.clear()
        if (metricsArr == null || metricsArr.length() == 0) return

        val dp = resources.displayMetrics.density
        val dividerColor = ContextCompat.getColor(this, R.color.kt_divider)
        val labelColor = ContextCompat.getColor(this, R.color.kt_text_secondary)
        val valueColor = ContextCompat.getColor(this, R.color.kt_text_primary)

        val items = mutableListOf<Triple<String, String, String>>()
        for (i in 0 until metricsArr.length()) {
            val m = metricsArr.optJSONObject(i) ?: continue
            val code = m.optString("code", "").uppercase()
            val label = m.optString("label_ko", code)
            val rawVal = m.optString("value", "-")
            val value = if (code == "MCAP") {
                Formatters.formatMarketCapDisplay(rawVal, lastCurrency, krwMode, usdKrw)
            } else {
                rawVal
            }
            val guide = m.optString("guide_ko", "")
            items.add(Triple(label, value, guide))
        }

        if (selectedMetricIndex >= items.size) selectedMetricIndex = 0

        var idx = 0
        while (idx < items.size) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            }

            for (col in 0..1) {
                val cellIndex = idx + col
                if (col == 1) {
                    val vDiv = View(this).apply {
                        layoutParams = LinearLayout.LayoutParams(1, LinearLayout.LayoutParams.MATCH_PARENT)
                        setBackgroundColor(dividerColor)
                    }
                    row.addView(vDiv)
                }

                val cellOuter = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    isClickable = cellIndex < items.size
                    isFocusable = cellIndex < items.size
                }

                val accentBar = View(this).apply {
                    layoutParams = LinearLayout.LayoutParams((3 * dp).toInt(), LinearLayout.LayoutParams.MATCH_PARENT)
                    setBackgroundColor(Color.TRANSPARENT)
                }
                cellOuter.addView(accentBar)

                val cellBody = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    setPadding((8 * dp).toInt(), (7 * dp).toInt(), (8 * dp).toInt(), (7 * dp).toInt())
                }

                if (cellIndex < items.size) {
                    val (label, value, _) = items[cellIndex]
                    val tvLabel = TextView(this).apply {
                        text = label
                        setTextColor(labelColor)
                        textSize = 11f
                        maxLines = 1
                    }
                    val tvValue = TextView(this).apply {
                        text = value
                        setTextColor(valueColor)
                        textSize = 13f
                        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                        maxLines = 1
                        setPadding(0, (2 * dp).toInt(), 0, 0)
                    }
                    cellBody.addView(tvLabel)
                    cellBody.addView(tvValue)
                    cellOuter.setOnClickListener {
                        selectedMetricIndex = cellIndex
                        updateMetricSelection(items)
                    }
                    metricCells.add(cellOuter to accentBar)
                }
                cellOuter.addView(cellBody)
                row.addView(cellOuter)
            }

            metricsGridContainer.addView(row)
            val hDiv = View(this).apply {
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1)
                setBackgroundColor(dividerColor)
            }
            metricsGridContainer.addView(hDiv)
            idx += 2
        }

        updateMetricSelection(items)
    }

    private fun updateMetricSelection(items: List<Triple<String, String, String>>) {
        val surfaceColor = ContextCompat.getColor(this, R.color.kt_surface)
        val panelColor = ContextCompat.getColor(this, R.color.kt_panel)
        val amberColor = ContextCompat.getColor(this, R.color.kt_amber)
        for (i in metricCells.indices) {
            val (cell, bar) = metricCells[i]
            val selected = i == selectedMetricIndex
            cell.setBackgroundColor(if (selected) surfaceColor else panelColor)
            bar.setBackgroundColor(if (selected) amberColor else Color.TRANSPARENT)
        }
        val sel = items.getOrNull(selectedMetricIndex) ?: return
        tvSelectedMetricGuide.text = "${sel.first}  ${sel.third}"
    }

    @SuppressLint("WrongConstant")
    private fun renderRelatedNews(newsArr: JSONArray?) {
        newsContainer.removeAllViews()
        val dp = resources.displayMetrics.density
        val dividerColor = ContextCompat.getColor(this, R.color.kt_divider)
        val amberColor = ContextCompat.getColor(this, R.color.kt_amber)
        val bodyColor = ContextCompat.getColor(this, R.color.kt_text_body)
        val subColor = ContextCompat.getColor(this, R.color.kt_text_secondary)

        val parsed = ArrayList<NewsItemUi>(newsArr?.length() ?: 0)
        if (newsArr != null) {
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
        }
        val items = NewsHeadline.dedup(parsed)
        if (items.isEmpty()) {
            val emptyTv = TextView(this).apply {
                text = "관련 최신 뉴스가 없습니다"
                setTextColor(subColor)
                textSize = 12f
                setPadding((10 * dp).toInt(), (10 * dp).toInt(), (10 * dp).toInt(), (10 * dp).toInt())
            }
            newsContainer.addView(emptyTv)
            return
        }

        val count = items.size.coerceAtMost(5)
        val nowMs = System.currentTimeMillis()
        for (i in 0 until count) {
            val newsUi = items[i]
            val title = newsUi.title
            val pubDate = newsUi.pubDate

            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.TOP
                setPadding((8 * dp).toInt(), (6 * dp).toInt(), (8 * dp).toInt(), (6 * dp).toInt())
            }

            val tvTime = TextView(this).apply {
                text = NewsHeadline.formatListTime(newsUi.pubTs, pubDate, nowMs)
                setTextColor(amberColor)
                textSize = 10.5f
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                setPadding(0, (1 * dp).toInt(), (6 * dp).toInt(), 0)
            }
            val tvTitle = TextView(this).apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                text = title
                setTextColor(bodyColor)
                textSize = 12f
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
                breakStrategy = Layout.BREAK_STRATEGY_BALANCED
                hyphenationFrequency = Layout.HYPHENATION_FREQUENCY_NONE
            }
            row.addView(tvTime)
            row.addView(tvTitle)
            row.isClickable = true
            row.setOnClickListener { DetailPopup.showNewsDetail(this, newsUi) }
            newsContainer.addView(row)

            if (i < count - 1) {
                val div = View(this).apply {
                    layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1)
                    setBackgroundColor(dividerColor)
                }
                newsContainer.addView(div)
            }
        }
    }

    private fun applyDetailStatusBar() {
        tvDetailStatus.text = if (chartZoomed) {
            ZOOM_STATUS_HINT
        } else {
            lastDetailStatusText.ifEmpty { tvDetailStatus.text }
        }
    }

    private fun formatOptNum(root: JSONObject, key: String, currency: String): String {
        return if (root.has(key) && !root.isNull(key)) {
            Formatters.formatPrice(root.optDouble(key), currency)
        } else {
            "-"
        }
    }

    private fun updateAlertBtnLabel() {
        val cnt = AlertStore.loadRules(this).count { it.symbol.equals(symbol, ignoreCase = true) }
        btnAlertDetail.text = if (cnt > 0) "ALRT($cnt)" else "ALRT"
        // v1.2.1 CDO: 비활성 ALRT는 중립 테두리(#2F3336), 경보 설정 시에만 앰버
        btnAlertDetail.setBackgroundResource(if (cnt > 0) R.drawable.bg_fn_key_on else R.drawable.bg_fn_key_off)
    }

    override fun onResume() {
        super.onResume()
        val prefsOn = VolumeProfilePrefs.isOn(this)
        if (ChartSessionSync.vpNeedsRefresh(detailVpOn, prefsOn)) {
            detailVpOn = prefsOn
            updateDetailVpChip()
            refreshDetailVolumeProfile()
        }
    }

    private fun setupDetailVolumeProfile() {
        detailVpOn = VolumeProfilePrefs.isOn(this)
        btnDetailVp.setOnClickListener {
            detailVpOn = !detailVpOn
            VolumeProfilePrefs.setOn(this, detailVpOn)
            updateDetailVpChip()
            refreshDetailVolumeProfile()
        }
        updateDetailVpChip()
    }

    private fun updateDetailVpChip() {
        btnDetailVp.setBackgroundResource(if (detailVpOn) R.drawable.bg_fn_key_on else R.drawable.bg_fn_key_off)
        btnDetailVp.setTextColor(
            ContextCompat.getColor(this, if (detailVpOn) R.color.kt_amber else R.color.kt_text_body)
        )
    }

    /** 토글 OFF면 FFI·그리기를 건너뛴다. 계산은 백그라운드에서만 수행. */
    private fun refreshDetailVolumeProfile() {
        if (!detailVpOn) {
            detailVpSeq++
            candleChartView.clearVolumeProfile()
            return
        }
        val json = detailCandlesJson
        if (json.isNullOrEmpty()) {
            candleChartView.clearVolumeProfile()
            return
        }
        val seq = ++detailVpSeq
        val reqRange = currentRange
        ioExecutor.execute {
            val profile = VolumeProfilePrefs.compute(json)
            mainHandler.post {
                if (isFinishing || isDestroyed) return@post
                if (seq != detailVpSeq || !detailVpOn) return@post
                if (reqRange != currentRange) return@post
                if (json != detailCandlesJson) return@post
                if (profile.ok && profile.count > 0) {
                    candleChartView.setVolumeProfile(
                        profile.lows,
                        profile.highs,
                        profile.ratios,
                        profile.count,
                        profile.pocIndex,
                        profile.pocPrice
                    )
                } else {
                    candleChartView.clearVolumeProfile()
                }
            }
        }
    }
}
