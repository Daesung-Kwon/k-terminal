package com.kterminal.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat

/**
 * Android 7 경량 캔들 + MA5/MA20 + 거래량 히스토그램 차트 뷰 (onDraw 내 객체 할당 0건)
 */
class CandleChartView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val density = resources.displayMetrics.density
    private val sp = resources.displayMetrics.scaledDensity

    private val colorUp = ContextCompat.getColor(context, R.color.kt_up)
    private val colorDown = ContextCompat.getColor(context, R.color.kt_down)
    private val colorFlat = ContextCompat.getColor(context, R.color.kt_flat)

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
    private val prevClosePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f * density
        color = ContextCompat.getColor(context, R.color.kt_text_secondary)
        pathEffect = DashPathEffect(floatArrayOf(5f * density, 4f * density), 0f)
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

    private val ma5Path = Path()
    private val ma20Path = Path()

    private var opens = DoubleArray(0)
    private var highs = DoubleArray(0)
    private var lows = DoubleArray(0)
    private var closes = DoubleArray(0)
    private var volumes = LongArray(0)
    private var ma5 = DoubleArray(0)
    private var ma20 = DoubleArray(0)
    private var prevClose: Double? = null

    private var minPrice = 0.0
    private var maxPrice = 1.0
    private var maxVol = 1L

    private var lblMaxPrice = ""
    private var lblMidPrice = ""
    private var lblMinPrice = ""
    private var lblMaxVol = ""

    fun setCandles(
        o: DoubleArray,
        h: DoubleArray,
        l: DoubleArray,
        c: DoubleArray,
        v: LongArray,
        prev: Double?,
        currency: String
    ) {
        opens = o
        highs = h
        lows = l
        closes = c
        volumes = v
        prevClose = prev

        val n = c.size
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

        if (n == 0 || minP == Double.MAX_VALUE) {
            minPrice = 0.0
            maxPrice = 1.0
            maxVol = 1L
            lblMaxPrice = ""
            lblMidPrice = ""
            lblMinPrice = ""
            lblMaxVol = ""
        } else {
            val pad = if (maxP - minP < 1e-6) (maxP * 0.01).coerceAtLeast(1.0) else (maxP - minP) * 0.06
            minPrice = (minP - pad).coerceAtLeast(0.0)
            maxPrice = maxP + pad
            maxVol = if (maxV > 0L) maxV else 1L

            val midP = (maxPrice + minPrice) * 0.5
            lblMaxPrice = Formatters.formatPrice(maxPrice, currency)
            lblMidPrice = Formatters.formatPrice(midP, currency)
            lblMinPrice = Formatters.formatPrice(minPrice, currency)
            lblMaxVol = if (maxV > 0L) Formatters.formatVolumeCompact(maxV, currency) else ""
        }

        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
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

        // Volume section divider & label
        canvas.drawLine(padLeft, volTop, padLeft + plotW, volTop, gridPaint)
        canvas.drawLine(padLeft, volBottom, padLeft + plotW, volBottom, gridPaint)
        if (lblMaxVol.isNotEmpty()) {
            canvas.drawText(lblMaxVol, labelX, volTop + 10f * density, labelPaint)
        }

        val priceSpan = if (maxPrice - minPrice < 1e-9) 1.0 else (maxPrice - minPrice)

        // Previous close dashed line
        val pc = prevClose
        if (pc != null && pc >= minPrice && pc <= maxPrice) {
            val py = padTop + ((maxPrice - pc) / priceSpan).toFloat() * priceH
            canvas.drawLine(padLeft, py, padLeft + plotW, py, prevClosePaint)
        }

        // Candlesticks + Volume histogram
        val step = plotW / n.toFloat()
        val halfBody = (step * 0.34f).coerceIn(1.5f * density, 7f * density)
        val minBodyH = 1.5f * density

        ma5Path.reset()
        ma20Path.reset()
        var ma5Started = false
        var ma20Started = false

        for (i in 0 until n) {
            val cx = padLeft + (i + 0.5f) * step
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
    }
}
