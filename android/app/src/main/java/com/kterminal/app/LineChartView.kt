package com.kterminal.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.util.TypedValue
import android.view.View
import androidx.core.content.ContextCompat
import kotlin.math.max
import kotlin.math.min

class LineChartView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private var points: List<Double> = emptyList()
    private var prevClose: Double? = null
    private var lineColor: Int = ContextCompat.getColor(context, R.color.kt_flat)
    private var currency: String = ""

    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f * resources.displayMetrics.density
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    private val prevClosePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = ContextCompat.getColor(context, R.color.kt_text_secondary)
        strokeWidth = 1.2f * resources.displayMetrics.density
        pathEffect = DashPathEffect(
            floatArrayOf(8f * resources.displayMetrics.density, 6f * resources.displayMetrics.density),
            0f
        )
    }

    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = ContextCompat.getColor(context, R.color.kt_divider)
        strokeWidth = 1f * resources.displayMetrics.density
    }

    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.kt_text_secondary)
        textSize = 11f * TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_SP,
            1f,
            resources.displayMetrics
        )
    }

    private val path = Path()

    fun setChartData(
        values: List<Double>,
        previousClose: Double?,
        changePct: Double,
        currencyCode: String
    ) {
        points = values
        prevClose = previousClose
        lineColor = Formatters.changeColor(context, changePct)
        currency = currencyCode
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (points.size < 2) return

        val dp = resources.displayMetrics.density
        val padLeft = 8f * dp
        val padRight = 72f * dp
        val padTop = 18f * dp
        val padBottom = 18f * dp

        val chartW = width - padLeft - padRight
        val chartH = height - padTop - padBottom
        if (chartW <= 0f || chartH <= 0f) return

        var minVal = points.minOrNull() ?: 0.0
        var maxVal = points.maxOrNull() ?: 0.0
        prevClose?.let {
            minVal = min(minVal, it)
            maxVal = max(maxVal, it)
        }
        val span = if (maxVal - minVal < 1e-6) max(1.0, absVal(maxVal) * 0.01) else (maxVal - minVal)
        val lo = minVal - span * 0.08
        val hi = maxVal + span * 0.08

        fun yFor(v: Double): Float {
            val ratio = ((v - lo) / (hi - lo)).toFloat().coerceIn(0f, 1f)
            return padTop + chartH * (1f - ratio)
        }

        // Subtle horizontal reference grid (top/mid/bottom)
        for (i in 0..2) {
            val y = padTop + chartH * (i / 2f)
            canvas.drawLine(padLeft, y, padLeft + chartW, y, gridPaint)
        }

        // Previous close dashed line
        prevClose?.let { pc ->
            val py = yFor(pc)
            canvas.drawLine(padLeft, py, padLeft + chartW, py, prevClosePaint)
            canvas.drawText("전일종가", padLeft + chartW + 6f * dp, py + 4f * dp, labelPaint)
        }

        // Price line
        path.reset()
        val stepX = chartW / (points.size - 1).coerceAtLeast(1)
        points.forEachIndexed { idx, v ->
            val x = padLeft + idx * stepX
            val y = yFor(v)
            if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        linePaint.color = lineColor
        canvas.drawPath(path, linePaint)

        // Min / Max right-axis labels in #8B98A5
        canvas.drawText(
            Formatters.formatPrice(maxVal, currency),
            padLeft + chartW + 6f * dp,
            padTop + 10f * dp,
            labelPaint
        )
        canvas.drawText(
            Formatters.formatPrice(minVal, currency),
            padLeft + chartW + 6f * dp,
            padTop + chartH,
            labelPaint
        )
    }

    private fun absVal(v: Double): Double = if (v < 0) -v else v
}
