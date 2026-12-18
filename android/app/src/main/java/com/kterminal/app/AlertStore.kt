package com.kterminal.app

import android.app.Activity
import android.content.Context
import android.graphics.Typeface
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID
import kotlin.math.roundToLong

data class AlertRuleUi(
    val id: String,
    val symbol: String,
    val name: String,
    val kind: String,
    val threshold: Double,
    val cooldownMin: Int = 15,
    val lastTriggeredTs: Long = 0L,
    val enabled: Boolean = true
)

object AlertStore {
    private const val FILE_NAME = "alerts.json"

    private fun file(context: Context): File = File(context.filesDir, FILE_NAME)

    fun loadRules(context: Context): MutableList<AlertRuleUi> {
        val f = file(context)
        if (!f.exists()) return mutableListOf()
        return try {
            val arr = JSONArray(f.readText())
            fromJsonArray(arr)
        } catch (_: Exception) {
            mutableListOf()
        }
    }

    fun saveRules(context: Context, rules: List<AlertRuleUi>) {
        try {
            file(context).writeText(toJsonString(rules))
        } catch (_: Exception) {
        }
    }

    fun fromJsonArray(arr: JSONArray?): MutableList<AlertRuleUi> {
        val out = mutableListOf<AlertRuleUi>()
        if (arr == null) return out
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            out.add(
                AlertRuleUi(
                    id = o.optString("id", UUID.randomUUID().toString()),
                    symbol = o.optString("symbol", ""),
                    name = o.optString("name", ""),
                    kind = o.optString("kind", "PctMove"),
                    threshold = o.optDouble("threshold", 3.0),
                    cooldownMin = o.optInt("cooldown_min", 15),
                    lastTriggeredTs = o.optLong("last_triggered_ts", 0L),
                    enabled = o.optBoolean("enabled", true)
                )
            )
        }
        return out
    }

    fun toJsonString(rules: List<AlertRuleUi>): String {
        val arr = JSONArray()
        for (r in rules) {
            val o = JSONObject()
            o.put("id", r.id)
            o.put("symbol", r.symbol)
            o.put("name", r.name)
            o.put("kind", r.kind)
            o.put("threshold", r.threshold)
            o.put("cooldown_min", r.cooldownMin)
            o.put("last_triggered_ts", r.lastTriggeredTs)
            o.put("enabled", r.enabled)
            arr.put(o)
        }
        return arr.toString()
    }

    fun quotesToJsonString(quotes: Collection<QuoteItem>): String {
        val arr = JSONArray()
        for (q in quotes) {
            val o = JSONObject()
            o.put("symbol", q.symbol)
            o.put("name_ko", q.nameKo)
            o.put("price", q.price)
            o.put("change", q.change)
            o.put("change_pct", q.changePct)
            o.put("currency", q.currency)
            o.put("delayed", q.delayed)
            o.put("updated_ts", q.updatedTs)
            arr.put(o)
        }
        return arr.toString()
    }

    fun showAlertDialog(
        activity: Activity,
        symbol: String,
        nameKo: String,
        currentPrice: Double?,
        currency: String,
        onChanged: () -> Unit
    ) {
        val density = activity.resources.displayMetrics.density
        val dp = { v: Int -> (v * density).toInt() }

        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(ContextCompat.getColor(activity, R.color.kt_panel))
            setPadding(dp(16), dp(14), dp(16), dp(14))
        }

        val tvTitle = TextView(activity).apply {
            text = "ALRT 로컬 경보 설정 | $symbol ($nameKo)"
            typeface = Typeface.MONOSPACE
            setTypeface(typeface, Typeface.BOLD)
            textSize = 13.5f
            setTextColor(ContextCompat.getColor(activity, R.color.kt_amber))
        }
        root.addView(tvTitle)

        val tvSub = TextView(activity).apply {
            val pText = currentPrice?.let { Formatters.formatPrice(it, currency) } ?: "-"
            text = "현재가: $pText | 쿨다운 15분 | 서버비용 0원"
            typeface = Typeface.MONOSPACE
            textSize = 11f
            setTextColor(ContextCompat.getColor(activity, R.color.kt_text_secondary))
            setPadding(0, dp(4), 0, dp(10))
        }
        root.addView(tvSub)

        val presetRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        lateinit var dialog: AlertDialog

        fun addRuleAndRefresh(kind: String, threshold: Double) {
            val rules = loadRules(activity)
            rules.add(
                AlertRuleUi(
                    id = UUID.randomUUID().toString().take(8),
                    symbol = symbol,
                    name = nameKo,
                    kind = kind,
                    threshold = threshold,
                    cooldownMin = 15,
                    lastTriggeredTs = 0L,
                    enabled = true
                )
            )
            saveRules(activity, rules)
            onChanged()
            dialog.dismiss()
        }

        fun makeBtn(label: String, amber: Boolean, onClick: () -> Unit): TextView {
            return TextView(activity).apply {
                text = label
                typeface = Typeface.MONOSPACE
                setTypeface(typeface, Typeface.BOLD)
                textSize = 12f
                gravity = Gravity.CENTER
                minHeight = dp(48)
                setPadding(dp(12), dp(8), dp(12), dp(8))
                setBackgroundResource(if (amber) R.drawable.bg_fn_key_on else R.drawable.bg_toggle_off)
                setTextColor(
                    ContextCompat.getColor(
                        activity,
                        if (amber) R.color.kt_amber else R.color.kt_text_primary
                    )
                )
                setOnClickListener { onClick() }
            }
        }

        val btnPct3 = makeBtn("±3% 급변 추가", true) { addRuleAndRefresh("PctMove", 3.0) }
        val btnPct5 = makeBtn("±5% 급변 추가", true) { addRuleAndRefresh("PctMove", 5.0) }
        presetRow.addView(btnPct3, LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(8) })
        presetRow.addView(btnPct5, LinearLayout.LayoutParams(0, dp(48), 1f))
        root.addView(presetRow)

        val priceRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(10), 0, dp(10))
        }
        val etTarget = EditText(activity).apply {
            hint = "목표가 입력"
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            typeface = Typeface.MONOSPACE
            textSize = 13f
            setTextColor(ContextCompat.getColor(activity, R.color.kt_text_primary))
            setHintTextColor(ContextCompat.getColor(activity, R.color.kt_text_secondary))
            setBackgroundResource(R.drawable.bg_surface_border)
            setPadding(dp(10), dp(8), dp(10), dp(8))
            minHeight = dp(48)
            if (currentPrice != null && currentPrice > 0.0) {
                setText(
                    if (currency.equals("KRW", ignoreCase = true)) {
                        currentPrice.roundToLong().toString()
                    } else {
                        String.format("%.2f", currentPrice)
                    }
                )
            }
        }
        val btnAbove = makeBtn("이상", false) {
            val v = etTarget.text.toString().toDoubleOrNull() ?: return@makeBtn
            addRuleAndRefresh("Above", v)
        }
        val btnBelow = makeBtn("이하", false) {
            val v = etTarget.text.toString().toDoubleOrNull() ?: return@makeBtn
            addRuleAndRefresh("Below", v)
        }
        priceRow.addView(etTarget, LinearLayout.LayoutParams(0, dp(48), 1.4f).apply { marginEnd = dp(6) })
        priceRow.addView(btnAbove, LinearLayout.LayoutParams(0, dp(48), 0.7f).apply { marginEnd = dp(6) })
        priceRow.addView(btnBelow, LinearLayout.LayoutParams(0, dp(48), 0.7f))
        root.addView(priceRow)

        root.addView(View(activity).apply {
            setBackgroundColor(ContextCompat.getColor(activity, R.color.kt_divider))
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1)))

        val tvListHeader = TextView(activity).apply {
            text = "등록된 경보 목록"
            typeface = Typeface.MONOSPACE
            setTypeface(typeface, Typeface.BOLD)
            textSize = 11.5f
            setTextColor(ContextCompat.getColor(activity, R.color.kt_text_body))
            setPadding(0, dp(8), 0, dp(4))
        }
        root.addView(tvListHeader)

        val listContainer = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
        }

        fun rebuildList() {
            listContainer.removeAllViews()
            val rules = loadRules(activity)
            if (rules.isEmpty()) {
                listContainer.addView(TextView(activity).apply {
                    text = "등록된 경보가 없습니다"
                    typeface = Typeface.MONOSPACE
                    textSize = 11.5f
                    setTextColor(ContextCompat.getColor(activity, R.color.kt_text_secondary))
                    setPadding(0, dp(6), 0, dp(6))
                })
                return
            }
            for (r in rules) {
                val row = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, dp(4), 0, dp(4))
                }
                val desc = when (r.kind) {
                    "Above" -> r.symbol + " >= " + r.threshold
                    "Below" -> r.symbol + " <= " + r.threshold
                    else -> r.symbol + " ±" + r.threshold + "% 급변"
                }
                val tvRule = TextView(activity).apply {
                    text = desc
                    typeface = Typeface.MONOSPACE
                    textSize = 12f
                    setTextColor(ContextCompat.getColor(activity, R.color.kt_text_primary))
                }
                val btnDel = TextView(activity).apply {
                    text = "[삭제]"
                    typeface = Typeface.MONOSPACE
                    setTypeface(typeface, Typeface.BOLD)
                    textSize = 11.5f
                    minHeight = dp(40)
                    gravity = Gravity.CENTER
                    setPadding(dp(10), 0, dp(4), 0)
                    setTextColor(ContextCompat.getColor(activity, R.color.kt_up))
                    setOnClickListener {
                        val updated = loadRules(activity).filterNot { it.id == r.id }
                        saveRules(activity, updated)
                        onChanged()
                        rebuildList()
                    }
                }
                row.addView(tvRule, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                row.addView(btnDel)
                listContainer.addView(row)
            }
        }
        rebuildList()

        val scroll = ScrollView(activity).apply {
            addView(listContainer)
        }
        root.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(140)))

        val btnClose = makeBtn("닫기", false) { dialog.dismiss() }
        root.addView(btnClose, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(48)).apply {
            topMargin = dp(8)
        })

        dialog = AlertDialog.Builder(activity)
            .setView(root)
            .create()
        dialog.show()
    }
}
