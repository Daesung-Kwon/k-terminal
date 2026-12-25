package com.kterminal.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.annotation.SuppressLint
import android.util.AttributeSet
import android.util.TypedValue
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.ViewConfiguration
import androidx.core.content.ContextCompat
import java.util.Locale
import kotlin.math.abs

/**
 * Android 7 경량 캔들 + MA5/MA20 + 거래량 히스토그램 + 트레이더 렌즈 수평선 + 매물대 오버레이 차트 뷰
 * + 터치 크로스헤어 / OHLCV 미니 HUD
 * + 인덱스 슬라이싱 핀치 줌·팬·더블탭 초기화
 * (onDraw 내 객체 할당 0건)
 */
class CandleChartView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    companion object {
        private const val KIND_RES_STOP = 0
        private const val KIND_SUPPORT = 1
        private const val KIND_TARGET = 2
        private const val MAX_OVERLAY_LEVELS = 16
        private const val MAX_EDGE_BADGES = 4
        private const val MAX_VP_BINS = 64
        private const val VP_MAX_WIDTH_FRAC = 0.25f
        private const val VP_POC_LABEL = "POC"
    }

    private val density = resources.displayMetrics.density
    // API 34+ scaledDensity 폐기. applyDimension(COMPLEX_UNIT_SP)는 minSdk 24에서도 동작한다.
    private val sp = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_SP,
        1f,
        resources.displayMetrics
    )

    private val colorUp = ContextCompat.getColor(context, R.color.kt_up)
    private val colorDown = ContextCompat.getColor(context, R.color.kt_down)
    private val colorFlat = ContextCompat.getColor(context, R.color.kt_flat)
    private val colorAmber = ContextCompat.getColor(context, R.color.kt_amber)

    private val upBodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = colorUp
    }
    private val downBodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = colorDown
    }
    private val flatBodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = colorFlat
    }
    private val upWickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.2f * density
        color = colorUp
    }
    private val downWickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.2f * density
        color = colorDown
    }
    private val flatWickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.2f * density
        color = colorFlat
    }
    private val volUpPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = (colorUp and 0x00FFFFFF) or 0x66000000
    }
    private val volDownPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = (colorDown and 0x00FFFFFF) or 0x66000000
    }
    private val ma5Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.6f * density
        color = ContextCompat.getColor(context, R.color.kt_text_body)
    }
    private val ma20Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.4f * density
        color = ContextCompat.getColor(context, R.color.kt_text_secondary)
    }
    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f * density
        color = ContextCompat.getColor(context, R.color.kt_divider)
    }
    // API 24 GPU 가속 유지를 위해 PREV 기준선은 실선만 쓴다. DashPathEffect 금지.
    private val prevClosePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f * density
        color = 0x88788296.toInt()
    }
    private val prevPillBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xFF000000.toInt()
    }
    private val prevPillBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f * density
        color = 0xFF8B98A5.toInt()
    }
    private val prevPillTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF8B98A5.toInt()
        textSize = 8.5f * sp
        typeface = Typeface.MONOSPACE
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.kt_text_secondary)
        textSize = 10.5f * sp
        typeface = Typeface.MONOSPACE
    }
    private val legendMa5Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.kt_text_body)
        textSize = 10.5f * sp
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    }
    private val legendMa20Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.kt_text_secondary)
        textSize = 10.5f * sp
        typeface = Typeface.MONOSPACE
    }

    // Pre-allocated Trader Lens overlay paints & reusable RectF (zero allocation in onDraw)
    private val levelDashEffect = DashPathEffect(floatArrayOf(6f * density, 4f * density), 0f)
    private val levelResPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.3f * density
        color = colorUp
        pathEffect = levelDashEffect
    }
    private val levelSupPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.3f * density
        color = colorDown
        pathEffect = levelDashEffect
    }
    private val levelTgtPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.3f * density
        color = colorAmber
        pathEffect = levelDashEffect
    }
    private val levelTextResPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = colorUp
        textSize = 9.5f * sp
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    }
    private val levelTextSupPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = colorDown
        textSize = 9.5f * sp
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    }
    private val levelTextTgtPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = colorAmber
        textSize = 9.5f * sp
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    }
    private val levelBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xD9000000.toInt()
    }
    private val edgeBadgeBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xE60D1014.toInt()
    }
    private val edgeBadgeBorderResPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f * density
        color = colorUp
    }
    private val edgeBadgeBorderSupPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f * density
        color = colorDown
    }
    private val edgeBadgeBorderTgtPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f * density
        color = colorAmber
    }
    private val tmpRect = RectF()
    private val hudRect = RectF()
    private val closeBadgeRect = RectF()

    // 터치 크로스헤어 · OHLCV HUD: Paint/RectF 사전 할당, onDraw 할당 0건
    // API 24 하드웨어 가속 drawLine은 DashPathEffect에서 소프트웨어 폴백이 나므로 실선만 쓴다.
    private val crosshairPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f * density
        color = 0x99F5A623.toInt()
    }
    private val hudBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xE6000000.toInt()
    }
    private val hudBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f * density
        color = 0xFFF5A623.toInt()
    }
    private val hudTimePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFE7E9EA.toInt()
        textSize = 10f * sp
        typeface = Typeface.MONOSPACE
    }
    private val hudUpPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = colorUp
        textSize = 10f * sp
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    }
    private val hudDownPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = colorDown
        textSize = 10f * sp
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    }
    private val hudFlatPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = colorFlat
        textSize = 10f * sp
        typeface = Typeface.MONOSPACE
    }
    private val hudOhlcvPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFE7E9EA.toInt()
        textSize = 9.5f * sp
        typeface = Typeface.MONOSPACE
    }
    private val closeBadgeBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xFFF5A623.toInt()
    }
    private val closeBadgeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF000000.toInt()
        textSize = 10f * sp
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    }
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var crosshairOn = false
    private var crosshairIndex = -1
    private var touchDownX = 0f
    private var touchDownY = 0f
    private var touchMoved = false
    private var chartRange = "1D"
    private var hudTime = ""
    private var hudPct = ""
    private var hudOhlcv = ""
    private var hudClose = ""
    private var hudPctSign = 0
    private var hudTimeW = 0f
    private var hudPctW = 0f
    private var hudOhlcvW = 0f
    private var hudCloseW = 0f
    private var hudPlaceRight = false
    private val hudPadH = 5f * density
    private val hudPadV = 3f * density
    private val hudLineGap = 2f * density
    private val hudTimeGap = 8f * density
    private val hudBoxH = hudTimePaint.textSize + hudOhlcvPaint.textSize + hudPadV * 2f + hudLineGap
    private val closeBadgePadH = 3f * density
    private val closeBadgeH = 13f * density

    // 줌 뷰포트: 리스트 복사·Canvas.scale 없이 [visibleStart, visibleEnd)만 순회한다.
    private val viewport = ChartViewport()
    private var scaling = false
    private var panning = false
    private var panLastX = 0f
    private var pinchLastFocusFrac = 0.5f
    private var zoomPillHit = false
    private var longPressCrosshair = false
    private var suppressTapAction = false
    private val zoomPillRect = RectF()
    private var zoomPillLabelW = 0f
    private val zoomPillBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xFF000000.toInt()
    }
    private val zoomPillBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f * density
        color = 0xFFF5A623.toInt()
    }
    private val zoomPillTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFF5A623.toInt()
        textSize = 10f * sp
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    }
    private val zoomPillPadH = 5f * density
    private val zoomPillH = 16f * density
    private val zoomHitMinPx = ChartZoomHit.minHitPx(density)
    var onZoomChanged: ((isZoomed: Boolean) -> Unit)? = null
    private var lastZoomNotified = false
    private val scaleDetector = ScaleGestureDetector(
        context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScaleBegin(detector: ScaleGestureDetector): Boolean {
                if (!zoomGesturesEnabled()) return false
                scaling = true
                panning = false
                longPressCrosshair = false
                hideCrosshair(invalidateView = false)
                dropStaticCache()
                parent?.requestDisallowInterceptTouchEvent(true)
                pinchLastFocusFrac = focusFractionOf(detector.focusX)
                return true
            }

            override fun onScale(detector: ScaleGestureDetector): Boolean {
                if (!zoomGesturesEnabled()) return false
                val frac = focusFractionOf(detector.focusX)
                var changed = viewport.zoomAt(detector.scaleFactor, pinchLastFocusFrac)
                val panFrac = pinchLastFocusFrac - frac
                pinchLastFocusFrac = frac
                if (panFrac != 0f && viewport.panBy(panFrac)) changed = true
                if (changed) applyViewportChange()
                notifyZoomChanged()
                return true
            }

            override fun onScaleEnd(detector: ScaleGestureDetector) {
                scaling = false
            }
        }
    )
    private val gestureDetector = GestureDetector(
        context,
        object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean = true

            override fun onDoubleTap(e: MotionEvent): Boolean {
                if (!viewport.isZoomed || !zoomGesturesEnabled()) return false
                suppressTapAction = true
                resetViewport()
                return true
            }

            override fun onLongPress(e: MotionEvent) {
                if (!viewport.isZoomed || scaling || !zoomGesturesEnabled()) return
                longPressCrosshair = true
                panning = false
                dropStaticCache()
                selectCrosshairAt(e.x)
            }
        }
    )

    // 드래그 중에만 유지하는 정적 차트 캐시. RGB_565 ~980×500 ≈ 0.9MB, 종료 시 recycle.
    private var staticCache: Bitmap? = null
    private val cacheCanvas = Canvas()
    private var cacheW = 0
    private var cacheH = 0

    // 매물대 오버레이: Paint/버퍼 사전 생성, onDraw 할당 0건. 토글 OFF면 그리기 생략.
    private val vpBarPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0x338B98A5
    }
    private val vpPocBarPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0x38F59E0B
    }
    private val vpPocLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f * density
        color = 0x99F59E0B.toInt()
        pathEffect = DashPathEffect(floatArrayOf(4f * density, 3f * density), 0f)
    }
    private val vpPocLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFF59E0B.toInt()
        textSize = 8.5f * sp
        typeface = Typeface.MONOSPACE
    }
    private val vpPocLabelBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xFF000000.toInt()
    }
    private val vpPocLabelBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f * density
        color = colorAmber
    }
    private val vpPocLabelWidth = vpPocLabelPaint.measureText(VP_POC_LABEL)
    private val vpMinBarH = 0.7f * density
    private val vpLows = DoubleArray(MAX_VP_BINS)
    private val vpHighs = DoubleArray(MAX_VP_BINS)
    private val vpRatios = FloatArray(MAX_VP_BINS)
    private var vpCount = 0
    private var vpPocIndex = -1
    private var vpPocPrice = Double.NaN
    private var pocPillVisible = false
    private var pocPillTop = 0f
    private var pocPillH = 0f
    private var prevPillLabel = ""
    private var prevPillLabelW = 0f
    // v1.3.0 r3: 포지션 배지 불투명 다크 배경 (캔들·축 라벨 비침 방지)
    private val posBadgeBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xFF0D1014.toInt()
    }

    // v1.3.0 내 포지션 수평선 (평단 앰버 · 목표 빨강 · 손절 파랑). Paint/버퍼 사전 생성, onDraw 할당 0건
    private val posUp = 0xFFFF3B30.toInt()
    private val posDown = 0xFF3B82F6.toInt()
    private val posAvgLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.3f * density
        color = colorAmber
        pathEffect = levelDashEffect
    }
    private val posTgtLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.3f * density
        color = posUp
        pathEffect = levelDashEffect
    }
    private val posStopLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.3f * density
        color = posDown
        pathEffect = levelDashEffect
    }
    private val posAvgTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = colorAmber
        textSize = 9.5f * sp
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    }
    private val posTgtTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = posUp
        textSize = 9.5f * sp
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    }
    private val posStopTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = posDown
        textSize = 9.5f * sp
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    }
    private val posTgtBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f * density
        color = posUp
    }
    private val posStopBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f * density
        color = posDown
    }

    private var posAvg = 0.0
    private var posTarget = 0.0
    private var posStop = 0.0
    private var posCount = 0
    private val posPrices = DoubleArray(3)
    private val posKinds = IntArray(3) // 0 평단, 1 목표, 2 손절
    private val posLabels = Array(3) { "" }
    private val posInRange = BooleanArray(3)
    private val posLabelY = FloatArray(3)
    private val lensLabelYs = FloatArray(MAX_OVERLAY_LEVELS)
    private var lensLabelCount = 0
    private val posTopIdx = IntArray(3)
    private var posTopCount = 0
    private val posBotIdx = IntArray(3)
    private var posBotCount = 0
    // v1.3.0 r3: 우측 Y축 가격 라벨(상·중·하) 세로 중심·가로 시작 위치 (배지 겹침 회피용, 할당 없음)
    private val axisLabelCy = FloatArray(3)
    private val axisLabelLx = FloatArray(3)
    private val axisLabelW = FloatArray(3)

    /** 포지션 수평선 설정. null 또는 0 이하는 미표시. */
    fun setPositionLines(avg: Double?, target: Double?, stop: Double?) {
        posAvg = avg ?: 0.0
        posTarget = target ?: 0.0
        posStop = stop ?: 0.0
        recomputeBoundsAndOverlays()
        dropStaticCache()
        invalidate()
    }

    fun clearPositionLines() {
        if (posAvg == 0.0 && posTarget == 0.0 && posStop == 0.0) return
        posAvg = 0.0
        posTarget = 0.0
        posStop = 0.0
        recomputeBoundsAndOverlays()
        dropStaticCache()
        invalidate()
    }

    private fun posLinePaint(k: Int): Paint = when (k) {
        1 -> posTgtLinePaint
        2 -> posStopLinePaint
        else -> posAvgLinePaint
    }

    private fun posTextPaint(k: Int): Paint = when (k) {
        1 -> posTgtTextPaint
        2 -> posStopTextPaint
        else -> posAvgTextPaint
    }

    private fun posBorderPaint(k: Int): Paint = when (k) {
        1 -> posTgtBorderPaint
        2 -> posStopBorderPaint
        else -> edgeBadgeBorderTgtPaint
    }

    private fun posName(k: Int): String = when (k) {
        1 -> "목표"
        2 -> "손절"
        else -> "평단"
    }

    private val ma5Path = Path()
    private val ma20Path = Path()

    private var opens = DoubleArray(0)
    private var highs = DoubleArray(0)
    private var lows = DoubleArray(0)
    private var closes = DoubleArray(0)
    private var volumes = LongArray(0)
    private var timestamps = LongArray(0)
    private var ma5 = DoubleArray(0)
    private var ma20 = DoubleArray(0)
    private var prevClose: Double? = null
    private var currentCurrency: String = "USD"

    private var rawCandleMin = Double.MAX_VALUE
    private var rawCandleMax = -Double.MAX_VALUE

    private var minPrice = 0.0
    private var maxPrice = 1.0
    private var maxVol = 1L

    private var lblMaxPrice = ""
    private var lblMidPrice = ""
    private var lblMinPrice = ""
    private var lblMaxVol = ""

    // Pre-allocated overlay buffers (reused across calls, never allocated in onDraw)
    private var activeOverlayLevels: List<PriceLevel> = emptyList()
    private val inRangePrices = DoubleArray(MAX_OVERLAY_LEVELS)
    private val inRangeKinds = IntArray(MAX_OVERLAY_LEVELS)
    private val inRangeLabels = Array(MAX_OVERLAY_LEVELS) { "" }
    private var inRangeCount = 0

    private val topBadgeLabels = Array(MAX_EDGE_BADGES) { "" }
    private val topBadgeKinds = IntArray(MAX_EDGE_BADGES)
    private var topBadgeCount = 0

    private val botBadgeLabels = Array(MAX_EDGE_BADGES) { "" }
    private val botBadgeKinds = IntArray(MAX_EDGE_BADGES)
    private var botBadgeCount = 0

    fun setOverlayLevels(levels: List<PriceLevel>) {
        activeOverlayLevels = levels
        recomputeBoundsAndOverlays()
        dropStaticCache()
        invalidate()
    }

    fun clearOverlayLevels() {
        if (activeOverlayLevels.isEmpty()) return
        activeOverlayLevels = emptyList()
        recomputeBoundsAndOverlays()
        dropStaticCache()
        invalidate()
    }

    /** 매물대 구간을 고정 버퍼에 복사한다. count<=0 이면 오버레이를 끈다. */
    fun setVolumeProfile(
        lows: DoubleArray,
        highs: DoubleArray,
        ratios: FloatArray,
        count: Int,
        pocIndex: Int,
        pocPrice: Double
    ) {
        val n = minOf(count, lows.size, highs.size, ratios.size, MAX_VP_BINS)
        if (n <= 0) {
            clearVolumeProfile()
            return
        }
        for (i in 0 until n) {
            vpLows[i] = lows[i]
            vpHighs[i] = highs[i]
            val r = ratios[i]
            vpRatios[i] = if (r.isFinite()) r.coerceIn(0f, 1f) else 0f
        }
        vpCount = n
        vpPocIndex = if (pocIndex in 0 until n) pocIndex else -1
        vpPocPrice = pocPrice
        dropStaticCache()
        invalidate()
    }

    fun clearVolumeProfile() {
        if (vpCount == 0 && vpPocIndex < 0) return
        vpCount = 0
        vpPocIndex = -1
        vpPocPrice = Double.NaN
        dropStaticCache()
        invalidate()
    }

    fun setCandles(
        o: DoubleArray,
        h: DoubleArray,
        l: DoubleArray,
        c: DoubleArray,
        v: LongArray,
        prev: Double?,
        currency: String,
        ts: LongArray? = null
    ) {
        opens = o
        highs = h
        lows = l
        closes = c
        volumes = v
        prevClose = prev
        currentCurrency = currency

        val n = c.size
        timestamps = LongArray(n)
        if (ts != null) {
            val copyN = minOf(n, ts.size)
            for (i in 0 until copyN) timestamps[i] = ts[i]
        }
        rebuildPrevPillLabel()
        hideCrosshair(invalidateView = false)
        ma5 = DoubleArray(n) { Double.NaN }
        ma20 = DoubleArray(n) { Double.NaN }

        var sum5 = 0.0
        var sum20 = 0.0
        var minP = Double.MAX_VALUE
        var maxP = -Double.MAX_VALUE
        var maxV = 0L

        for (i in 0 until n) {
            if (l[i] < minP) minP = l[i]
            if (h[i] > maxP) maxP = h[i]
            if (v[i] > maxV) maxV = v[i]

            sum5 += c[i]
            if (i >= 5) sum5 -= c[i - 5]
            if (i >= 4) ma5[i] = sum5 / 5.0

            sum20 += c[i]
            if (i >= 20) sum20 -= c[i - 20]
            if (i >= 19) ma20[i] = sum20 / 20.0
        }

        if (prev != null && prev > 0.0) {
            if (prev < minP) minP = prev
            if (prev > maxP) maxP = prev
        }

        rawCandleMin = minP
        rawCandleMax = maxP
        maxVol = if (maxV > 0L) maxV else 1L
        lblMaxVol = if (maxV > 0L) Formatters.formatVolumeCompact(maxV, currency) else ""

        viewport.setTotalCount(n)
        viewport.reset()
        zoomPillLabelW = 0f
        zoomPillRect.setEmpty()
        notifyZoomChanged()
        recomputeBoundsAndOverlays()
        dropStaticCache()
        invalidate()
    }

    /** Q2/F5가 같은 기간 규칙을 쓰도록 차트 레인지를 맞춘다. */
    fun setChartRange(range: String) {
        val next = ChartSessionSync.normalizeRange(range)
        if (chartRange == next) return
        chartRange = next
        hideCrosshair(invalidateView = false)
        viewport.reset()
        zoomPillLabelW = 0f
        zoomPillRect.setEmpty()
        notifyZoomChanged()
        if (closes.size >= 2) recomputeVisiblePriceBounds()
        dropStaticCache()
        invalidate()
    }

    private fun rebuildPrevPillLabel() {
        val pc = prevClose
        if (pc != null && pc > 0.0 && pc.isFinite()) {
            prevPillLabel = ChartPrevClose.formatPill(pc, currentCurrency)
            prevPillLabelW = prevPillTextPaint.measureText(prevPillLabel)
        } else {
            prevPillLabel = ""
            prevPillLabelW = 0f
        }
    }

    private fun kindCode(kind: String): Int {
        return when (kind.lowercase(Locale.US)) {
            "support" -> KIND_SUPPORT
            "target" -> KIND_TARGET
            else -> KIND_RES_STOP // resistance, stop
        }
    }

    private fun kindKo(kind: String): String {
        return when (kind.lowercase(Locale.US)) {
            "support" -> "지지"
            "target" -> "목표"
            "stop" -> "손절"
            else -> "저항"
        }
    }

    private fun formatOverlayPrice(price: Double, currency: String): String {
        return if (currency.equals("KRW", ignoreCase = true) || price >= 1000.0) {
            String.format(Locale.US, "%,.0f", price)
        } else if (abs(price - price.toLong().toDouble()) < 1e-6) {
            String.format(Locale.US, "%.0f", price)
        } else {
            String.format(Locale.US, "%.2f", price)
        }
    }

    private fun recomputeBoundsAndOverlays() {
        inRangeCount = 0
        topBadgeCount = 0
        botBadgeCount = 0
        posCount = 0
        posTopCount = 0
        posBotCount = 0

        if (closes.isEmpty() || rawCandleMin == Double.MAX_VALUE) {
            minPrice = 0.0
            maxPrice = 1.0
            lblMaxPrice = ""
            lblMidPrice = ""
            lblMinPrice = ""
            return
        }

        var minP = rawCandleMin
        var maxP = rawCandleMax

        // ±5% Y-axis distortion guard relative to candle low/high (v1.2.1 CDO: 원거리 레벨은 엣지 배지로)
        val lowerLimit = rawCandleMin * 0.95
        val upperLimit = rawCandleMax * 1.05

        for (lvl in activeOverlayLevels) {
            val p = lvl.price
            if (p <= 0.0 || p.isNaN()) continue
            val kc = kindCode(lvl.kind)
            val ko = kindKo(lvl.kind)
            val pStr = formatOverlayPrice(p, currentCurrency)
            when {
                p > upperLimit -> {
                    if (topBadgeCount < MAX_EDGE_BADGES) {
                        topBadgeLabels[topBadgeCount] = "▲ $ko $pStr"
                        topBadgeKinds[topBadgeCount] = kc
                        topBadgeCount++
                    }
                }
                p < lowerLimit -> {
                    if (botBadgeCount < MAX_EDGE_BADGES) {
                        botBadgeLabels[botBadgeCount] = "▼ $ko $pStr"
                        botBadgeKinds[botBadgeCount] = kc
                        botBadgeCount++
                    }
                }
                else -> {
                    if (inRangeCount < MAX_OVERLAY_LEVELS) {
                        inRangePrices[inRangeCount] = p
                        inRangeKinds[inRangeCount] = kc
                        inRangeLabels[inRangeCount] = "$ko $pStr"
                        inRangeCount++
                        if (p < minP) minP = p
                        if (p > maxP) maxP = p
                    }
                }
            }
        }

        // v1.3.0 포지션 수평선: 캔들 범위 ±5% 밖은 엣지 배지
        if (posAvg > 0.0 || posTarget > 0.0 || posStop > 0.0) {
            for (k in 0 until 3) {
                val p = when (k) {
                    1 -> posTarget
                    2 -> posStop
                    else -> posAvg
                }
                if (p <= 0.0 || p.isNaN()) continue
                val idx = posCount
                posPrices[idx] = p
                posKinds[idx] = k
                posLabels[idx] = posName(k) + " " + formatOverlayPrice(p, currentCurrency)
                when {
                    p > upperLimit -> {
                        posInRange[idx] = false
                        posTopIdx[posTopCount++] = idx
                    }
                    p < lowerLimit -> {
                        posInRange[idx] = false
                        posBotIdx[posBotCount++] = idx
                    }
                    else -> {
                        posInRange[idx] = true
                        if (p < minP) minP = p
                        if (p > maxP) maxP = p
                    }
                }
                posCount++
            }
        }

        val pad = if (maxP - minP < 1e-6) (maxP * 0.01).coerceAtLeast(1.0) else (maxP - minP) * 0.06
        minPrice = (minP - pad).coerceAtLeast(0.0)
        maxPrice = maxP + pad

        val midP = (maxPrice + minPrice) * 0.5
        lblMaxPrice = Formatters.formatPrice(maxPrice, currentCurrency)
        lblMidPrice = Formatters.formatPrice(midP, currentCurrency)
        lblMinPrice = Formatters.formatPrice(minPrice, currentCurrency)
    }

    private fun linePaintForKind(kind: Int): Paint {
        return when (kind) {
            KIND_SUPPORT -> levelSupPaint
            KIND_TARGET -> levelTgtPaint
            else -> levelResPaint
        }
    }

    private fun textPaintForKind(kind: Int): Paint {
        return when (kind) {
            KIND_SUPPORT -> levelTextSupPaint
            KIND_TARGET -> levelTextTgtPaint
            else -> levelTextResPaint
        }
    }

    private fun borderPaintForKind(kind: Int): Paint {
        return when (kind) {
            KIND_SUPPORT -> edgeBadgeBorderSupPaint
            KIND_TARGET -> edgeBadgeBorderTgtPaint
            else -> edgeBadgeBorderResPaint
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        dropStaticCache()
    }

    override fun onDetachedFromWindow() {
        dropStaticCache()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val n = closes.size
        if (n < 2) return
        if (benchOn && benchIdx.size >= 2) {
            drawBenchmarkMode(canvas)
            return
        }

        if (crosshairOn && crosshairIndex >= 0) {
            val cached = obtainStaticCache()
            if (cached != null) {
                canvas.drawBitmap(cached, 0f, 0f, null)
                val padLeft = 8f * density
                val padRight = 64f * density
                val padTop = 20f * density
                val plotW = width - padLeft - padRight
                val totalH = height - padTop - 8f * density
                if (plotW > 0f && totalH > 0f) {
                    val priceH = totalH * 0.72f
                    val gapH = totalH * 0.06f
                    val volTop = padTop + priceH + gapH
                    val volBottom = volTop + totalH * 0.22f
                    val priceSpan = if (maxPrice - minPrice < 1e-9) 1.0 else (maxPrice - minPrice)
                    drawCrosshairHud(canvas, padLeft, plotW, padTop, priceH, volBottom, priceSpan)
                }
                return
            }
        }

        drawChartContent(canvas, includeCrosshair = true)
    }

    private fun drawChartContent(canvas: Canvas, includeCrosshair: Boolean) {
        val n = closes.size
        if (n < 2) return
        val padLeft = 8f * density
        val padRight = 64f * density
        val padTop = 20f * density
        val padBottom = 8f * density

        val plotW = width - padLeft - padRight
        val totalH = height - padTop - padBottom
        if (plotW <= 0f || totalH <= 0f) return

        val priceH = totalH * 0.72f
        val gapH = totalH * 0.06f
        val volTop = padTop + priceH + gapH
        val volH = totalH * 0.22f
        val volBottom = volTop + volH

        // Top-left MA legend: MA5 (#E7E9EA white) vs MA20 (#8B98A5 gray), zero allocation
        val legendY = 10f * density
        canvas.drawLine(padLeft, legendY, padLeft + 10f * density, legendY, ma5Paint)
        canvas.drawText("MA5", padLeft + 13f * density, 13.5f * density, legendMa5Paint)
        val ma20StartX = padLeft + 46f * density
        canvas.drawLine(ma20StartX, legendY, ma20StartX + 10f * density, legendY, ma20Paint)
        canvas.drawText("MA20", ma20StartX + 13f * density, 13.5f * density, legendMa20Paint)

        // Price grid (top, mid, bottom)
        val midY = padTop + priceH * 0.5f
        val botY = padTop + priceH
        canvas.drawLine(padLeft, padTop, padLeft + plotW, padTop, gridPaint)
        canvas.drawLine(padLeft, midY, padLeft + plotW, midY, gridPaint)
        canvas.drawLine(padLeft, botY, padLeft + plotW, botY, gridPaint)

        val labelX = padLeft + plotW + 6f * density
        canvas.drawText(lblMaxPrice, labelX, padTop + 4f * density, labelPaint)
        canvas.drawText(lblMidPrice, labelX, midY + 4f * density, labelPaint)
        canvas.drawText(lblMinPrice, labelX, botY + 3f * density, labelPaint)
        val axisHalf = 5.5f * sp
        axisLabelCy[0] = padTop + 4f * density - axisHalf * 0.7f
        axisLabelCy[1] = midY + 4f * density - axisHalf * 0.7f
        axisLabelCy[2] = botY + 3f * density - axisHalf * 0.7f
        axisLabelLx[0] = labelX
        axisLabelLx[1] = if (lblMidPrice.isEmpty()) Float.MAX_VALUE else labelX
        axisLabelLx[2] = labelX
        axisLabelW[0] = labelPaint.measureText(lblMaxPrice)
        axisLabelW[1] = labelPaint.measureText(lblMidPrice)
        axisLabelW[2] = labelPaint.measureText(lblMinPrice)

        // Volume section divider & label
        canvas.drawLine(padLeft, volTop, padLeft + plotW, volTop, gridPaint)
        canvas.drawLine(padLeft, volBottom, padLeft + plotW, volBottom, gridPaint)
        if (lblMaxVol.isNotEmpty()) {
            canvas.drawText(lblMaxVol, labelX, volTop + 10f * density, labelPaint)
        }

        val priceSpan = if (maxPrice - minPrice < 1e-9) 1.0 else (maxPrice - minPrice)

        // 1D 전일 종가 실선 기준선. 1W/1M/3M에서는 그리지 않는다.
        val pc = prevClose
        if (ChartPrevClose.visible(chartRange, pc, minPrice, maxPrice) && pc != null) {
            val py = ChartPrevClose.yForPrice(pc, minPrice, maxPrice, padTop, priceH)
            canvas.drawLine(padLeft, py, padLeft + plotW, py, prevClosePaint)
        }

        // 매물대 막대는 캔들 뒤에 깔아 시인성을 유지한다.
        drawVolumeProfileBars(canvas, padLeft, plotW, padTop, priceH, botY, priceSpan)

        // Candlesticks + Volume histogram: 보이는 정수 구간만 순회한다.
        val visStart = viewport.visibleStart.coerceIn(0, n)
        val visEnd = viewport.visibleEnd.coerceIn(visStart, n)
        val visCount = visEnd - visStart
        if (visCount < 2) return
        val step = plotW / visCount.toFloat()
        val halfBody = (step * 0.34f).coerceIn(1.5f * density, 7f * density)
        val minBodyH = 1.5f * density

        ma5Path.reset()
        ma20Path.reset()
        var ma5Started = false
        var ma20Started = false

        for (i in visStart until visEnd) {
            val cx = padLeft + ((i - visStart) + 0.5f) * step
            val o = opens[i]
            val h = highs[i]
            val l = lows[i]
            val c = closes[i]

            val yHigh = padTop + ((maxPrice - h) / priceSpan).toFloat() * priceH
            val yLow = padTop + ((maxPrice - l) / priceSpan).toFloat() * priceH
            val yOpen = padTop + ((maxPrice - o) / priceSpan).toFloat() * priceH
            val yClose = padTop + ((maxPrice - c) / priceSpan).toFloat() * priceH

            val isUp = c > o + 1e-9
            val isDown = c < o - 1e-9
            val bodyPaint = when {
                isUp -> upBodyPaint
                isDown -> downBodyPaint
                else -> flatBodyPaint
            }
            val wickPaint = when {
                isUp -> upWickPaint
                isDown -> downWickPaint
                else -> flatWickPaint
            }

            // Wick
            canvas.drawLine(cx, yHigh, cx, yLow, wickPaint)

            // Body
            val topB = if (yOpen < yClose) yOpen else yClose
            var botB = if (yOpen > yClose) yOpen else yClose
            if (botB - topB < minBodyH) botB = topB + minBodyH
            canvas.drawRect(cx - halfBody, topB, cx + halfBody, botB, bodyPaint)

            // Volume bar
            val vol = volumes[i]
            if (vol > 0L) {
                val barH = (vol.toDouble() / maxVol.toDouble()).toFloat() * volH
                val vPaint = if (isDown) volDownPaint else volUpPaint
                canvas.drawRect(cx - halfBody, volBottom - barH, cx + halfBody, volBottom, vPaint)
            }

            // MA5 & MA20 paths
            val m5 = ma5[i]
            if (!m5.isNaN()) {
                val my5 = padTop + ((maxPrice - m5) / priceSpan).toFloat() * priceH
                if (!ma5Started) {
                    ma5Path.moveTo(cx, my5)
                    ma5Started = true
                } else {
                    ma5Path.lineTo(cx, my5)
                }
            }
            val m20 = ma20[i]
            if (!m20.isNaN()) {
                val my20 = padTop + ((maxPrice - m20) / priceSpan).toFloat() * priceH
                if (!ma20Started) {
                    ma20Path.moveTo(cx, my20)
                    ma20Started = true
                } else {
                    ma20Path.lineTo(cx, my20)
                }
            }
        }

        if (ma20Started) canvas.drawPath(ma20Path, ma20Paint)
        if (ma5Started) canvas.drawPath(ma5Path, ma5Paint)

        drawVolumeProfilePoc(canvas, padLeft, plotW, padTop, priceH, priceSpan)
        drawPrevClosePill(canvas, padLeft, padTop, priceH)

        // v1.4.0 ECO 마커 (캔들 뒤가 아닌 위에 점선, 플롯 영역 내부)
        drawEcoMarkers(canvas, padLeft, plotW, padTop, botY, visStart, visCount)

        // Trader Lens horizontal dashed overlays (zero allocation)
        val plotRight = padLeft + plotW
        var lastLabelY = -9999f
        val minLabelGap = 13f * density
        lensLabelCount = 0
        val pillPadH = 4f * density
        val pillH = 13f * density
        for (i in 0 until inRangeCount) {
            val lp = inRangePrices[i]
            if (lp < minPrice || lp > maxPrice) continue
            val ly = padTop + ((maxPrice - lp) / priceSpan).toFloat() * priceH
            val kc = inRangeKinds[i]
            canvas.drawLine(padLeft, ly, plotRight, ly, linePaintForKind(kc))

            // Draw right-aligned level label inside plot right edge without vertical collision
            if (abs(ly - lastLabelY) >= minLabelGap) {
                val tPaint = textPaintForKind(kc)
                val lbl = inRangeLabels[i]
                val tw = tPaint.measureText(lbl)
                val rx = plotRight - 2f * density
                val lx = (rx - tw - pillPadH * 2f).coerceAtLeast(padLeft + 2f * density)
                val boxTop = (ly - pillH * 0.5f).coerceIn(padTop + 1f * density, botY - pillH - 1f * density)
                tmpRect.set(lx, boxTop, rx, boxTop + pillH)
                canvas.drawRect(tmpRect, levelBgPaint)
                canvas.drawText(lbl, lx + pillPadH, boxTop + pillH - 3f * density, tPaint)
                lastLabelY = ly
                if (lensLabelCount < lensLabelYs.size) {
                    lensLabelYs[lensLabelCount++] = ly
                }
            }
        }

        // v1.3.0 내 포지션 수평선 + 우측 배지 (렌즈 배지와 최소 18dp 세로 간격 클램프)
        if (posCount > 0) {
            val posGap = 18f * density
            val posPillH = 13f * density
            for (i in 0 until posCount) {
                if (!posInRange[i]) continue
                val lp = posPrices[i]
                if (lp < minPrice || lp > maxPrice) continue
                val ly = padTop + ((maxPrice - lp) / priceSpan).toFloat() * priceH
                val k = posKinds[i]
                canvas.drawLine(padLeft, ly, plotRight, ly, posLinePaint(k))

                // 렌즈 우측 배지와 18dp, 다른 포지션 배지와 배지 높이만큼 떨어지도록 가장 가까운 빈 자리 탐색
                val minY = padTop + 1f * density + posPillH * 0.5f
                val maxY = botY - 1f * density - posPillH * 0.5f
                val stepY = 2f * density
                var cy = ly
                var best = Float.NaN
                var k2 = 0
                while (k2 < 80) {
                    val cands = if (k2 == 0) 1 else 2
                    for (c in 0 until cands) {
                        val cand = if (k2 == 0) ly else if (c == 0) ly + k2 * stepY else ly - k2 * stepY
                        if (cand < minY || cand > maxY) continue
                        var ok = true
                        for (j in 0 until lensLabelCount) {
                            if (abs(cand - lensLabelYs[j]) < posGap) { ok = false; break }
                        }
                        if (ok) {
                            for (j in 0 until i) {
                                if (posInRange[j] && abs(cand - posLabelY[j]) < posPillH + 1f * density) { ok = false; break }
                            }
                        }
                        if (ok) {
                            // 배지가 Y축 라벨과 가로로 겹치면 세로로 비켜 배치
                            val bLeft = (width - 2f * density) - posTextPaint(k).measureText(posLabels[i]) - pillPadH * 2f
                            for (j in 0 until 3) {
                                if (bLeft < axisLabelLx[j] + axisLabelW[j] + 2f * density &&
                                    abs(cand - axisLabelCy[j]) < posPillH * 0.5f + 5.5f * sp + 1f * density
                                ) { ok = false; break }
                            }
                        }
                        if (ok) { best = cand; break }
                    }
                    if (!best.isNaN()) break
                    k2++
                }
                cy = if (best.isNaN()) ly else best
                posLabelY[i] = cy
                val tPaint = posTextPaint(k)
                val lbl = posLabels[i]
                val tw = tPaint.measureText(lbl)
                // 우측 Y축 여백 끝선에 맞춰 우측 정렬 (캔들 영역 밖)
                val rx = (width - 2f * density).coerceAtLeast(plotRight)
                val lx = (rx - tw - pillPadH * 2f).coerceAtLeast(padLeft + 2f * density)
                val boxTop = (cy - posPillH * 0.5f).coerceIn(padTop + 1f * density, botY - posPillH - 1f * density)
                tmpRect.set(lx, boxTop, rx, boxTop + posPillH)
                canvas.drawRect(tmpRect, posBadgeBgPaint)
                canvas.drawRect(tmpRect, posBorderPaint(k))
                canvas.drawText(lbl, lx + pillPadH, boxTop + posPillH - 3f * density, tPaint)
            }
        }

        // Top edge badges for > +5% out-of-range levels (next to MA legend, zero allocation)
        if (topBadgeCount > 0) {
            var bx = ma20StartX + 44f * density
            val bTop = 2f * density
            val bBot = 16.5f * density
            val bPad = 4f * density
            for (i in 0 until topBadgeCount) {
                val lbl = topBadgeLabels[i]
                val kc = topBadgeKinds[i]
                val tPaint = textPaintForKind(kc)
                val tw = tPaint.measureText(lbl)
                val bw = tw + bPad * 2f
                if (bx + bw > plotRight) break
                tmpRect.set(bx, bTop, bx + bw, bBot)
                canvas.drawRect(tmpRect, edgeBadgeBgPaint)
                canvas.drawRect(tmpRect, borderPaintForKind(kc))
                canvas.drawText(lbl, bx + bPad, bBot - 3.5f * density, tPaint)
                bx += bw + 4f * density
            }
        }

        if (posTopCount > 0) {
            var bx = ma20StartX + 44f * density
            for (i in 0 until topBadgeCount) {
                bx += textPaintForKind(topBadgeKinds[i]).measureText(topBadgeLabels[i]) + 12f * density
            }
            val bTop = 2f * density
            val bBot = 16.5f * density
            val bPad = 4f * density
            for (n in 0 until posTopCount) {
                val idx = posTopIdx[n]
                val k = posKinds[idx]
                val tPaint = posTextPaint(k)
                val lbl = "▲ " + posName(k)
                val tw = tPaint.measureText(lbl)
                val bw = tw + bPad * 2f
                if (bx + bw > plotRight) break
                tmpRect.set(bx, bTop, bx + bw, bBot)
                canvas.drawRect(tmpRect, edgeBadgeBgPaint)
                canvas.drawRect(tmpRect, posBorderPaint(k))
                canvas.drawText(lbl, bx + bPad, bBot - 3.5f * density, tPaint)
                bx += bw + 4f * density
            }
        }

        // Bottom edge badges for < -5% out-of-range levels (bottom-left of price plot, zero allocation)
        if (botBadgeCount > 0) {
            var bx = padLeft + 2f * density
            val bBot = botY - 2f * density
            val bTop = bBot - 14.5f * density
            val bPad = 4f * density
            for (i in 0 until botBadgeCount) {
                val lbl = botBadgeLabels[i]
                val kc = botBadgeKinds[i]
                val tPaint = textPaintForKind(kc)
                val tw = tPaint.measureText(lbl)
                val bw = tw + bPad * 2f
                if (bx + bw > plotRight) break
                tmpRect.set(bx, bTop, bx + bw, bBot)
                canvas.drawRect(tmpRect, edgeBadgeBgPaint)
                canvas.drawRect(tmpRect, borderPaintForKind(kc))
                canvas.drawText(lbl, bx + bPad, bBot - 3.5f * density, tPaint)
                bx += bw + 4f * density
            }
        }

        if (posBotCount > 0) {
            var bx = padLeft + 2f * density
            for (i in 0 until botBadgeCount) {
                bx += textPaintForKind(botBadgeKinds[i]).measureText(botBadgeLabels[i]) + 12f * density
            }
            val bBot = botY - 2f * density
            val bTop = bBot - 14.5f * density
            val bPad = 4f * density
            for (n in 0 until posBotCount) {
                val idx = posBotIdx[n]
                val k = posKinds[idx]
                val tPaint = posTextPaint(k)
                val lbl = "▼ " + posName(k)
                val tw = tPaint.measureText(lbl)
                val bw = tw + bPad * 2f
                if (bx + bw > plotRight) break
                tmpRect.set(bx, bTop, bx + bw, bBot)
                canvas.drawRect(tmpRect, edgeBadgeBgPaint)
                canvas.drawRect(tmpRect, posBorderPaint(k))
                canvas.drawText(lbl, bx + bPad, bBot - 3.5f * density, tPaint)
                bx += bw + 4f * density
            }
        }

        drawZoomResetPill(canvas, padLeft, plotW, padTop)

        if (includeCrosshair) {
            drawCrosshairHud(canvas, padLeft, plotW, padTop, priceH, volBottom, priceSpan)
        }
    }

    // ================= v1.4.0 벤치마크 겹쳐보기 · ECO 마커 =================
    private val benchAssetPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f * density
        color = 0xFFE7E9EA.toInt()
        strokeJoin = Paint.Join.ROUND
    }
    private val benchComparePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * density
        color = 0xFF38BDF8.toInt()
        pathEffect = DashPathEffect(floatArrayOf(5f * density, 4f * density), 0f)
    }
    private val benchZeroPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f * density
        color = 0xFF2F3336.toInt()
        pathEffect = DashPathEffect(floatArrayOf(4f * density, 4f * density), 0f)
    }
    private val benchChipBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xE60D1014.toInt()
    }
    private val benchChipTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFE7E9EA.toInt()
        textSize = 10f * sp
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    }
    private val benchChipPosPaint = Paint(benchChipTextPaint).apply { color = 0xFFF4212E.toInt() }
    private val benchChipNegPaint = Paint(benchChipTextPaint).apply { color = 0xFF1D9BF0.toInt() }
    private val benchAxisPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF8B98A5.toInt()
        textSize = 10.5f * sp
        typeface = Typeface.MONOSPACE
    }
    private val ecoLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f * density
        color = 0xFF4B5563.toInt()
        pathEffect = DashPathEffect(floatArrayOf(3f * density, 3f * density), 0f)
    }
    private val ecoLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF9CA3AF.toInt()
        textSize = 8.5f * sp
        typeface = Typeface.MONOSPACE
    }
    private val benchAssetPath = Path()
    private val benchComparePath = Path()

    private var benchOn = false
    private var benchIdx = IntArray(0)
    private var benchAssetPct = DoubleArray(0)
    private var benchBenchPct = DoubleArray(0)
    private var benchChipHead = ""
    private var benchChipTail = ""
    private var benchChipAlphaPositive = true
    private var benchTotalN = 0

    private var ecoEnabled = false
    private val ecoIdx = IntArray(32)
    private val ecoLabels = Array(32) { "" }
    private val ecoPrio = IntArray(32)
    private var ecoCount = 0
    private var ecoTotalN = 0
    private val ecoShowLabel = BooleanArray(32)

    /** 벤치마크 겹쳐보기 ON. idx: 자산 캔들 인덱스, 기간 시작점 0% 기준 수익률. */
    fun setBenchmarkOverlay(
        idx: IntArray,
        assetPct: DoubleArray,
        benchPct: DoubleArray,
        totalCandles: Int,
        chipHead: String,
        chipTail: String,
        alphaPositive: Boolean
    ) {
        benchOn = idx.size >= 2
        benchIdx = idx
        benchAssetPct = assetPct
        benchBenchPct = benchPct
        benchTotalN = totalCandles
        benchChipHead = chipHead
        benchChipTail = chipTail
        benchChipAlphaPositive = alphaPositive
        hideCrosshair(invalidateView = false)
        viewport.reset()
        zoomPillLabelW = 0f
        zoomPillRect.setEmpty()
        notifyZoomChanged()
        dropStaticCache()
        invalidate()
    }

    fun clearBenchmarkOverlay() {
        if (!benchOn) return
        benchOn = false
        dropStaticCache()
        invalidate()
    }

    fun isBenchmarkOverlayOn(): Boolean = benchOn

    /** ECO 마커. indices 오름차순, 같은 위치 정렬 유지. */
    fun setEcoMarkers(indices: IntArray, labels: Array<String>, priorities: IntArray, totalCandles: Int, enabled: Boolean) {
        ecoCount = 0
        ecoEnabled = enabled
        ecoTotalN = totalCandles
        val n = minOf(indices.size, labels.size, priorities.size, 32)
        for (i in 0 until n) {
            ecoIdx[ecoCount] = indices[i]
            ecoLabels[ecoCount] = labels[i]
            ecoPrio[ecoCount] = priorities[i]
            ecoCount++
        }
        dropStaticCache()
        invalidate()
    }

    private fun fmtPct(v: Double): String {
        val s = String.format(Locale.US, "%+.1f%%", v)
        return if (s == "-0.0%") "+0.0%" else s
    }

    private fun drawVolumeProfileBars(
        canvas: Canvas,
        padLeft: Float,
        plotW: Float,
        padTop: Float,
        priceH: Float,
        botY: Float,
        priceSpan: Double
    ) {
        if (vpCount <= 0 || plotW <= 0f || priceH <= 0f) return
        val plotRight = padLeft + plotW
        val maxW = plotW * VP_MAX_WIDTH_FRAC
        val minH = vpMinBarH
        for (i in 0 until vpCount) {
            val ratio = vpRatios[i]
            if (ratio <= 0f) continue
            var yTop = padTop + ((maxPrice - vpHighs[i]) / priceSpan).toFloat() * priceH
            var yBot = padTop + ((maxPrice - vpLows[i]) / priceSpan).toFloat() * priceH
            if (yBot < yTop) {
                val tmp = yTop
                yTop = yBot
                yBot = tmp
            }
            if (yBot < padTop || yTop > botY) continue
            if (yTop < padTop) yTop = padTop
            if (yBot > botY) yBot = botY
            if (yBot - yTop < minH) yBot = (yTop + minH).coerceAtMost(botY)
            val w = maxW * ratio
            if (w <= 0.4f) continue
            tmpRect.set(plotRight - w, yTop, plotRight, yBot)
            canvas.drawRect(tmpRect, if (i == vpPocIndex) vpPocBarPaint else vpBarPaint)
        }
    }

    private fun drawVolumeProfilePoc(
        canvas: Canvas,
        padLeft: Float,
        plotW: Float,
        padTop: Float,
        priceH: Float,
        priceSpan: Double
    ) {
        pocPillVisible = false
        if (vpCount <= 0) return
        val poc = vpPocPrice
        if (!poc.isFinite() || poc < minPrice || poc > maxPrice) return
        val plotRight = padLeft + plotW
        val py = padTop + ((maxPrice - poc) / priceSpan).toFloat() * priceH
        canvas.drawLine(padLeft, py, plotRight, py, vpPocLinePaint)

        // 좌측 끝에 불투명 필을 깔아 최신 캔들·MA·우측 가격축과 겹치지 않게 한다.
        val padH = 3f * density
        val padV = 1.5f * density
        val boxH = vpPocLabelPaint.textSize + padV * 2f
        val left = padLeft + 4f * density
        val boxTop = (py - boxH - 1f * density).coerceIn(
            padTop + 1f * density,
            padTop + priceH - boxH - 1f * density
        )
        pocPillVisible = true
        pocPillTop = boxTop
        pocPillH = boxH
        tmpRect.set(left, boxTop, left + vpPocLabelWidth + padH * 2f, boxTop + boxH)
        canvas.drawRect(tmpRect, vpPocLabelBgPaint)
        canvas.drawRect(tmpRect, vpPocLabelBorderPaint)
        canvas.drawText(
            VP_POC_LABEL,
            left + padH,
            boxTop + boxH - padV,
            vpPocLabelPaint
        )
    }

    private fun drawPrevClosePill(
        canvas: Canvas,
        padLeft: Float,
        padTop: Float,
        priceH: Float
    ) {
        val pc = prevClose
        if (!ChartPrevClose.visible(chartRange, pc, minPrice, maxPrice) || pc == null) return
        if (prevPillLabel.isEmpty()) return
        val priceSpan = if (maxPrice - minPrice < 1e-9) 1.0 else (maxPrice - minPrice)
        val py = ChartPrevClose.yForPrice(pc, minPrice, maxPrice, padTop, priceH)
        val padH = 3f * density
        val padV = 1.5f * density
        val boxH = prevPillTextPaint.textSize + padV * 2f
        val minTop = padTop + 1f * density
        val maxTop = padTop + priceH - boxH - 1f * density
        val naturalTop = (py - boxH * 0.5f).coerceIn(minTop, maxTop)
        val boxTop = ChartPrevClose.resolvePrevPillTop(
            prevNaturalTop = naturalTop,
            prevH = boxH,
            pocTop = pocPillTop,
            pocH = pocPillH,
            minTop = minTop,
            maxTop = maxTop,
            gap = ChartPrevClose.minPillGap(boxH, pocPillH, 4f * density).coerceAtLeast(18f * density),
            pocVisible = pocPillVisible
        )
        val left = padLeft + 4f * density
        tmpRect.set(left, boxTop, left + prevPillLabelW + padH * 2f, boxTop + boxH)
        canvas.drawRect(tmpRect, prevPillBgPaint)
        canvas.drawRect(tmpRect, prevPillBorderPaint)
        canvas.drawText(
            prevPillLabel,
            left + padH,
            boxTop + boxH - padV,
            prevPillTextPaint
        )
    }

    private fun drawEcoMarkers(
        canvas: Canvas,
        padLeft: Float,
        plotW: Float,
        padTop: Float,
        botY: Float,
        visStart: Int,
        visCount: Int
    ) {
        if (!ecoEnabled || ecoCount == 0 || visCount < 2) return
        val visEnd = visStart + visCount
        val step = plotW / visCount.toFloat()
        val plotRight = padLeft + plotW
        val gap = 44f * density
        // 라벨 충돌 회피: 인접 44dp 미만이면 우선순위(실적 > FOMC > CPI > 기타) 높은 1개만 라벨
        for (i in 0 until ecoCount) ecoShowLabel[i] = true
        var i = 0
        while (i < ecoCount) {
            val idxI = ecoIdx[i]
            if (idxI < visStart || idxI >= visEnd) {
                ecoShowLabel[i] = false
                i++
                continue
            }
            var j = i + 1
            val xi = padLeft + ((idxI - visStart) + 0.5f) * step
            while (j < ecoCount) {
                val idxJ = ecoIdx[j]
                if (idxJ < visStart || idxJ >= visEnd) break
                if (padLeft + ((idxJ - visStart) + 0.5f) * step - xi >= gap) break
                j++
            }
            if (j - i > 1) {
                var best = i
                for (k in i until j) if (ecoPrio[k] > ecoPrio[best]) best = k
                for (k in i until j) ecoShowLabel[k] = (k == best)
            }
            i = j
        }
        val labelBase = 10f * density
        for (k in 0 until ecoCount) {
            val idx = ecoIdx[k]
            if (idx < visStart || idx >= visEnd) continue
            val x = padLeft + ((idx - visStart) + 0.5f) * step
            if (x > plotRight) continue
            canvas.drawLine(x, padTop, x, botY, ecoLinePaint)
            if (ecoShowLabel[k]) {
                val lbl = ecoLabels[k]
                val tw = ecoLabelPaint.measureText(lbl)
                var lx = x - tw / 2f
                if (lx < padLeft) lx = padLeft
                if (lx + tw > plotRight - 1f * density) lx = plotRight - 1f * density - tw
                canvas.drawText(lbl, lx, labelBase, ecoLabelPaint)
            }
        }
    }

    private fun drawBenchmarkMode(canvas: Canvas) {
        val n = if (benchTotalN >= 2) benchTotalN else closes.size
        val padLeft = 8f * density
        val padRight = 64f * density
        val padTop = 20f * density
        val padBottom = 8f * density
        val plotW = width - padLeft - padRight
        val totalH = height - padTop - padBottom
        if (plotW <= 0f || totalH <= 0f) return
        val priceH = totalH * 0.72f
        val gapH = totalH * 0.06f
        val volTop = padTop + priceH + gapH
        val volH = totalH * 0.22f
        val volBottom = volTop + volH
        val botY = padTop + priceH
        val midY = padTop + priceH * 0.5f

        var mn = 0.0
        var mx = 0.0
        val cnt = benchIdx.size
        for (i in 0 until cnt) {
            val a = benchAssetPct[i]
            val b = benchBenchPct[i]
            if (a < mn) mn = a
            if (b < mn) mn = b
            if (a > mx) mx = a
            if (b > mx) mx = b
        }
        val pad = if (mx - mn < 1e-6) 1.0 else (mx - mn) * 0.08
        mn -= pad
        mx += pad
        val span = mx - mn

        canvas.drawLine(padLeft, padTop, padLeft + plotW, padTop, gridPaint)
        canvas.drawLine(padLeft, midY, padLeft + plotW, midY, gridPaint)
        canvas.drawLine(padLeft, botY, padLeft + plotW, botY, gridPaint)
        val labelX = padLeft + plotW + 6f * density
        canvas.drawText(fmtPct(mx), labelX, padTop + 4f * density, benchAxisPaint)
        canvas.drawText(fmtPct((mx + mn) * 0.5), labelX, midY + 4f * density, benchAxisPaint)
        canvas.drawText(fmtPct(mn), labelX, botY + 3f * density, benchAxisPaint)
        canvas.drawLine(padLeft, volTop, padLeft + plotW, volTop, gridPaint)
        canvas.drawLine(padLeft, volBottom, padLeft + plotW, volBottom, gridPaint)

        // 거래량 히스토그램 유지
        val cn = closes.size
        val step = plotW / n.toFloat()
        val halfBody = (step * 0.34f).coerceIn(1.5f * density, 7f * density)
        for (i in 0 until cn) {
            val vol = volumes[i]
            if (vol > 0L) {
                val cx = padLeft + (i + 0.5f) * step
                val barH = (vol.toDouble() / maxVol.toDouble()).toFloat() * volH
                val vPaint = if (closes[i] < opens[i] - 1e-9) volDownPaint else volUpPaint
                canvas.drawRect(cx - halfBody, volBottom - barH, cx + halfBody, volBottom, vPaint)
            }
        }

        drawEcoMarkers(canvas, padLeft, plotW, padTop, botY, 0, n)

        // 0.0% 기준 수평 점선
        if (0.0 in mn..mx) {
            val zy = padTop + ((mx - 0.0) / span).toFloat() * priceH
            canvas.drawLine(padLeft, zy, padLeft + plotW, zy, benchZeroPaint)
        }

        benchAssetPath.reset()
        benchComparePath.reset()
        for (i in 0 until cnt) {
            val cx = padLeft + (benchIdx[i] + 0.5f) * step
            val ya = padTop + ((mx - benchAssetPct[i]) / span).toFloat() * priceH
            val yb = padTop + ((mx - benchBenchPct[i]) / span).toFloat() * priceH
            if (i == 0) {
                benchAssetPath.moveTo(cx, ya)
                benchComparePath.moveTo(cx, yb)
            } else {
                benchAssetPath.lineTo(cx, ya)
                benchComparePath.lineTo(cx, yb)
            }
        }
        canvas.drawPath(benchComparePath, benchComparePaint)
        canvas.drawPath(benchAssetPath, benchAssetPaint)

        // 좌상단 상대 성과 칩 (차트 내부 상단 여백, 시그널 스트립 무간섭)
        val alphaPaint = if (benchChipAlphaPositive) benchChipPosPaint else benchChipNegPaint
        val wHead = benchChipTextPaint.measureText(benchChipHead)
        val wTail = alphaPaint.measureText(benchChipTail)
        val padH = 4f * density
        tmpRect.set(padLeft, 1f * density, padLeft + wHead + wTail + padH * 2f, 16.5f * density)
        canvas.drawRect(tmpRect, benchChipBgPaint)
        canvas.drawText(benchChipHead, padLeft + padH, 12.5f * density, benchChipTextPaint)
        canvas.drawText(benchChipTail, padLeft + padH + wHead, 12.5f * density, alphaPaint)
    }

    private fun dropStaticCache() {
        val bmp = staticCache
        staticCache = null
        cacheW = 0
        cacheH = 0
        cacheCanvas.setBitmap(null)
        if (bmp != null && !bmp.isRecycled) bmp.recycle()
    }

    private fun obtainStaticCache(): Bitmap? {
        val w = width
        val h = height
        if (w <= 0 || h <= 0) return null
        val existing = staticCache
        if (existing != null && !existing.isRecycled && cacheW == w && cacheH == h) {
            return existing
        }
        dropStaticCache()
        return try {
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.RGB_565)
            cacheCanvas.setBitmap(bmp)
            val bg = background
            if (bg != null) {
                bg.setBounds(0, 0, w, h)
                bg.draw(cacheCanvas)
            } else {
                cacheCanvas.drawColor(0xFF000000.toInt())
            }
            drawChartContent(cacheCanvas, includeCrosshair = false)
            staticCache = bmp
            cacheW = w
            cacheH = h
            bmp
        } catch (_: OutOfMemoryError) {
            dropStaticCache()
            null
        }
    }

    private fun hideCrosshair(invalidateView: Boolean) {
        dropStaticCache()
        if (!crosshairOn && crosshairIndex < 0) return
        crosshairOn = false
        crosshairIndex = -1
        hudTime = ""
        hudPct = ""
        hudOhlcv = ""
        hudClose = ""
        hudPctSign = 0
        hudTimeW = 0f
        hudPctW = 0f
        hudOhlcvW = 0f
        hudCloseW = 0f
        hudPlaceRight = false
        if (invalidateView) invalidate()
    }

    private fun rebuildHudStrings(idx: Int) {
        val n = closes.size
        if (idx < 0 || idx >= n) {
            hideCrosshair(invalidateView = false)
            return
        }
        val ts = if (idx < timestamps.size) timestamps[idx] else 0L
        hudTime = ChartCrosshair.formatHudTimeForRange(ts, chartRange)
        val pc = prevClose
        val ref = when {
            idx > 0 -> closes[idx - 1]
            pc != null && pc > 0.0 -> pc
            else -> opens[idx]
        }
        val pct = ChartCrosshair.changePct(closes[idx], ref)
        hudPct = ChartCrosshair.formatHudChangePct(pct)
        hudPctSign = when {
            pct > 0.005 -> 1
            pct < -0.005 -> -1
            else -> 0
        }
        val vol = if (idx < volumes.size) volumes[idx] else 0L
        hudOhlcv = ChartCrosshair.formatOhlcvLine(
            opens[idx], highs[idx], lows[idx], closes[idx], vol, currentCurrency
        )
        hudClose = ChartCrosshair.formatHudPrice(closes[idx], currentCurrency)
        hudTimeW = if (hudTime.isEmpty()) 0f else hudTimePaint.measureText(hudTime)
        val pctPaint = when (hudPctSign) {
            1 -> hudUpPaint
            -1 -> hudDownPaint
            else -> hudFlatPaint
        }
        hudPctW = pctPaint.measureText(hudPct)
        hudOhlcvW = hudOhlcvPaint.measureText(hudOhlcv)
        hudCloseW = closeBadgeTextPaint.measureText(hudClose)
        val visCount = viewport.visibleCount.coerceAtLeast(1)
        val rel = (idx - viewport.visibleStart).coerceIn(0, visCount - 1)
        hudPlaceRight = ChartCrosshair.hudOnRight(rel, visCount)
    }

    private fun selectCrosshairAt(touchX: Float) {
        val n = closes.size
        if (n < 2 || benchOn || width <= 0) return
        val visStart = viewport.visibleStart.coerceIn(0, n)
        val visEnd = viewport.visibleEnd.coerceIn(visStart, n)
        val visCount = visEnd - visStart
        if (visCount < 2) return
        val padLeft = 8f * density
        val padRight = 64f * density
        val plotW = width - padLeft - padRight
        val rel = ChartCrosshair.nearestIndex(touchX, padLeft, plotW, visCount)
        if (rel < 0) return
        val idx = visStart + rel
        if (crosshairOn && idx == crosshairIndex) return
        crosshairOn = true
        crosshairIndex = idx
        rebuildHudStrings(idx)
        invalidate()
    }

    private fun drawCrosshairHud(
        canvas: Canvas,
        padLeft: Float,
        plotW: Float,
        padTop: Float,
        priceH: Float,
        volBottom: Float,
        priceSpan: Double
    ) {
        if (!crosshairOn) return
        val n = closes.size
        val idx = crosshairIndex
        if (idx < 0 || idx >= n) return
        val visStart = viewport.visibleStart.coerceIn(0, n)
        val visEnd = viewport.visibleEnd.coerceIn(visStart, n)
        val visCount = visEnd - visStart
        if (visCount < 2 || idx < visStart || idx >= visEnd) return
        val step = plotW / visCount.toFloat()
        val cx = padLeft + ((idx - visStart) + 0.5f) * step
        val close = closes[idx]
        val yClose = padTop + ((maxPrice - close) / priceSpan).toFloat() * priceH
        val plotRight = padLeft + plotW

        canvas.drawLine(cx, padTop, cx, volBottom, crosshairPaint)
        canvas.drawLine(padLeft, yClose, plotRight, yClose, crosshairPaint)

        val badgeRight = (width - 2f * density).coerceAtLeast(plotRight + hudCloseW + closeBadgePadH * 2f)
        val badgeLeft = (badgeRight - hudCloseW - closeBadgePadH * 2f).coerceAtLeast(plotRight + 1f * density)
        val badgeMinTop = padTop
        val badgeMaxTop = (volBottom - closeBadgeH).coerceAtLeast(badgeMinTop)
        val badgeTop = (yClose - closeBadgeH * 0.5f).coerceIn(badgeMinTop, badgeMaxTop)
        closeBadgeRect.set(badgeLeft, badgeTop, badgeRight, badgeTop + closeBadgeH)
        canvas.drawRect(closeBadgeRect, closeBadgeBgPaint)
        canvas.drawText(hudClose, badgeLeft + closeBadgePadH, badgeTop + closeBadgeH - 3f * density, closeBadgeTextPaint)

        val pctPaint = when (hudPctSign) {
            1 -> hudUpPaint
            -1 -> hudDownPaint
            else -> hudFlatPaint
        }
        val gapTime = if (hudTime.isEmpty()) 0f else hudTimeGap
        val line1W = hudTimeW + gapTime + hudPctW
        val contentW = if (line1W > hudOhlcvW) line1W else hudOhlcvW
        val hudW = contentW + hudPadH * 2f
        val maxHudW = (plotW - 6f * density).coerceAtLeast(24f * density)
        val drawW = if (hudW > maxHudW) maxHudW else hudW
        var hudLeft = if (hudPlaceRight) plotRight - drawW - 3f * density else padLeft + 3f * density
        if (hudLeft < padLeft + 1f * density) hudLeft = padLeft + 1f * density
        if (hudLeft + drawW > plotRight - 1f * density) hudLeft = plotRight - 1f * density - drawW
        val hudTop = padTop + 3f * density
        hudRect.set(hudLeft, hudTop, hudLeft + drawW, hudTop + hudBoxH)
        canvas.drawRect(hudRect, hudBgPaint)
        canvas.drawRect(hudRect, hudBorderPaint)

        val textLeft = hudLeft + hudPadH
        val line1Base = hudTop + hudPadV + hudTimePaint.textSize - 1f * density
        if (hudTime.isNotEmpty()) {
            canvas.drawText(hudTime, textLeft, line1Base, hudTimePaint)
            canvas.drawText(hudPct, textLeft + hudTimeW + gapTime, line1Base, pctPaint)
        } else {
            canvas.drawText(hudPct, textLeft, line1Base, pctPaint)
        }
        val line2Base = line1Base + hudLineGap + hudOhlcvPaint.textSize
        canvas.drawText(hudOhlcv, textLeft, line2Base, hudOhlcvPaint)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        val n = closes.size
        if (n < 2 || benchOn) return super.onTouchEvent(event)
        scaleDetector.onTouchEvent(event)
        gestureDetector.onTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                touchDownX = event.x
                touchDownY = event.y
                touchMoved = false
                panning = false
                longPressCrosshair = false
                panLastX = event.x
                zoomPillHit = viewport.isZoomed && hitZoomPill(event.x, event.y)
                if (!viewport.isZoomed && !zoomPillHit) {
                    selectCrosshairAt(event.x)
                }
                return true
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                hideCrosshair(invalidateView = true)
                dropStaticCache()
                longPressCrosshair = false
                panning = false
                parent?.requestDisallowInterceptTouchEvent(true)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (abs(event.x - touchDownX) > touchSlop || abs(event.y - touchDownY) > touchSlop) {
                    touchMoved = true
                }
                if (scaling || event.pointerCount >= 2) {
                    return true
                }
                if (viewport.isZoomed) {
                    if (longPressCrosshair || crosshairOn) {
                        selectCrosshairAt(event.x)
                    } else if (touchMoved && !zoomPillHit) {
                        panViewportByTouch(event.x)
                    }
                } else {
                    selectCrosshairAt(event.x)
                }
                return true
            }
            MotionEvent.ACTION_POINTER_UP -> {
                val remain = if (event.actionIndex == 0) 1 else 0
                if (remain < event.pointerCount) {
                    panLastX = event.getX(remain)
                    touchDownX = panLastX
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                val shortTap = event.actionMasked == MotionEvent.ACTION_UP && !touchMoved && !scaling
                val tappedPill = shortTap && zoomPillHit
                val skipClick = suppressTapAction || viewport.isZoomed
                hideCrosshair(invalidateView = true)
                panning = false
                longPressCrosshair = false
                scaling = false
                zoomPillHit = false
                suppressTapAction = false
                if (tappedPill) {
                    resetViewport()
                    return true
                }
                if (shortTap && !skipClick) {
                    val host = parent
                    if (host is View && host.isClickable) {
                        host.performClick()
                    } else {
                        performClick()
                    }
                }
                return true
            }
        }
        return true
    }

    private fun zoomGesturesEnabled(): Boolean {
        return closes.size >= 2 && !benchOn
    }

    private fun focusFractionOf(focusX: Float): Float {
        val padLeft = 8f * density
        val padRight = 64f * density
        val plotW = width - padLeft - padRight
        if (plotW <= 0f) return 0.5f
        return ((focusX - padLeft) / plotW).coerceIn(0f, 1f)
    }

    private fun panViewportByTouch(touchX: Float) {
        val padLeft = 8f * density
        val padRight = 64f * density
        val plotW = width - padLeft - padRight
        if (plotW <= 0f) return
        if (!panning) {
            panning = true
            dropStaticCache()
        }
        val dx = touchX - panLastX
        panLastX = touchX
        if (dx == 0f) return
        // 손가락을 오른쪽으로 끌면 이전 봉이 보이도록 창을 왼쪽으로 민다.
        if (viewport.panBy(-dx / plotW)) {
            applyViewportChange()
        }
    }

    private fun applyViewportChange() {
        recomputeVisiblePriceBounds()
        refreshZoomPillMetrics()
        notifyZoomChanged()
        dropStaticCache()
        invalidate()
    }

    private fun notifyZoomChanged() {
        val zoomed = viewport.isZoomed
        if (zoomed == lastZoomNotified) return
        lastZoomNotified = zoomed
        onZoomChanged?.invoke(zoomed)
    }

    private fun resetViewport() {
        val wasZoomed = viewport.isZoomed
        viewport.reset()
        zoomPillLabelW = 0f
        zoomPillRect.setEmpty()
        hideCrosshair(invalidateView = false)
        if (wasZoomed) {
            recomputeVisiblePriceBounds()
        }
        dropStaticCache()
        notifyZoomChanged()
        invalidate()
    }

    private fun refreshZoomPillMetrics() {
        val label = viewport.zoomLabel
        zoomPillLabelW = if (label.isEmpty()) 0f else zoomPillTextPaint.measureText(label)
    }

    private fun recomputeVisiblePriceBounds() {
        val n = closes.size
        if (n <= 0) return
        val start = viewport.visibleStart.coerceIn(0, n)
        val end = viewport.visibleEnd.coerceIn(start, n)
        if (end <= start) return
        var minP = Double.MAX_VALUE
        var maxP = -Double.MAX_VALUE
        var maxV = 0L
        for (i in start until end) {
            if (lows[i] < minP) minP = lows[i]
            if (highs[i] > maxP) maxP = highs[i]
            if (volumes[i] > maxV) maxV = volumes[i]
        }
        if (!viewport.isZoomed) {
            val prev = prevClose
            if (prev != null && prev > 0.0) {
                if (prev < minP) minP = prev
                if (prev > maxP) maxP = prev
            }
        }
        rawCandleMin = minP
        rawCandleMax = maxP
        maxVol = if (maxV > 0L) maxV else 1L
        lblMaxVol = if (maxV > 0L) Formatters.formatVolumeCompact(maxV, currentCurrency) else ""
        recomputeBoundsAndOverlays()
    }

    private fun hitZoomPill(x: Float, y: Float): Boolean {
        if (!viewport.isZoomed || zoomPillRect.isEmpty) return false
        return ChartZoomHit.hits(
            x,
            y,
            zoomPillRect.left,
            zoomPillRect.top,
            zoomPillRect.right,
            zoomPillRect.bottom,
            zoomHitMinPx
        )
    }

    private fun drawZoomResetPill(canvas: Canvas, padLeft: Float, plotW: Float, padTop: Float) {
        val label = viewport.zoomLabel
        if (!viewport.isZoomed || label.isEmpty() || zoomPillLabelW <= 0f) {
            zoomPillRect.setEmpty()
            return
        }
        val plotRight = padLeft + plotW
        val pillW = zoomPillLabelW + zoomPillPadH * 2f
        val right = plotRight - 3f * density
        val left = (right - pillW).coerceAtLeast(padLeft + 2f * density)
        var top = padTop + 3f * density
        if (crosshairOn && hudPlaceRight) {
            top = padTop + 3f * density + hudBoxH + 2f * density
        }
        zoomPillRect.set(left, top, left + pillW, top + zoomPillH)
        canvas.drawRect(zoomPillRect, zoomPillBgPaint)
        canvas.drawRect(zoomPillRect, zoomPillBorderPaint)
        canvas.drawText(
            label,
            left + zoomPillPadH,
            top + zoomPillH - 4f * density,
            zoomPillTextPaint
        )
    }
}
