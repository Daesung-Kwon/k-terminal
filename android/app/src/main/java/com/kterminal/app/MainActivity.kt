package com.kterminal.app

import android.annotation.SuppressLint

import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.os.Debug
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.Layout
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DividerItemDecoration
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

class MainActivity : AppCompatActivity() {

    private enum class WeiMode { ALL, US, KR, FX, THEME }
    private enum class MacroMode { FX, ECO }
    private enum class NewsMode { ALL, SYMBOL }

    private data class ParsedBoardData(
        val ok: Boolean,
        val err: String?,
        val usSessionCode: String,
        val usSessionKo: String,
        val usdKrwRate: Double,
        val themes: List<ThemeSummaryUi>,
        val ecoEvents: List<EcoEventUi>,
        val us: List<QuoteItem>,
        val kr: List<QuoteItem>,
        val macroCrypto: List<QuoteItem>,
        val headlines: List<NewsItemUi>,
        val ramMb: Long = 0L,
        val parseError: Boolean = false
    )

    private data class ParsedDetailData(
        val ok: Boolean,
        val err: String?,
        val symbol: String?,
        val nameKo: String?,
        val currency: String,
        val price: Double?,
        val changePct: Double?,
        val prevClose: Double?,
        val opens: DoubleArray?,
        val highs: DoubleArray?,
        val lows: DoubleArray?,
        val closes: DoubleArray?,
        val vols: LongArray?,
        val per: String,
        val pbr: String,
        val mcap: String,
        val range52: String,
        val news: List<NewsItemUi>,
        val parseError: Boolean = false
    )

    private class FxCellHolder(
        val cell: LinearLayout,
        val bar: View,
        val tvName: TextView,
        val tvPrice: TextView,
        val tvPct: TextView,
        var boundSymbol: String = "",
        var boundNameKo: String = ""
    )

    private class EcoRowHolder(
        val row: LinearLayout,
        val divider: View,
        val tvDday: TextView,
        val tvDate: TextView,
        val tvTitle: TextView,
        val tvImp: TextView
    )

    private class NewsRowHolder(
        val row: LinearLayout,
        val divider: View,
        val tvTime: TextView,
        val tvTag: TextView,
        val tvHeadline: TextView
    )

    private class ThemeChipHolder(
        val chip: TextView,
        var themeId: String = ""
    )

