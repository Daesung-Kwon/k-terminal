package com.kterminal.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat

/**
 * Android 7 경량 스파크라인 뷰 (onDraw 내 객체 할당 0건)
 */
class SparklineView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val density = resources.displayMetrics.density

    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * density
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = ContextCompat.getColor(context, R.color.kt_flat)
    }

    private val path = Path()
    private var values: DoubleArray = DoubleArray(0)

    fun setData(data: DoubleArray, color: Int) {
        values = data
        linePaint.color = color
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val n = values.size
        if (n < 2) return

        val padX = 1.5f * density
        val padY = 2.0f * density
        val w = width - padX * 2f
        val h = height - padY * 2f
        if (w <= 0f || h <= 0f) return

        var minV = Double.MAX_VALUE
        var maxV = -Double.MAX_VALUE
        for (i in 0 until n) {
            val v = values[i]
            if (v < minV) minV = v
            if (v > maxV) maxV = v
        }
        val span = if (maxV - minV < 1e-9) 1.0 else (maxV - minV)

        path.reset()
        val denom = (n - 1).toFloat()
        for (i in 0 until n) {
            val x = padX + (i / denom) * w
            val y = padY + ((maxV - values[i]) / span).toFloat() * h
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        canvas.drawPath(path, linePaint)
    }
}
