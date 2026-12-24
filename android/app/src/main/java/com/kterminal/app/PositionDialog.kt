package com.kterminal.app

import android.app.Activity
import android.app.Dialog
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import java.util.Locale

/**
 * v1.3.0 [내 포지션] 입력·수정·삭제 팝업.
 * 0dp 플랫 블랙 네이티브 Dialog, 가로폭 약 65%. WebView 미사용.
 */
object PositionDialog {

    private fun dp(a: Activity, v: Float): Int = (v * a.resources.displayMetrics.density + 0.5f).toInt()
    private fun color(a: Activity, id: Int) = ContextCompat.getColor(a, id)

    private fun border(a: Activity, fill: Int, stroke: Int): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 0f
            setColor(fill)
            setStroke(dp(a, 1f).coerceAtLeast(1), stroke)
        }

    private fun tv(a: Activity, text: CharSequence, sizeSp: Float, color: Int, bold: Boolean = false): TextView =
        TextView(a).apply {
            this.text = text
            textSize = sizeSp
            setTextColor(color)
            typeface = if (bold) Typeface.create(Typeface.MONOSPACE, Typeface.BOLD) else Typeface.MONOSPACE
        }

    private fun fmtInput(v: Double?): String {
        if (v == null) return ""
        return if (kotlin.math.abs(v - v.toLong().toDouble()) < 1e-9) {
            v.toLong().toString()
        } else {
            String.format(Locale.US, "%.4f", v).trimEnd('0').trimEnd('.')
        }
    }

    private fun parsePositive(s: String): Double? {
        val t = s.trim().replace(",", "")
        if (t.isEmpty()) return null
        val v = t.toDoubleOrNull() ?: return null
        return if (v.isFinite() && v > 0.0) v else null
    }

    @Suppress("DEPRECATION")
    fun show(
        a: Activity,
        symbol: String,
        nameKo: String,
        krw: Boolean,
        onChanged: () -> Unit
    ) {
        val existing = PositionStore.get(a, symbol)
        val dialog = Dialog(a)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)

        val panel = color(a, R.color.kt_panel)
        val divider = color(a, R.color.kt_divider)
        val amber = color(a, R.color.kt_amber)
        val body = color(a, R.color.kt_text_body)
        val secondary = color(a, R.color.kt_text_secondary)
        val primary = color(a, R.color.kt_text_primary)

        val root = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            background = border(a, panel, divider)
        }

        // 헤더
        val header = LinearLayout(a).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(a, 14f), 0, dp(a, 4f), 0)
        }
        header.addView(
            tv(a, "[내 포지션] " + nameKo + " " + symbol.uppercase(Locale.US), 13f, amber, bold = true),
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )
        header.addView(View(a), LinearLayout.LayoutParams(0, 1, 1f))
        header.addView(
            tv(a, "[X]", 13f, body, bold = true).apply {
                gravity = Gravity.CENTER
                minWidth = dp(a, 48f)
                isClickable = true
                isFocusable = true
                contentDescription = "닫기"
                setOnClickListener { dialog.dismiss() }
            },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(a, 44f))
        )
        root.addView(header, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(a, 44f)))
        root.addView(View(a).apply { setBackgroundColor(divider) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(a, 1f).coerceAtLeast(1)))

        val content = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(a, 14f), dp(a, 10f), dp(a, 14f), dp(a, 8f))
        }

        val unit = if (krw) "₩" else "$"
        val fields = ArrayList<EditText>(4)
        fun addField(label: String, value: Double?, required: Boolean): EditText {
            val row = LinearLayout(a).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            row.addView(
                tv(a, label + if (required) " *" else "", 12f, body),
                LinearLayout.LayoutParams(dp(a, 128f), ViewGroup.LayoutParams.WRAP_CONTENT)
            )
            val et = EditText(a).apply {
                inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
                setText(fmtInput(value))
                hint = if (required) unit + " 0" else "선택"
                setHintTextColor(secondary)
                setTextColor(primary)
                textSize = 13f
                typeface = Typeface.MONOSPACE
                background = border(a, Color.BLACK, divider)
                setPadding(dp(a, 8f), 0, dp(a, 8f), 0)
                isSingleLine = true
                setSelectAllOnFocus(true)
            }
            row.addView(et, LinearLayout.LayoutParams(0, dp(a, 40f), 1f))
            content.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(a, 6f)
            })
            fields.add(et)
            return et
        }

        // v1.3.0 r3: 종목 원통화 단위 명시, 수량 (선택) 표기
        val curUnit = if (krw) "원" else "USD"
        val etAvg = addField("평균단가 (" + curUnit + ")", existing?.avgPrice, true)
        addField("보유 수량 (선택)", existing?.qty, false)
        addField("목표가 (" + curUnit + ")", existing?.targetPrice, false)
        addField("손절가 (" + curUnit + ")", existing?.stopPrice, false)

        // 고정 높이 안내 라인 (오류 전후 레이아웃 밀림 방지)
        val tvError = tv(a, "", 11f, 0xFFFF3B30.toInt()).apply {
            gravity = Gravity.CENTER_VERTICAL
            maxLines = 1
        }
        content.addView(tvError, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(a, 22f)).apply {
            topMargin = dp(a, 4f)
        })
        content.addView(
            tv(a, "이 기기에만 저장, 외부 전송 없음", 10f, secondary),
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )
        root.addView(content, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        root.addView(View(a).apply { setBackgroundColor(divider) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(a, 1f).coerceAtLeast(1)))

        // 버튼 행
        val footer = LinearLayout(a).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL or Gravity.END
            setPadding(dp(a, 10f), dp(a, 6f), dp(a, 10f), dp(a, 6f))
        }
        fun button(label: String, textColor: Int, stroke: Int): TextView =
            tv(a, label, 12f, textColor, bold = true).apply {
                gravity = Gravity.CENTER
                minWidth = dp(a, 64f)
                background = border(a, panel, stroke)
                isClickable = true
                isFocusable = true
            }
        if (existing != null) {
            footer.addView(button("[삭제]", secondary, divider), LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(a, 40f)))
            footer.addView(View(a), LinearLayout.LayoutParams(0, 1, 1f))
        }
        val btnCancel = button("[취소]", body, divider)
        val btnSave = button("[저장]", amber, amber)
        footer.addView(btnCancel, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(a, 40f)).apply { marginEnd = dp(a, 8f) })
        footer.addView(btnSave, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(a, 40f)))
        root.addView(footer, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        btnCancel.setOnClickListener { dialog.dismiss() }
        if (existing != null) {
            (footer.getChildAt(0) as TextView).setOnClickListener {
                PositionStore.delete(a, symbol)
                onChanged()
                dialog.dismiss()
            }
        }
        btnSave.setOnClickListener {
            val avgRaw = etAvg.text?.toString() ?: ""
            val avg = parsePositive(avgRaw)
            if (avg == null) {
                tvError.text = "평균단가를 0보다 큰 숫자로 입력하세요"
                return@setOnClickListener
            }
            // 선택 필드는 비어 있으면 null, 입력했는데 잘못되면 오류
            val optional = arrayOfNulls<Double>(3)
            val labels = arrayOf("보유 수량", "목표가", "손절가")
            for (i in 0 until 3) {
                val raw = fields[i + 1].text?.toString()?.trim() ?: ""
                if (raw.isEmpty()) continue
                val v = parsePositive(raw)
                if (v == null) {
                    tvError.text = labels[i] + "은(는) 0보다 큰 숫자로 입력하세요"
                    return@setOnClickListener
                }
                optional[i] = v
            }
            PositionStore.save(
                a,
                symbol,
                Position(
                    avgPrice = avg,
                    qty = optional[0],
                    targetPrice = optional[1],
                    stopPrice = optional[2],
                    updatedAt = System.currentTimeMillis()
                )
            )
            onChanged()
            dialog.dismiss()
        }

        dialog.setContentView(root)
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        dialog.show()
        val dm = a.resources.displayMetrics
        val widthDp = dm.widthPixels / dm.density
        val targetPx = if (widthDp >= 600f) {
            (dm.widthPixels * 0.65f).toInt()
        } else {
            (dm.widthPixels * 0.92f).toInt()
        }
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(targetPx, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
    }
}