    private val ioExecutor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.KOREA)
    private val hhmmFmt = SimpleDateFormat("HH:mm", Locale.KOREA)
    private val boardLoading = AtomicBoolean(false)

    private var colorDivider = 0
    private var colorPanel = 0
    private var colorSurface = 0
    private var colorAmber = 0
    private var colorBody = 0
    private var colorPrimary = 0
    private var colorSecondary = 0
    private var colorUp = 0

    private val fxCellHolders = ArrayList<FxCellHolder>(10)
    private val ecoRowHolders = ArrayList<EcoRowHolder>(6)
    private var ecoEmptyView: TextView? = null
    private val newsRowHolders = ArrayList<NewsRowHolder>(6)
    private var newsEmptyView: TextView? = null
    private val themeChipHolders = ArrayList<ThemeChipHolder>(6)

    private lateinit var etCommand: EditText
    private lateinit var btnGo: TextView
    private lateinit var btnKrwMode: TextView
    private lateinit var btnAutoRefresh: TextView
    private lateinit var alertBanner: LinearLayout
    private lateinit var tvAlertBannerText: TextView
    private lateinit var btnAlertDismiss: TextView
    private lateinit var btnFnAlert: TextView
    private lateinit var btnWeiAll: TextView
    private lateinit var btnWeiUs: TextView
    private lateinit var btnWeiKr: TextView
    private lateinit var btnWeiTheme: TextView
    private lateinit var themeBarWrapper: LinearLayout
    private lateinit var themeBarContainer: LinearLayout
    private lateinit var btnMacroFx: TextView
    private lateinit var btnMacroEco: TextView
    private lateinit var ecoCalendarScroll: android.widget.ScrollView
    private lateinit var ecoCalendarContainer: LinearLayout
    private lateinit var tvGpSession: TextView
    private lateinit var btnKeepAwake: TextView
    private lateinit var btnNightDim: TextView
    private lateinit var btnHelp: TextView
    private lateinit var tvMacroHeaderCode: TextView
    private lateinit var tvMacroHeaderSub: TextView
    private lateinit var quickCardOverlay: FrameLayout
    private lateinit var cbQuickDontShow: CheckBox
    private lateinit var btnQuickStart: TextView
    private lateinit var helpModalOverlay: FrameLayout
    private lateinit var btnHelpClose: TextView

    private lateinit var btnF1Wei: TextView
    private lateinit var btnF2Us: TextView
    private lateinit var btnF3Kr: TextView
    private lateinit var btnF4Fx: TextView
    private lateinit var btnF5Gp: TextView
    private lateinit var btnF6Des: TextView
    private lateinit var btnFnPin: TextView

    private lateinit var tvWeiSubtitle: TextView
    private lateinit var rvWei: RecyclerView
    private lateinit var fxMatrixContainer: LinearLayout

    private lateinit var tvGpName: TextView
    private lateinit var tvGpSymbol: TextView
    private lateinit var tvGpPrice: TextView
    private lateinit var tvGpChange: TextView
    private lateinit var btnOpenFullscreen: TextView
    private lateinit var gpCandleChart: CandleChartView
    private lateinit var tvGpStatus: TextView
    private lateinit var tvDesPer: TextView
    private lateinit var tvDesPbr: TextView
    private lateinit var tvDesMcap: TextView
    private lateinit var tvDes52w: TextView
    private lateinit var gpRangeButtons: Map<String, TextView>

    private lateinit var btnNewsAll: TextView
    private lateinit var btnNewsSymbol: TextView
    private lateinit var newsWireContainer: LinearLayout

    private lateinit var searchPanel: LinearLayout
    private lateinit var rvSearchResults: RecyclerView
    private lateinit var tvStatusBadge: TextView
    private lateinit var tvStatusState: TextView
    private lateinit var tvUpdatedAt: TextView
    private lateinit var nightDimOverlay: View

    private lateinit var weiAdapter: QuoteAdapter
    private lateinit var searchAdapter: SearchResultAdapter

    private var krwModeOn = false
    private var usdKrwRate = 0.0
    private var usSessionCode = "CLOSED"
    private var usSessionKo = "휴장"
    private var macroMode = MacroMode.FX
    private var selectedThemeId = "ai_semi"
    private var themesList: List<ThemeSummaryUi> = emptyList()
    private var ecoEventsList: List<EcoEventUi> = emptyList()
    private var lastEcoRenderedKey: String = ""
    private var lastNewsRenderedKey: String = ""
    private var lastFxRenderedKey: String = ""
    private var lastThemeRenderedKey: String = ""
    private var lastChartRenderedKey: String = ""
    private var lastDetailSymbol: String = ""
    private var lastDetailRange: String = ""
    private var lastDetailFetchMs: Long = 0L
    private var autoRefreshOn = true
    private var keepAwakeOn = false
    private var nightDimOn = false

    private var weiMode = WeiMode.ALL
    private var newsMode = NewsMode.ALL
    private var selectedSymbol = "TSLA"
    private var selectedNameKo = "테슬라"
    private var gpRange = "1D"
    private var detailRequestSeq = 0L

    private var usQuotes: List<QuoteItem> = emptyList()
    private var krQuotes: List<QuoteItem> = emptyList()
    private var macroQuotes: List<QuoteItem> = emptyList()
    private val allQuotesBySymbol = linkedMapOf<String, QuoteItem>()
    private var marketHeadlines: List<NewsItemUi> = emptyList()
    private var symbolHeadlines: List<NewsItemUi> = emptyList()

    private val refreshRunnable = object : Runnable {
        override fun run() {
            if (autoRefreshOn) {
                loadBoards()
                mainHandler.postDelayed(this, 30_000L)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        etCommand = findViewById(R.id.etCommand)
        btnGo = findViewById(R.id.btnGo)
        btnKrwMode = findViewById(R.id.btnKrwMode)
        btnAutoRefresh = findViewById(R.id.btnAutoRefresh)
        alertBanner = findViewById(R.id.alertBanner)
        tvAlertBannerText = findViewById(R.id.tvAlertBannerText)
        btnAlertDismiss = findViewById(R.id.btnAlertDismiss)
        btnFnAlert = findViewById(R.id.btnFnAlert)
        btnWeiAll = findViewById(R.id.btnWeiAll)
        btnWeiUs = findViewById(R.id.btnWeiUs)
        btnWeiKr = findViewById(R.id.btnWeiKr)
        btnWeiTheme = findViewById(R.id.btnWeiTheme)
        themeBarWrapper = findViewById(R.id.themeBarWrapper)
        themeBarContainer = findViewById(R.id.themeBarContainer)
        btnMacroFx = findViewById(R.id.btnMacroFx)
        btnMacroEco = findViewById(R.id.btnMacroEco)
        ecoCalendarScroll = findViewById(R.id.ecoCalendarScroll)
        ecoCalendarContainer = findViewById(R.id.ecoCalendarContainer)
        tvGpSession = findViewById(R.id.tvGpSession)
        btnKeepAwake = findViewById(R.id.btnKeepAwake)
        btnNightDim = findViewById(R.id.btnNightDim)

        btnF1Wei = findViewById(R.id.btnF1Wei)
        btnF2Us = findViewById(R.id.btnF2Us)
        btnF3Kr = findViewById(R.id.btnF3Kr)
        btnF4Fx = findViewById(R.id.btnF4Fx)
        btnF5Gp = findViewById(R.id.btnF5Gp)
        btnF6Des = findViewById(R.id.btnF6Des)
        btnFnPin = findViewById(R.id.btnFnPin)

        tvWeiSubtitle = findViewById(R.id.tvWeiSubtitle)
        rvWei = findViewById(R.id.rvWei)
        fxMatrixContainer = findViewById(R.id.fxMatrixContainer)

        tvGpName = findViewById(R.id.tvGpName)
        tvGpSymbol = findViewById(R.id.tvGpSymbol)
        tvGpPrice = findViewById(R.id.tvGpPrice)
        tvGpChange = findViewById(R.id.tvGpChange)
        btnOpenFullscreen = findViewById(R.id.btnOpenFullscreen)
        gpCandleChart = findViewById(R.id.gpCandleChart)
        tvGpStatus = findViewById(R.id.tvGpStatus)
        tvDesPer = findViewById(R.id.tvDesPer)
        tvDesPbr = findViewById(R.id.tvDesPbr)
        tvDesMcap = findViewById(R.id.tvDesMcap)
        tvDes52w = findViewById(R.id.tvDes52w)

        btnNewsAll = findViewById(R.id.btnNewsAll)
        btnNewsSymbol = findViewById(R.id.btnNewsSymbol)
        newsWireContainer = findViewById(R.id.newsWireContainer)

        searchPanel = findViewById(R.id.searchPanel)
        rvSearchResults = findViewById(R.id.rvSearchResults)
        tvStatusBadge = findViewById(R.id.tvStatusBadge)
        tvStatusState = findViewById(R.id.tvStatusState)
        tvUpdatedAt = findViewById(R.id.tvUpdatedAt)
        nightDimOverlay = findViewById(R.id.nightDimOverlay)
        btnHelp = findViewById(R.id.btnHelp)
        tvMacroHeaderCode = findViewById(R.id.tvMacroHeaderCode)
        tvMacroHeaderSub = findViewById(R.id.tvMacroHeaderSub)
        quickCardOverlay = findViewById(R.id.quickCardOverlay)
        cbQuickDontShow = findViewById(R.id.cbQuickDontShow)
        btnQuickStart = findViewById(R.id.btnQuickStart)
        helpModalOverlay = findViewById(R.id.helpModalOverlay)
        btnHelpClose = findViewById(R.id.btnHelpClose)

        colorDivider = ContextCompat.getColor(this, R.color.kt_divider)
        colorPanel = ContextCompat.getColor(this, R.color.kt_panel)
        colorSurface = ContextCompat.getColor(this, R.color.kt_surface)
        colorAmber = ContextCompat.getColor(this, R.color.kt_amber)
        colorBody = ContextCompat.getColor(this, R.color.kt_text_body)
        colorPrimary = ContextCompat.getColor(this, R.color.kt_text_primary)
        colorSecondary = ContextCompat.getColor(this, R.color.kt_text_secondary)
        colorUp = ContextCompat.getColor(this, R.color.kt_up)

        initFxMatrixPool()
        initEcoCalendarPool()
        initNewsWirePool()
        initThemeBarPool()

        weiAdapter = QuoteAdapter(
            isPinnedFn = { WatchlistStore.isPinned(this, it) },
            onSingleTap = { q -> selectSymbol(q.symbol, q.nameKo) },
            onDoubleTap = { q ->
                selectSymbol(q.symbol, q.nameKo)
                openDetail(q.symbol, q.nameKo)
            },
            onTogglePin = { q ->
                WatchlistStore.toggle(this, q.symbol)
                if (weiAdapter.itemCount > 0) weiAdapter.notifyItemRangeChanged(0, weiAdapter.itemCount)
                updateFnPinButton()
            }
        )
        rvWei.apply {
            setHasFixedSize(true)
            itemAnimator = null
            layoutManager = LinearLayoutManager(this@MainActivity)
            adapter = weiAdapter
            addItemDecoration(DividerItemDecoration(this@MainActivity, DividerItemDecoration.VERTICAL))
        }

        searchAdapter = SearchResultAdapter(
            isPinnedFn = { WatchlistStore.isPinned(this, it) },
            onSelect = { item ->
                etCommand.setText("")
                searchPanel.visibility = View.GONE
                hideKeyboard()
                selectSymbol(item.symbol, item.nameKo)
            },
            onTogglePin = { item ->
                WatchlistStore.toggle(this, item.symbol)
                weiAdapter.notifyDataSetChanged()
                searchAdapter.notifyDataSetChanged()
                updateFnPinButton()
            }
        )
        rvSearchResults.apply {
            setHasFixedSize(true)
            itemAnimator = null
            layoutManager = LinearLayoutManager(this@MainActivity)
            adapter = searchAdapter
        }

        setupToggles()
        setupCommandBar()
        setupFunctionKeys()
        setupGpPanel()
        setupNewsToggle()
        setupV10Controls()
        setupBeginnerGuideModals()
        applyInitialIntentExtras()
        updateFunctionKeyHighlight()
        updateFnPinButton()
        maybeShowFirstRunQuickCard()
    }

    override fun onResume() {
        super.onResume()
        weiAdapter.notifyDataSetChanged()
        updateFnPinButton()
        loadBoards()
        mainHandler.removeCallbacks(refreshRunnable)
        if (autoRefreshOn) {
            mainHandler.postDelayed(refreshRunnable, 30_000L)
        }
    }

    override fun onPause() {
        super.onPause()
        mainHandler.removeCallbacks(refreshRunnable)
    }

    override fun onDestroy() {
        super.onDestroy()
        ioExecutor.shutdownNow()
    }

    private fun setupToggles() {
        applyToggleStyle(btnKrwMode, krwModeOn)
        btnKrwMode.setOnClickListener {
            krwModeOn = !krwModeOn
            applyToggleStyle(btnKrwMode, krwModeOn)
            onKrwModeChanged()
        }
        applyToggleStyle(btnAutoRefresh, autoRefreshOn)
        applyToggleStyle(btnKeepAwake, keepAwakeOn)
        applyToggleStyle(btnNightDim, nightDimOn)

        btnAutoRefresh.setOnClickListener {
            autoRefreshOn = !autoRefreshOn
            applyToggleStyle(btnAutoRefresh, autoRefreshOn)
            mainHandler.removeCallbacks(refreshRunnable)
            if (autoRefreshOn) {
                loadBoards()
                mainHandler.postDelayed(refreshRunnable, 30_000L)
            }
        }

        btnKeepAwake.setOnClickListener {
            keepAwakeOn = !keepAwakeOn
            applyToggleStyle(btnKeepAwake, keepAwakeOn)
            if (keepAwakeOn) {
                window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            } else {
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }

        btnNightDim.setOnClickListener {
            nightDimOn = !nightDimOn
            applyToggleStyle(btnNightDim, nightDimOn)
            nightDimOverlay.visibility = if (nightDimOn) View.VISIBLE else View.GONE
            val lp = window.attributes
            lp.screenBrightness = if (nightDimOn) 0.15f else -1.0f
            window.attributes = lp
        }
    }

    private fun applyToggleStyle(view: TextView, isOn: Boolean) {
        view.setBackgroundResource(if (isOn) R.drawable.bg_toggle_on else R.drawable.bg_toggle_off)
        view.setTextColor(
            ContextCompat.getColor(
                this,
                if (isOn) R.color.kt_toggle_on_text else R.color.kt_text_body
            )
        )
    }

    private fun setupCommandBar() {
        btnGo.setOnClickListener { executeCommand(etCommand.text.toString()) }

        etCommand.setOnEditorActionListener { _, actionId, event ->
            if (actionId == EditorInfo.IME_ACTION_GO ||
                actionId == EditorInfo.IME_ACTION_DONE ||
                (event != null && event.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN)
            ) {
                executeCommand(etCommand.text.toString())
                true
            } else {
                false
            }
        }

        etCommand.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val q = s?.toString()?.trim().orEmpty()
                if (q.isEmpty()) {
                    searchPanel.visibility = View.GONE
                    return
                }
                val upper = q.uppercase(Locale.US)
                if (upper in setOf("WEI", "US", "KR", "FX", "TOP", "GP", "DES")) {
                    searchPanel.visibility = View.GONE
                    return
                }
                ioExecutor.execute {
                    val raw = CoreBridge.searchSymbolsJson(q)
                    val parsed = parseSearchResults(raw)
                    mainHandler.post {
                if (isFinishing || isDestroyed) return@post
                        if (etCommand.text.toString().trim() == q) {
                            searchAdapter.submitList(parsed)
                            searchPanel.visibility = if (parsed.isNotEmpty()) View.VISIBLE else View.GONE
                        }
                    }
                }
            }
        })
    }

    private fun executeCommand(rawInput: String) {
        val trimmed = rawInput.trim()
        searchPanel.visibility = View.GONE
        hideKeyboard()
        if (trimmed.isEmpty()) return

        val upper = trimmed.uppercase(Locale.US)
        when (upper) {
            "WEI", "ALL", "전체" -> {
                setWeiMode(WeiMode.ALL)
                etCommand.setText("")
                return
            }
            "US", "서학" -> {
                setWeiMode(WeiMode.US)
                etCommand.setText("")
                return
            }
            "KR", "국장" -> {
                setWeiMode(WeiMode.KR)
                etCommand.setText("")
                return
            }
            "FX", "MACRO", "거시", "코인" -> {
                setWeiMode(WeiMode.FX)
                macroQuotes.firstOrNull()?.let { selectSymbol(it.symbol, it.nameKo) }
                etCommand.setText("")
                return
            }
            "TOP", "NEWS", "속보" -> {
                setNewsMode(NewsMode.ALL)
                etCommand.setText("")
                return
            }
            "RV", "THEME", "테마" -> {
                setWeiMode(WeiMode.THEME)
                etCommand.setText("")
                return
            }
            "ECO", "CAL", "일정", "캘린더" -> {
                setMacroMode(MacroMode.ECO)
                etCommand.setText("")
                return
            }
            "KRW", "원화" -> {
                krwModeOn = !krwModeOn
                applyToggleStyle(btnKrwMode, krwModeOn)
                onKrwModeChanged()
                etCommand.setText("")
                return
            }
            "ALRT", "ALERT", "경보" -> {
                etCommand.setText("")
                openAlertDialogForSelected()
                return
            }
            "HELP", "?", "도움말" -> {
                etCommand.setText("")
                showHelpModal()
                return
            }
            "GP", "DES" -> {
                etCommand.setText("")
                openDetail(selectedSymbol, selectedNameKo)
                return
            }
        }

        val tokens = trimmed.split(Regex("\\s+")).filter { it.isNotEmpty() }
        val openFullscreen = tokens.size >= 2 &&
            (tokens.last().equals("GP", ignoreCase = true) || tokens.last().equals("DES", ignoreCase = true))
        val query = if (openFullscreen) tokens.dropLast(1).joinToString(" ") else trimmed

        val direct = allQuotesBySymbol[query.uppercase(Locale.US)]
            ?: allQuotesBySymbol.values.firstOrNull {
                it.symbol.equals(query, ignoreCase = true) || it.nameKo.equals(query, ignoreCase = true)
            }
        if (direct != null) {
            etCommand.setText("")
            selectSymbol(direct.symbol, direct.nameKo)
            if (openFullscreen) openDetail(direct.symbol, direct.nameKo)
            return
        }

        ioExecutor.execute {
            val raw = CoreBridge.searchSymbolsJson(query)
            val parsed = parseSearchResults(raw)
            mainHandler.post {
                if (isFinishing || isDestroyed) return@post
                etCommand.setText("")
                val best = parsed.firstOrNull()
                if (best != null) {
                    selectSymbol(best.symbol, best.nameKo)
                    if (openFullscreen) openDetail(best.symbol, best.nameKo)
                } else if (query.matches(Regex("^[A-Za-z0-9.=\\-^]{1,16}$"))) {
                    val sym = query.uppercase(Locale.US)
                    selectSymbol(sym, sym)
                    if (openFullscreen) openDetail(sym, sym)
                }
            }
        }
    }

    private fun setupFunctionKeys() {
        btnF1Wei.setOnClickListener { setWeiMode(WeiMode.ALL) }
        btnF2Us.setOnClickListener { setWeiMode(WeiMode.US) }
        btnF3Kr.setOnClickListener { setWeiMode(WeiMode.KR) }
        btnF4Fx.setOnClickListener {
            setWeiMode(WeiMode.FX)
            macroQuotes.firstOrNull()?.let { selectSymbol(it.symbol, it.nameKo) }
        }
        btnF5Gp.setOnClickListener { openDetail(selectedSymbol, selectedNameKo) }
        btnF6Des.setOnClickListener { openDetail(selectedSymbol, selectedNameKo) }
        btnFnPin.setOnClickListener {
            if (selectedSymbol.isNotEmpty()) {
                WatchlistStore.toggle(this, selectedSymbol)
                weiAdapter.notifyDataSetChanged()
                updateFnPinButton()
            }
        }
    }

    private fun setWeiMode(mode: WeiMode) {
        weiMode = mode
        updateFunctionKeyHighlight()
        if (mode == WeiMode.THEME) renderThemeBar()
        renderWeiList()
    }

    private fun updateFunctionKeyHighlight() {
        val pairs = listOf(
            btnF1Wei to (weiMode == WeiMode.ALL),
            btnF2Us to (weiMode == WeiMode.US),
            btnF3Kr to (weiMode == WeiMode.KR),
            btnF4Fx to (weiMode == WeiMode.FX)
        )
        pairs.forEach { (btn, active) ->
            btn.setBackgroundResource(if (active) R.drawable.bg_fn_key_on else R.drawable.bg_fn_key_off)
            btn.setTextColor(
                ContextCompat.getColor(
                    this,
                    if (active) R.color.kt_amber else R.color.kt_text_body
                )
            )
        }
        updateWeiHeaderTabs()
        themeBarWrapper.visibility = if (weiMode == WeiMode.THEME) View.VISIBLE else View.GONE
    }

    private fun updateFnPinButton() {
        val pinned = selectedSymbol.isNotEmpty() && WatchlistStore.isPinned(this, selectedSymbol)
        btnFnPin.text = if (pinned) "★ 고정됨" else "☆ 관심고정"
        btnFnPin.setBackgroundResource(if (pinned) R.drawable.bg_fn_key_on else R.drawable.bg_fn_key_off)
        btnFnPin.setTextColor(
            ContextCompat.getColor(
                this,
                if (pinned) R.color.kt_amber else R.color.kt_text_body
            )
        )
    }

    private fun setupGpPanel() {
        btnOpenFullscreen.setOnClickListener { openDetail(selectedSymbol, selectedNameKo) }

        gpRangeButtons = mapOf(
            "1D" to findViewById(R.id.btnGp1D),
            "1W" to findViewById(R.id.btnGp1W),
            "1M" to findViewById(R.id.btnGp1M),
            "3M" to findViewById(R.id.btnGp3M)
        )
        gpRangeButtons.forEach { (range, btn) ->
            btn.setOnClickListener {
                if (gpRange != range) {
                    gpRange = range
                    updateGpRangeHighlight()
                    loadSelectedGpDetail()
                }
            }
        }
        updateGpRangeHighlight()
    }

    private fun updateGpRangeHighlight() {
        gpRangeButtons.forEach { (range, btn) ->
            val active = range == gpRange
            btn.setBackgroundResource(if (active) R.drawable.bg_fn_key_on else R.drawable.bg_fn_key_off)
            btn.setTextColor(
                ContextCompat.getColor(
                    this,
                    if (active) R.color.kt_amber else R.color.kt_text_body
                )
            )
        }
    }

    private fun setupNewsToggle() {
        btnNewsAll.setOnClickListener { setNewsMode(NewsMode.ALL) }
        btnNewsSymbol.setOnClickListener { setNewsMode(NewsMode.SYMBOL) }
        updateNewsModeHighlight()
    }

    private fun setNewsMode(mode: NewsMode) {
        newsMode = mode
        updateNewsModeHighlight()
        renderNewsWire()
    }

    private fun updateNewsModeHighlight() {
        val allOn = newsMode == NewsMode.ALL
        btnNewsAll.setBackgroundResource(if (allOn) R.drawable.bg_fn_key_on else R.drawable.bg_fn_key_off)
        btnNewsAll.setTextColor(ContextCompat.getColor(this, if (allOn) R.color.kt_amber else R.color.kt_text_body))
        btnNewsSymbol.setBackgroundResource(if (!allOn) R.drawable.bg_fn_key_on else R.drawable.bg_fn_key_off)
        btnNewsSymbol.setTextColor(ContextCompat.getColor(this, if (!allOn) R.color.kt_amber else R.color.kt_text_body))
    }

    private fun selectSymbol(symbol: String, nameKo: String) {
        selectedSymbol = symbol
        selectedNameKo = nameKo
        weiAdapter.setSelectedSymbol(symbol)
        renderFxMatrix()
        updateFnPinButton()

        val q = allQuotesBySymbol[symbol.uppercase(Locale.US)]
        tvGpName.text = q?.nameKo ?: nameKo
        tvGpSymbol.text = symbol
        updateGpSessionBadge(allQuotesBySymbol[symbol.uppercase(Locale.US)]?.session)
        if (q != null) {
            tvGpPrice.text = Formatters.formatPriceDisplay(q.price, q.currency, krwModeOn, usdKrwRate)
            tvGpChange.text = Formatters.formatChangePct(q.changePct)
            tvGpChange.setTextColor(Formatters.changeColor(this, q.changePct))
        } else {
            tvGpPrice.text = "-"
            tvGpChange.text = ""
        }

        loadSelectedGpDetail(showLoading = true)
    }

    private fun loadBoards() {
        if (!boardLoading.compareAndSet(false, true)) return
        ioExecutor.execute {
            val parsed = try {
                val raw = CoreBridge.fetchBoardsJson()
                parseBoardsJsonBg(raw)
            } catch (_: Throwable) {
                ParsedBoardData(
                    ok = false,
                    err = "브리지 호출 오류",
                    usSessionCode = usSessionCode,
                    usSessionKo = usSessionKo,
                    usdKrwRate = 0.0,
                    themes = emptyList(),
                    ecoEvents = emptyList(),
                    us = emptyList(),
                    kr = emptyList(),
                    macroCrypto = emptyList(),
                    headlines = emptyList()
                )
            } finally {
                boardLoading.set(false)
            }
            mainHandler.post {
                if (isFinishing || isDestroyed) return@post
                applyBoardsData(parsed)
            }
        }
    }

    private fun parseBoardsJsonBg(raw: String): ParsedBoardData {
        return try {
            val root = JSONObject(raw)
            val ok = root.optBoolean("ok", false)
            val err = root.optString("error", "").takeIf { it.isNotEmpty() && it != "null" }
            val sessCode = root.optString("us_session", "CLOSED")
            val sessKo = root.optString("us_session_ko", "휴장")
            val rate = root.optDouble("usd_krw", 0.0)
            val bgRamMb = (Debug.getPss() / 1024L).coerceAtLeast(1L)
            ParsedBoardData(
                ok = ok,
                err = err,
                usSessionCode = sessCode,
                usSessionKo = sessKo,
                usdKrwRate = if (!rate.isNaN() && rate > 0.0) rate else 0.0,
                themes = parseThemeArray(root.optJSONArray("themes")),
                ecoEvents = parseEcoArray(root.optJSONArray("eco_events")),
                us = parseQuoteArray(root.optJSONArray("us")),
                kr = parseQuoteArray(root.optJSONArray("kr")),
                macroCrypto = parseQuoteArray(root.optJSONArray("macro_crypto")),
                headlines = parseNewsArray(root.optJSONArray("headlines")),
                ramMb = bgRamMb
            )
        } catch (_: Exception) {
            ParsedBoardData(
                ok = false,
                err = "파싱 오류",
                usSessionCode = "CLOSED",
                usSessionKo = "휴장",
                usdKrwRate = 0.0,
                themes = emptyList(),
                ecoEvents = emptyList(),
                us = emptyList(),
                kr = emptyList(),
                macroCrypto = emptyList(),
                headlines = emptyList(),
                parseError = true
            )
        }
    }

    private fun applyBoardsData(data: ParsedBoardData) {
        if (data.parseError) {
            tvStatusBadge.text = "BLP-ERROR"
            tvStatusState.text = "| 파싱 오류"
            return
        }
        usSessionCode = data.usSessionCode
        usSessionKo = data.usSessionKo
        if (data.usdKrwRate > 0.0) {
            usdKrwRate = data.usdKrwRate
        }
        if (data.themes.isNotEmpty()) themesList = data.themes
        if (data.ecoEvents.isNotEmpty()) ecoEventsList = data.ecoEvents

        // Preserve previous valid quotes when offline/timeout returns empty lists
        if (data.us.isNotEmpty() || data.kr.isNotEmpty() || data.macroCrypto.isNotEmpty()) {
            if (data.us.isNotEmpty()) usQuotes = data.us
            if (data.kr.isNotEmpty()) krQuotes = data.kr
            if (data.macroCrypto.isNotEmpty()) macroQuotes = data.macroCrypto
            allQuotesBySymbol.clear()
            for (q in usQuotes) allQuotesBySymbol[q.symbol.uppercase(Locale.US)] = q
            for (q in krQuotes) allQuotesBySymbol[q.symbol.uppercase(Locale.US)] = q
            for (q in macroQuotes) allQuotesBySymbol[q.symbol.uppercase(Locale.US)] = q
        }

        if (data.headlines.isNotEmpty()) {
            marketHeadlines = data.headlines
        }

        val current = allQuotesBySymbol[selectedSymbol.uppercase(Locale.US)]
            ?: usQuotes.firstOrNull()
            ?: krQuotes.firstOrNull()
            ?: macroQuotes.firstOrNull()
        if (current != null) {
            selectedSymbol = current.symbol
            selectedNameKo = current.nameKo
            tvGpName.text = current.nameKo
            tvGpSymbol.text = current.symbol
            updateGpSessionBadge(current.session)
            tvGpPrice.text = Formatters.formatPriceDisplay(current.price, current.currency, krwModeOn, usdKrwRate)
            tvGpChange.text = Formatters.formatChangePct(current.changePct)
            tvGpChange.setTextColor(Formatters.changeColor(this, current.changePct))
            updateFnPinButton()
        }

        if (weiMode == WeiMode.THEME) {
            renderThemeBar()
        }
        renderWeiList()
        if (macroMode == MacroMode.FX) {
            renderFxMatrix()
        } else {
            renderEcoCalendar()
        }
        if (newsMode == NewsMode.ALL) {
            renderNewsWire()
        }
        evaluateLocalAlertsAsync()

        if (current != null) {
            val nowMs = System.currentTimeMillis()
            if (!current.symbol.equals(lastDetailSymbol, ignoreCase = true) ||
                gpRange != lastDetailRange ||
                (nowMs - lastDetailFetchMs) >= 60_000L
            ) {
                loadSelectedGpDetail(showLoading = false)
            }
        }

        val total = usQuotes.size + krQuotes.size + macroQuotes.size
        val ramMb = if (data.ramMb > 0L) data.ramMb else 1L
        tvStatusBadge.text = if (data.ok) "BLP-READY" else "BLP-OFFLINE"
        tvStatusState.text = when {
            !data.ok -> "| 0/29 OFFLINE | RAM " + ramMb + "MB | " + (data.err ?: "연결 실패")
            data.err != null -> "| " + total + "/29 LIVE | RAM " + ramMb + "MB | " + data.err
            else -> "| US " + usSessionCode + "(" + usSessionKo + ")" +
                (if (usdKrwRate > 0.0) " | KRW " + Formatters.formatPrice(usdKrwRate, "KRW") else "") +
                " | " + total + "/29 LIVE | RAM " + ramMb + "MB"
        }
        tvUpdatedAt.text = "K-TERMINAL v1.0.1 | " + timeFmt.format(Date()) + " KST"
    }

    private fun renderWeiList() {
        val list = when (weiMode) {
            WeiMode.ALL -> usQuotes + krQuotes
            WeiMode.US -> usQuotes
            WeiMode.KR -> krQuotes
            WeiMode.FX -> macroQuotes
            WeiMode.THEME -> {
                val activeTheme = themesList.firstOrNull { it.id == selectedThemeId } ?: themesList.firstOrNull()
                if (activeTheme != null) {
                    activeTheme.symbols.mapNotNull { sym ->
                        allQuotesBySymbol[sym.uppercase(Locale.US)]
                    }
                } else {
                    emptyList()
                }
            }
        }
        tvWeiSubtitle.text = when (weiMode) {
            WeiMode.ALL -> "MARKET MONITOR (서학+국장 " + list.size + ")"
            WeiMode.US -> "MARKET MONITOR (서학 " + list.size + ")"
            WeiMode.KR -> "MARKET MONITOR (국장 " + list.size + ")"
            WeiMode.FX -> "MARKET MONITOR (거시/코인 " + list.size + ")"
            WeiMode.THEME -> {
                val activeTheme = themesList.firstOrNull { it.id == selectedThemeId }
                if (activeTheme != null) "THEME RV (" + activeTheme.nameKo + " " + list.size + ")" else "THEME RV"
            }
        }
        weiAdapter.updateAll(list, selectedSymbol, krwModeOn, usdKrwRate)
    }

    private fun initFxMatrixPool() {
        if (fxCellHolders.isNotEmpty()) return
        val dp = resources.displayMetrics.density
        val monoBold = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        val rows = 5
        val cols = 2
        for (r in 0 until rows) {
            val rowLayout = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    0,
                    1f
                )
            }
            for (c in 0 until cols) {
                if (c == 1) {
                    rowLayout.addView(View(this).apply {
                        layoutParams = LinearLayout.LayoutParams(1, LinearLayout.LayoutParams.MATCH_PARENT)
                        setBackgroundColor(colorDivider)
                    })
                }
                val cell = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
                    setBackgroundColor(colorPanel)
                }
                val bar = View(this).apply {
                    layoutParams = LinearLayout.LayoutParams((3 * dp).toInt(), LinearLayout.LayoutParams.MATCH_PARENT)
                    setBackgroundColor(Color.TRANSPARENT)
                }
                val tvName = TextView(this).apply {
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    setTextColor(colorBody)
                    textSize = 11.5f
                    setTypeface(null, Typeface.BOLD)
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    setPadding((7 * dp).toInt(), 0, (4 * dp).toInt(), 0)
                }
                val tvPrice = TextView(this).apply {
                    setTextColor(colorPrimary)
                    textSize = 11.5f
                    typeface = monoBold
                    maxLines = 1
                    gravity = Gravity.END
                    setPadding((4 * dp).toInt(), 0, (6 * dp).toInt(), 0)
                }
                val tvPct = TextView(this).apply {
                    layoutParams = LinearLayout.LayoutParams((76 * dp).toInt(), LinearLayout.LayoutParams.WRAP_CONTENT)
                    textSize = 11f
                    typeface = monoBold
                    maxLines = 1
                    gravity = Gravity.END
                    setPadding(0, 0, (7 * dp).toInt(), 0)
                }
                cell.addView(bar)
                cell.addView(tvName)
                cell.addView(tvPrice)
                cell.addView(tvPct)

                val holder = FxCellHolder(cell, bar, tvName, tvPrice, tvPct)
                cell.setOnClickListener {
                    if (holder.boundSymbol.isNotEmpty()) {
                        selectSymbol(holder.boundSymbol, holder.boundNameKo)
                    }
                }
                fxCellHolders.add(holder)
                rowLayout.addView(cell)
            }
            fxMatrixContainer.addView(rowLayout)
            if (r < rows - 1) {
                fxMatrixContainer.addView(View(this).apply {
                    layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1)
                    setBackgroundColor(colorDivider)
                })
            }
        }
    }

    private fun renderFxMatrix() {
        if (fxCellHolders.isEmpty()) initFxMatrixPool()
        val fxKey = buildString {
            append(selectedSymbol).append('|')
            for (i in 0 until fxCellHolders.size) {
                val it = macroQuotes.getOrNull(i)
                if (it != null) append(it.symbol).append(':').append(it.price).append(':').append(it.changePct).append(';')
            }
        }
        if (fxKey == lastFxRenderedKey) return
        lastFxRenderedKey = fxKey
        for (idx in 0 until fxCellHolders.size) {
            val holder = fxCellHolders[idx]
            val item = macroQuotes.getOrNull(idx)
            val isSelected = item != null && item.symbol.equals(selectedSymbol, ignoreCase = true)
            holder.cell.setBackgroundColor(if (isSelected) colorSurface else colorPanel)
            holder.bar.setBackgroundColor(if (isSelected) colorAmber else Color.TRANSPARENT)
            if (item != null) {
                holder.boundSymbol = item.symbol
                holder.boundNameKo = item.nameKo
                holder.cell.isClickable = true
                holder.cell.isFocusable = true
                holder.tvName.text = item.nameKo
                holder.tvPrice.text = Formatters.formatPrice(item.price, item.currency)
                holder.tvPct.text = Formatters.formatChangePct(item.changePct)
                holder.tvPct.setTextColor(Formatters.changeColor(this, item.changePct))
            } else {
                holder.boundSymbol = ""
                holder.boundNameKo = ""
                holder.cell.isClickable = false
                holder.cell.isFocusable = false
                holder.tvName.text = ""
                holder.tvPrice.text = ""
                holder.tvPct.text = ""
            }
        }
    }

    private fun loadSelectedGpDetail(showLoading: Boolean = false) {
        val sym = selectedSymbol
        val reqRange = gpRange
        lastDetailSymbol = sym
        lastDetailRange = reqRange
        lastDetailFetchMs = System.currentTimeMillis()
        val seq = ++detailRequestSeq
        if (showLoading) {
            tvGpStatus.visibility = View.VISIBLE
            tvGpStatus.text = sym + " " + reqRange + " 로딩 중"
        }

        ioExecutor.execute {
            val parsed = try {
                val raw = CoreBridge.fetchDetailJson(sym, reqRange)
                parseGpDetailJsonBg(raw)
            } catch (_: Throwable) {
                ParsedDetailData(
                    ok = false,
                    err = "브리지 호출 오류",
                    symbol = null,
                    nameKo = null,
                    currency = "",
                    price = null,
                    changePct = null,
                    prevClose = null,
                    opens = null,
                    highs = null,
                    lows = null,
                    closes = null,
                    vols = null,
                    per = "-",
                    pbr = "-",
                    mcap = "-",
                    range52 = "-",
                    news = emptyList()
                )
            }
            mainHandler.post {
                if (isFinishing || isDestroyed) return@post
                if (seq == detailRequestSeq) {
                    applyGpDetailData(parsed)
                }
            }
        }
    }

    private fun parseGpDetailJsonBg(raw: String): ParsedDetailData {
        return try {
            val root = JSONObject(raw)
            val ok = root.optBoolean("ok", false)
            val err = root.optString("error", "").takeIf { it.isNotEmpty() && it != "null" }
            val quoteObj = root.optJSONObject("quote")
            val currency = quoteObj?.optString("currency", "") ?: ""
            val nameKo = quoteObj?.optString("name_ko", "")?.takeIf { it.isNotEmpty() }
            val sym = quoteObj?.optString("symbol", "")?.takeIf { it.isNotEmpty() }
            val price = if (quoteObj != null) quoteObj.optDouble("price", 0.0) else null
            val changePct = if (quoteObj != null) quoteObj.optDouble("change_pct", 0.0) else null

            val prevClose = if (root.has("prev_close") && !root.isNull("prev_close")) {
                root.optDouble("prev_close")
            } else null

            var opens: DoubleArray? = null
            var highs: DoubleArray? = null
            var lows: DoubleArray? = null
            var closes: DoubleArray? = null
            var vols: LongArray? = null

            val candlesArr = root.optJSONArray("candles")
            if (candlesArr != null && candlesArr.length() >= 2) {
                val n = candlesArr.length()
                opens = DoubleArray(n)
                highs = DoubleArray(n)
                lows = DoubleArray(n)
                closes = DoubleArray(n)
                vols = LongArray(n)
                for (i in 0 until n) {
                    val c = candlesArr.optJSONObject(i) ?: continue
                    opens[i] = c.optDouble("open", 0.0)
                    highs[i] = c.optDouble("high", 0.0)
                    lows[i] = c.optDouble("low", 0.0)
                    closes[i] = c.optDouble("close", 0.0)
                    vols[i] = c.optLong("volume", 0L)
                }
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
                }
            }

            var per = "-"
            var pbr = "-"
            var mcap = "-"
            var range52 = "-"
            val metricsArr = root.optJSONArray("metrics")
            if (metricsArr != null) {
                for (i in 0 until metricsArr.length()) {
                    val m = metricsArr.optJSONObject(i) ?: continue
                    val code = m.optString("code", "").uppercase(Locale.US)
                    val value = m.optString("value", "-").ifEmpty { "-" }
                    when (code) {
                        "PER" -> per = value
                        "PBR" -> pbr = value
                        "MCAP" -> mcap = value
                        "52W" -> range52 = value
                    }
                }
            }

            val news = parseNewsArray(root.optJSONArray("news"))
            ParsedDetailData(
                ok = ok,
                err = err,
                symbol = sym,
                nameKo = nameKo,
                currency = currency,
                price = price,
                changePct = changePct,
                prevClose = prevClose,
                opens = opens,
                highs = highs,
                lows = lows,
                closes = closes,
                vols = vols,
                per = per,
                pbr = pbr,
                mcap = mcap,
                range52 = range52,
                news = news
            )
        } catch (_: Exception) {
            ParsedDetailData(
                ok = false,
                err = "상세 파싱 오류",
                symbol = null,
                nameKo = null,
                currency = "",
                price = null,
                changePct = null,
                prevClose = null,
                opens = null,
                highs = null,
                lows = null,
                closes = null,
                vols = null,
                per = "-",
                pbr = "-",
                mcap = "-",
                range52 = "-",
                news = emptyList(),
                parseError = true
            )
        }
    }

    private fun applyGpDetailData(data: ParsedDetailData) {
        if (data.parseError) {
            tvGpStatus.visibility = View.VISIBLE
            tvGpStatus.text = "상세 파싱 오류"
            return
        }
        if (data.price != null && data.changePct != null) {
            if (!data.nameKo.isNullOrEmpty()) {
                selectedNameKo = data.nameKo
                tvGpName.text = data.nameKo
            }
            if (!data.symbol.isNullOrEmpty()) {
                tvGpSymbol.text = data.symbol
            }
            tvGpPrice.text = Formatters.formatPriceDisplay(data.price, data.currency, krwModeOn, usdKrwRate)
            tvGpChange.text = Formatters.formatChangePct(data.changePct)
            tvGpChange.setTextColor(Formatters.changeColor(this, data.changePct))
        }

        if (data.opens != null && data.highs != null && data.lows != null && data.closes != null && data.vols != null) {
            if (tvGpStatus.visibility != View.GONE) tvGpStatus.visibility = View.GONE
            val chartKey = selectedSymbol + "|" + gpRange + "|" + data.closes.size + "|" +
                (data.closes.lastOrNull() ?: 0.0) + "|" + (data.prevClose ?: 0.0) + "|" + data.currency
            if (chartKey != lastChartRenderedKey) {
                lastChartRenderedKey = chartKey
                gpCandleChart.setCandles(data.opens, data.highs, data.lows, data.closes, data.vols, data.prevClose, data.currency)
            }
        } else {
            tvGpStatus.visibility = View.VISIBLE
            tvGpStatus.text = if (data.ok) "차트 데이터 부족" else (data.err ?: "조회 실패")
        }

        tvDesPer.text = data.per
        tvDesPbr.text = data.pbr
        tvDesMcap.text = data.mcap
        tvDes52w.text = data.range52

        symbolHeadlines = data.news
        if (newsMode == NewsMode.SYMBOL) {
            renderNewsWire()
        }
    }

    @SuppressLint("WrongConstant")
    private fun initNewsWirePool() {
        if (newsRowHolders.isNotEmpty()) return
        val dp = resources.displayMetrics.density
        val monoBold = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        val emptyTv = TextView(this).apply {
            setTextColor(colorSecondary)
            textSize = 11.5f
            setPadding((10 * dp).toInt(), (10 * dp).toInt(), (10 * dp).toInt(), (10 * dp).toInt())
            visibility = View.GONE
        }
        newsEmptyView = emptyTv
        newsWireContainer.addView(emptyTv)

        val maxRows = 6
        for (i in 0 until maxRows) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.TOP
                setPadding((8 * dp).toInt(), (5 * dp).toInt(), (8 * dp).toInt(), (5 * dp).toInt())
                visibility = View.GONE
            }
            val tvTime = TextView(this).apply {
                setTextColor(colorAmber)
                textSize = 10.5f
                typeface = monoBold
                setPadding(0, (1 * dp).toInt(), (6 * dp).toInt(), 0)
            }
            val tvTag = TextView(this).apply {
                setTextColor(colorSecondary)
                textSize = 10.5f
                typeface = Typeface.MONOSPACE
                setPadding(0, (1 * dp).toInt(), (6 * dp).toInt(), 0)
            }
            val tvHeadline = TextView(this).apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                setTextColor(colorBody)
                textSize = 11.5f
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
                breakStrategy = Layout.BREAK_STRATEGY_BALANCED
                hyphenationFrequency = Layout.HYPHENATION_FREQUENCY_NONE
            }
            row.addView(tvTime)
            row.addView(tvTag)
            row.addView(tvHeadline)
            newsWireContainer.addView(row)

            val div = View(this).apply {
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1)
                setBackgroundColor(colorDivider)
                visibility = View.GONE
            }
            newsWireContainer.addView(div)
            newsRowHolders.add(NewsRowHolder(row, div, tvTime, tvTag, tvHeadline))
        }
    }

    private fun renderNewsWire() {
        if (newsRowHolders.isEmpty()) initNewsWirePool()
        val list = if (newsMode == NewsMode.ALL) marketHeadlines else symbolHeadlines
        val tagText = if (newsMode == NewsMode.ALL) "[속보]" else "[종목]"
        val newsKey = buildString {
            append(newsMode.name).append('|').append(selectedNameKo).append('|')
            for (i in 0 until list.size.coerceAtMost(6)) {
                append(list[i].pubDate).append(':').append(list[i].title).append(';')
            }
        }
        if (newsKey == lastNewsRenderedKey) return
        lastNewsRenderedKey = newsKey

        if (list.isEmpty()) {
            newsEmptyView?.apply {
                text = if (newsMode == NewsMode.ALL) "속보 뉴스를 불러오는 중입니다" else selectedNameKo + " 관련 최신 뉴스가 없습니다"
                visibility = View.VISIBLE
            }
            for (h in newsRowHolders) {
                h.row.visibility = View.GONE
                h.divider.visibility = View.GONE
            }
            return
        }

        newsEmptyView?.visibility = View.GONE
        val count = list.size.coerceAtMost(newsRowHolders.size)
        for (i in 0 until newsRowHolders.size) {
            val h = newsRowHolders[i]
            if (i < count) {
                val item = list[i]
                h.tvTime.text = Formatters.formatWireTime(item.pubDate)
                h.tvTag.text = tagText
                h.tvHeadline.text = item.title
                h.row.visibility = View.VISIBLE
                h.divider.visibility = if (i < count - 1) View.VISIBLE else View.GONE
            } else {
                h.row.visibility = View.GONE
                h.divider.visibility = View.GONE
            }
        }
    }

    private fun parseQuoteArray(arr: JSONArray?): List<QuoteItem> {
        if (arr == null) return emptyList()
        val list = ArrayList<QuoteItem>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val vol = if (o.has("volume") && !o.isNull("volume")) o.optLong("volume", 0L) else null
            val sparkArr = o.optJSONArray("sparkline")
            val spark = if (sparkArr != null && sparkArr.length() > 0) {
                DoubleArray(sparkArr.length()) { idx -> sparkArr.optDouble(idx, 0.0) }
            } else {
                DoubleArray(0)
            }
            list.add(
                QuoteItem(
                    symbol = o.optString("symbol"),
                    nameKo = o.optString("name_ko"),
                    price = o.optDouble("price", 0.0),
                    change = o.optDouble("change", 0.0),
                    changePct = o.optDouble("change_pct", 0.0),
                    currency = o.optString("currency", ""),
                    delayed = o.optBoolean("delayed", false),
                    updatedTs = o.optLong("updated_ts", 0L),
                    volume = vol,
                    sparkline = spark,
                    session = o.optString("session", "").takeIf { it.isNotEmpty() && it != "null" }
                )
            )
        }
        return list
    }

    private fun parseNewsArray(arr: JSONArray?): List<NewsItemUi> {
        if (arr == null) return emptyList()
        val list = ArrayList<NewsItemUi>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val title = o.optString("title", "").trim()
            if (title.isEmpty()) continue
            list.add(NewsItemUi(title = title, pubDate = o.optString("pub_date", "").trim()))
        }
        return list
    }

    private fun parseSearchResults(raw: String): List<SearchResultItem> {
        return try {
            val root = JSONObject(raw)
            val arr = root.optJSONArray("items") ?: return emptyList()
            val out = ArrayList<SearchResultItem>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                out.add(
                    SearchResultItem(
                        symbol = o.optString("symbol"),
                        nameKo = o.optString("name_ko"),
                        board = o.optString("board"),
                        source = o.optString("source")
                    )
                )
            }
            out
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun hideKeyboard() {
        val imm = getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.hideSoftInputFromWindow(etCommand.windowToken, 0)
        etCommand.clearFocus()
    }

    private fun openDetail(symbol: String, nameKo: String) {
        val intent = Intent(this, DetailActivity::class.java).apply {
            putExtra(DetailActivity.EXTRA_SYMBOL, symbol)
            putExtra(DetailActivity.EXTRA_NAME_KO, nameKo)
            putExtra("krw_mode", krwModeOn)
            putExtra("usd_krw", usdKrwRate)
        }
        startActivity(intent)
    }

    private fun setupV10Controls() {
        btnAlertDismiss.setOnClickListener {
            alertBanner.visibility = View.GONE
        }
        btnFnAlert.setOnClickListener {
            openAlertDialogForSelected()
        }
        btnWeiAll.setOnClickListener { setWeiMode(WeiMode.ALL) }
        btnWeiUs.setOnClickListener { setWeiMode(WeiMode.US) }
        btnWeiKr.setOnClickListener { setWeiMode(WeiMode.KR) }
        btnWeiTheme.setOnClickListener { setWeiMode(WeiMode.THEME) }

        btnMacroFx.setOnClickListener { setMacroMode(MacroMode.FX) }
        btnMacroEco.setOnClickListener { setMacroMode(MacroMode.ECO) }
        updateMacroModeUi()
        updateWeiHeaderTabs()
    }

    private fun applyInitialIntentExtras() {
        val weiExtra = intent.getStringExtra("extra_wei_mode")?.uppercase(Locale.US)
        when (weiExtra) {
            "THEME", "RV" -> setWeiMode(WeiMode.THEME)
            "US" -> setWeiMode(WeiMode.US)
            "KR" -> setWeiMode(WeiMode.KR)
        }
        val macroExtra = intent.getStringExtra("extra_macro_mode")?.uppercase(Locale.US)
        if (macroExtra == "ECO") {
            setMacroMode(MacroMode.ECO)
        }
        if (intent.getBooleanExtra("extra_krw", false)) {
            krwModeOn = true
            applyToggleStyle(btnKrwMode, true)
            weiAdapter.setKrwMode(true, usdKrwRate)
        }
        val demoAlert = intent.getStringExtra("extra_demo_alert")
        if (!demoAlert.isNullOrBlank()) {
            showAlertBanner(demoAlert.replace("_", " "))
        }
        if (intent.getBooleanExtra("extra_show_help", false)) {
            quickCardOverlay.visibility = View.GONE
            showHelpModal()
        } else {
            hideHelpModal()
        }
        if (intent.getBooleanExtra("extra_show_quick_card", false)) {
            hideHelpModal()
            cbQuickDontShow.isChecked = true
            quickCardOverlay.visibility = View.VISIBLE
        } else if (intent.getBooleanExtra("extra_skip_quick_card", false)) {
            quickCardOverlay.visibility = View.GONE
        }
        if (intent.getBooleanExtra("extra_open_detail", false)) {
            mainHandler.postDelayed({
                if (!isFinishing && !isDestroyed) {
                    openDetail(selectedSymbol, selectedNameKo)
                }
            }, 600L)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val burst = intent.getIntExtra("extra_qa_burst", 0)
        if (burst > 0) {
            for (i in 0 until burst) {
                mainHandler.postDelayed({
                    if (!isFinishing && !isDestroyed) loadBoards()
                }, i * 3_000L)
            }
            return
        }
        if (intent.getBooleanExtra("extra_refresh", false)) {
            loadBoards()
            return
        }
        applyInitialIntentExtras()
    }

    private fun onKrwModeChanged() {
        weiAdapter.setKrwMode(krwModeOn, usdKrwRate)
        renderFxMatrix()
        allQuotesBySymbol[selectedSymbol.uppercase(Locale.US)]?.let { q ->
            tvGpPrice.text = Formatters.formatPriceDisplay(q.price, q.currency, krwModeOn, usdKrwRate)
            tvGpChange.text = Formatters.formatChangeFullDisplay(q.change, q.changePct, q.currency, krwModeOn, usdKrwRate)
        }
    }

    private fun updateGpSessionBadge(session: String?) {
        if (!session.isNullOrEmpty()) {
            tvGpSession.text = session
            tvGpSession.visibility = View.VISIBLE
        } else {
            tvGpSession.visibility = View.GONE
        }
    }

    private fun updateWeiHeaderTabs() {
        val tabs = listOf(
            btnWeiAll to (weiMode == WeiMode.ALL),
            btnWeiUs to (weiMode == WeiMode.US),
            btnWeiKr to (weiMode == WeiMode.KR),
            btnWeiTheme to (weiMode == WeiMode.THEME)
        )
        for ((btn, active) in tabs) {
            btn.setBackgroundResource(if (active) R.drawable.bg_fn_key_on else R.drawable.bg_fn_key_off)
            btn.setTextColor(
                ContextCompat.getColor(
                    this,
                    if (active) R.color.kt_amber else R.color.kt_text_body
                )
            )
        }
    }

    private fun setMacroMode(mode: MacroMode) {
        macroMode = mode
        updateMacroModeUi()
        if (mode == MacroMode.FX) renderFxMatrix() else renderEcoCalendar()
    }

    private fun updateMacroModeUi() {
        val isFx = macroMode == MacroMode.FX
        btnMacroFx.setBackgroundResource(if (isFx) R.drawable.bg_fn_key_on else R.drawable.bg_fn_key_off)
        btnMacroFx.setTextColor(if (isFx) colorAmber else colorBody)
        btnMacroEco.setBackgroundResource(if (!isFx) R.drawable.bg_fn_key_on else R.drawable.bg_fn_key_off)
        btnMacroEco.setTextColor(if (!isFx) colorAmber else colorBody)
        if (isFx) {
            tvMacroHeaderCode.text = "3) FX/MACRO"
            tvMacroHeaderSub.text = "GLOBAL MACRO & CRYPTO 2x5 MATRIX"
        } else {
            tvMacroHeaderCode.text = "3) ECO"
            tvMacroHeaderSub.text = "· 주요 거시경제 일정 (KST)"
        }
        fxMatrixContainer.visibility = if (isFx) View.VISIBLE else View.GONE
        ecoCalendarScroll.visibility = if (isFx) View.GONE else View.VISIBLE
    }

    private fun initThemeBarPool() {
        if (themeChipHolders.isNotEmpty()) return
        val density = resources.displayMetrics.density
        val dp = { v: Int -> (v * density).toInt() }
        val monoBold = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        for (i in 0 until 6) {
            val chip = TextView(this).apply {
                typeface = monoBold
                textSize = 9.5f
                gravity = Gravity.CENTER
                maxLines = 2
                setPadding(dp(4), dp(3), dp(4), dp(3))
                visibility = View.GONE
            }
            val holder = ThemeChipHolder(chip)
            chip.setOnClickListener {
                if (holder.themeId.isNotEmpty()) {
                    selectedThemeId = holder.themeId
                    renderThemeBar()
                    renderWeiList()
                }
            }
            themeChipHolders.add(holder)
            themeBarContainer.addView(
                chip,
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = dp(3)
                }
            )
        }
    }

    private fun renderThemeBar() {
        if (themeChipHolders.isEmpty()) initThemeBarPool()
        val themeKey = buildString {
            append(selectedThemeId).append('|')
            for (t in themesList) append(t.id).append(':').append(String.format(Locale.US, "%.1f", t.avgChangePct)).append(';')
        }
        if (themeKey == lastThemeRenderedKey) return
        lastThemeRenderedKey = themeKey
        val count = themesList.size.coerceAtMost(themeChipHolders.size)
        for (i in 0 until themeChipHolders.size) {
            val holder = themeChipHolders[i]
            if (i < count) {
                val theme = themesList[i]
                val active = theme.id == selectedThemeId
                val sign = if (theme.avgChangePct > 0.005) "+" else ""
                val pctStr = String.format(Locale.US, "%s%.1f%%", sign, theme.avgChangePct)
                holder.themeId = theme.id
                holder.chip.text = theme.nameKo + "\n" + pctStr
                holder.chip.setBackgroundResource(if (active) R.drawable.bg_fn_key_on else R.drawable.bg_fn_key_off)
                holder.chip.setTextColor(
                    if (active) colorAmber else Formatters.changeColor(this, theme.avgChangePct)
                )
                holder.chip.visibility = View.VISIBLE
            } else {
                holder.themeId = ""
                holder.chip.visibility = View.GONE
            }
        }
    }

    private fun initEcoCalendarPool() {
        if (ecoRowHolders.isNotEmpty()) return
        val density = resources.displayMetrics.density
        val dp = { v: Int -> (v * density).toInt() }
        val monoBold = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)

        val emptyTv = TextView(this).apply {
            text = "거시 일정 없음"
            typeface = Typeface.MONOSPACE
            textSize = 11f
            setTextColor(colorSecondary)
            setPadding(dp(10), dp(10), dp(10), dp(10))
            visibility = View.GONE
        }
        ecoEmptyView = emptyTv
        ecoCalendarContainer.addView(emptyTv)

        for (i in 0 until 6) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(8), dp(6), dp(8), dp(6))
                visibility = View.GONE
            }
            val tvDday = TextView(this).apply {
                typeface = monoBold
                textSize = 11f
            }
            val tvDate = TextView(this).apply {
                typeface = Typeface.MONOSPACE
                textSize = 11f
                setTextColor(colorSecondary)
                setPadding(dp(6), 0, dp(6), 0)
            }
            val tvTitle = TextView(this).apply {
                typeface = monoBold
                textSize = 11.5f
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setTextColor(colorPrimary)
            }
            val tvImp = TextView(this).apply {
                typeface = monoBold
                textSize = 10.5f
            }
            row.addView(tvDday, LinearLayout.LayoutParams(dp(46), LinearLayout.LayoutParams.WRAP_CONTENT))
            row.addView(tvDate, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            row.addView(tvTitle, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(tvImp, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            ecoCalendarContainer.addView(row)

            val div = View(this).apply {
                setBackgroundColor(colorDivider)
                visibility = View.GONE
            }
            ecoCalendarContainer.addView(
                div,
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1))
            )
            ecoRowHolders.add(EcoRowHolder(row, div, tvDday, tvDate, tvTitle, tvImp))
        }
    }

    private fun renderEcoCalendar() {
        if (ecoRowHolders.isEmpty()) initEcoCalendarPool()
        val key = ecoEventsList.take(6).joinToString("|") { it.date + it.dDayLabel }
        if (key == lastEcoRenderedKey && ecoEventsList.isNotEmpty()) return
        lastEcoRenderedKey = key

        if (ecoEventsList.isEmpty()) {
            ecoEmptyView?.visibility = View.VISIBLE
            for (h in ecoRowHolders) {
                h.row.visibility = View.GONE
                h.divider.visibility = View.GONE
            }
            return
        }

        ecoEmptyView?.visibility = View.GONE
        val count = ecoEventsList.size.coerceAtMost(ecoRowHolders.size)
        for (i in 0 until ecoRowHolders.size) {
            val h = ecoRowHolders[i]
            if (i < count) {
                val ev = ecoEventsList[i]
                h.tvDday.text = ev.dDayLabel
                h.tvDday.setTextColor(if (ev.dDay <= 7L || ev.importance == "최상") colorAmber else colorBody)
                h.tvDate.text = "| " + ev.mmDd + " |"
                h.tvTitle.text = ev.titleKo
                h.tvImp.text = ev.importance
                h.tvImp.setTextColor(
                    when (ev.importance) {
                        "최상" -> colorAmber
                        "중요" -> colorUp
                        else -> colorSecondary
                    }
                )
                h.row.visibility = View.VISIBLE
                h.divider.visibility = View.VISIBLE
            } else {
                h.row.visibility = View.GONE
                h.divider.visibility = View.GONE
            }
        }
    }

    private fun setupBeginnerGuideModals() {
        btnHelp.setOnClickListener {
            if (helpModalOverlay.visibility == View.VISIBLE) {
                hideHelpModal()
            } else {
                showHelpModal()
            }
        }
        btnHelpClose.setOnClickListener { hideHelpModal() }
        helpModalOverlay.setOnClickListener { hideHelpModal() }

        val runHelpCmd: (String) -> Unit = { cmd ->
            hideHelpModal()
            executeCommand(cmd)
        }
        findViewById<TextView>(R.id.btnHelpCmdTslaGp).setOnClickListener { runHelpCmd("TSLA GP") }
        findViewById<TextView>(R.id.btnHelpCmdSamsung).setOnClickListener { runHelpCmd("삼성전자") }
        findViewById<TextView>(R.id.btnHelpCmdRv).setOnClickListener { runHelpCmd("RV") }
        findViewById<TextView>(R.id.btnHelpCmdEco).setOnClickListener { runHelpCmd("ECO") }
        findViewById<TextView>(R.id.btnHelpCmdAlrt).setOnClickListener { runHelpCmd("ALRT") }

        btnQuickStart.setOnClickListener {
            if (cbQuickDontShow.isChecked) {
                getSharedPreferences("kterm_prefs", MODE_PRIVATE)
                    .edit()
                    .putBoolean("quick_card_dismissed", true)
                    .apply()
            }
            quickCardOverlay.visibility = View.GONE
        }
    }

    private fun maybeShowFirstRunQuickCard() {
        if (intent.getBooleanExtra("extra_skip_quick_card", false) ||
            intent.getBooleanExtra("extra_show_help", false) ||
            intent.getBooleanExtra("extra_open_detail", false) ||
            intent.getStringExtra("extra_wei_mode") != null ||
            intent.getStringExtra("extra_macro_mode") != null
        ) {
            return
        }
        val prefs = getSharedPreferences("kterm_prefs", MODE_PRIVATE)
        val dismissed = prefs.getBoolean("quick_card_dismissed", false)
        if (!dismissed || intent.getBooleanExtra("extra_show_quick_card", false)) {
            cbQuickDontShow.isChecked = true
            quickCardOverlay.visibility = View.VISIBLE
        }
    }

    private fun showHelpModal() {
        searchPanel.visibility = View.GONE
        hideKeyboard()
        helpModalOverlay.visibility = View.VISIBLE
        applyToggleStyle(btnHelp, true)
    }

    private fun hideHelpModal() {
        helpModalOverlay.visibility = View.GONE
        applyToggleStyle(btnHelp, false)
    }

    private fun openAlertDialogForSelected() {
        val q = allQuotesBySymbol[selectedSymbol.uppercase(Locale.US)]
        AlertStore.showAlertDialog(
            this,
            selectedSymbol,
            selectedNameKo,
            q?.price,
            q?.currency ?: "USD"
        ) {
            evaluateLocalAlertsAsync()
        }
    }

    private fun showAlertBanner(message: String) {
        val hhmm = hhmmFmt.format(Date())
        tvAlertBannerText.text = "[ALRT] " + message + " (" + hhmm + ")"
        alertBanner.visibility = View.VISIBLE
    }

    private fun evaluateLocalAlertsAsync() {
        val quotesSnapshot = allQuotesBySymbol.values.toList()
        if (quotesSnapshot.isEmpty()) return
        val rules = AlertStore.loadRules(this)
        if (rules.isEmpty()) return
        val quotesJson = AlertStore.quotesToJsonString(quotesSnapshot)
        val rulesJson = AlertStore.toJsonString(rules)
        val nowSec = System.currentTimeMillis() / 1000L
        ioExecutor.execute {
            try {
                val resRaw = CoreBridge.evaluateAlertsJson(quotesJson, rulesJson, nowSec)
                val obj = JSONObject(resRaw)
                if (obj.optBoolean("ok", false)) {
                    val updatedRules = AlertStore.fromJsonArray(obj.optJSONArray("rules"))
                    AlertStore.saveRules(this, updatedRules)
                    val trigArr = obj.optJSONArray("triggered")
                    if (trigArr != null && trigArr.length() > 0) {
                        val firstMsg = trigArr.optJSONObject(0)?.optString("message", "") ?: ""
                        if (firstMsg.isNotEmpty()) {
                            mainHandler.post {
                                if (isFinishing || isDestroyed) return@post
                                showAlertBanner(firstMsg)
                            }
                        }
                    }
                }
            } catch (_: Exception) {
            }
        }
    }

    private fun parseThemeArray(arr: JSONArray?): List<ThemeSummaryUi> {
        if (arr == null) return emptyList()
        val out = mutableListOf<ThemeSummaryUi>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val symsArr = o.optJSONArray("symbols")
            val syms = mutableListOf<String>()
            if (symsArr != null) {
                for (j in 0 until symsArr.length()) {
                    syms.add(symsArr.optString(j, ""))
                }
            }
            out.add(
                ThemeSummaryUi(
                    id = o.optString("id", ""),
                    nameKo = o.optString("name_ko", ""),
                    symbols = syms,
                    avgChangePct = o.optDouble("avg_change_pct", 0.0),
                    count = o.optInt("count", 0)
                )
            )
        }
        return out
    }

    private fun parseEcoArray(arr: JSONArray?): List<EcoEventUi> {
        if (arr == null) return emptyList()
        val out = mutableListOf<EcoEventUi>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            out.add(
                EcoEventUi(
                    date = o.optString("date", ""),
                    mmDd = o.optString("mm_dd", ""),
                    titleKo = o.optString("title_ko", ""),
                    importance = o.optString("importance", ""),
                    dDay = o.optLong("d_day", 0L),
                    dDayLabel = o.optString("d_day_label", "")
                )
            )
        }
        return out
    }
}
