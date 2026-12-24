package com.kterminal.app

import android.app.Activity
import android.app.Dialog
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat
import java.util.Locale

/**
 * v1.2.1 공통 네이티브 플랫 상세 팝업 (렌즈 상세 / 속보 기사 상세 공용 틀).
 * 0dp 모서리, #0D1014 배경, #2F3336 1dp 테두리, WebView 미사용.
 * expanded(>=840dp) 가로 화면: 화면 너비 65%(최대 680dp), compact: 92% (디자인 헌법 v1.4 ⑭).
 */
object DetailPopup {

    private const val MAX_LEVEL_ROWS = 8
    private const val NEUTRAL_STANCE = 0xFF9CA3AF.toInt()

    private fun dp(a: Activity, v: Float): Int = (v * a.resources.displayMetrics.density + 0.5f).toInt()

    private fun border(a: Activity, fill: Int, stroke: Int): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 0f
            setColor(fill)
            setStroke(dp(a, 1f).coerceAtLeast(1), stroke)
        }

    private fun tv(
        a: Activity,
        text: CharSequence,
        sizeSp: Float,
        color: Int,
        mono: Boolean = false,
        bold: Boolean = false
    ): TextView = TextView(a).apply {
        this.text = text
        textSize = sizeSp
        setTextColor(color)
        typeface = when {
            mono && bold -> Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            mono -> Typeface.MONOSPACE
            bold -> Typeface.DEFAULT_BOLD
            else -> Typeface.DEFAULT
        }
    }

    private fun color(a: Activity, id: Int) = ContextCompat.getColor(a, id)

    private fun openUrl(a: Activity, url: String): Boolean {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return false
        return try {
            a.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(trimmed)))
            true
        } catch (_: Exception) {
            // 브라우저가 없거나 실행 실패 시: 링크를 클립보드에 복사하고 토스트로 안내 (v1.3.1)
            try {
                val cm = a.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                cm?.setPrimaryClip(android.content.ClipData.newPlainText("K-Terminal Link", trimmed))
            } catch (_: Exception) {
            }
            android.widget.Toast.makeText(a, "열 수 있는 브라우저가 없어 링크를 복사했습니다 (다른 기기·메모장에서 열어보세요)", android.widget.Toast.LENGTH_SHORT).show()
            false
        }
    }

    private class Frame(val dialog: Dialog, val body: LinearLayout, val footer: LinearLayout)

    private fun buildFrame(
        a: Activity,
        headLeft: TextView,
        badge: TextView?
    ): Frame {
        val dialog = Dialog(a)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)

        val root = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            background = border(a, color(a, R.color.kt_panel), color(a, R.color.kt_divider))
        }

        // 상단 행
        val header = LinearLayout(a).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(a, 14f), 0, dp(a, 4f), 0)
        }
        header.addView(headLeft, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        if (badge != null) {
            header.addView(badge, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                marginStart = dp(a, 8f)
            })
        }
        header.addView(View(a), LinearLayout.LayoutParams(0, 1, 1f))
        val close = tv(a, "[X]", 13f, color(a, R.color.kt_text_body), mono = true, bold = true).apply {
            gravity = Gravity.CENTER
            minWidth = dp(a, 48f)
            minHeight = dp(a, 44f)
            isClickable = true
            isFocusable = true
            contentDescription = "닫기"
            setOnClickListener { dialog.dismiss() }
        }
        header.addView(close, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(a, 44f)))
        root.addView(header, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(View(a).apply { setBackgroundColor(color(a, R.color.kt_divider)) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(a, 1f).coerceAtLeast(1)))

        // 본문 (스크롤)
        val body = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(a, 14f), dp(a, 12f), dp(a, 14f), dp(a, 12f))
        }
        val scroll = ScrollView(a).apply {
            isVerticalScrollBarEnabled = true
            addView(body, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        val screenH = a.resources.displayMetrics.heightPixels
        val maxBodyH = (screenH * 0.62f).toInt()
        scroll.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        root.addView(scroll)
        // ScrollView 높이 제한: 측정 후 초과 시 고정
        scroll.addOnLayoutChangeListener { v, _, top, _, bottom, _, _, _, _ ->
            val h = bottom - top
            if (h > maxBodyH) {
                v.layoutParams = v.layoutParams.apply { height = maxBodyH }
            }
        }

        root.addView(View(a).apply { setBackgroundColor(color(a, R.color.kt_divider)) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(a, 1f).coerceAtLeast(1)))
        val footer = LinearLayout(a).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(a, 14f), dp(a, 6f), dp(a, 10f), dp(a, 6f))
            minimumHeight = dp(a, 48f)
        }
        root.addView(footer, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        dialog.setContentView(root)
        return Frame(dialog, body, footer)
    }

    private fun showSized(a: Activity, dialog: Dialog) {
        dialog.show()
        val dm = a.resources.displayMetrics
        val widthDp = dm.widthPixels / dm.density
        val targetPx = if (widthDp >= 840f) {
            (minOf(dm.widthPixels * 0.65f, 680f * dm.density)).toInt()
        } else {
            (dm.widthPixels * 0.92f).toInt()
        }
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(targetPx, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
    }

    private fun actionButton(a: Activity, label: String, url: String, dialog: Dialog): TextView =
        tv(a, label, 12f, color(a, R.color.kt_amber), mono = true, bold = true).apply {
            gravity = Gravity.CENTER
            setPadding(dp(a, 12f), 0, dp(a, 12f), 0)
            minHeight = dp(a, 40f)
            background = border(a, color(a, R.color.kt_panel), color(a, R.color.kt_divider))
            val enabled = url.isNotBlank()
            isEnabled = enabled
            isClickable = enabled
            alpha = if (enabled) 1f else 0.4f
            if (!enabled) setTextColor(color(a, R.color.kt_text_secondary))
            setOnClickListener {
                if (openUrl(a, url)) {
                    dialog.dismiss()
                }
            }
        }

    private fun kindLabel(kind: String): Pair<String, Int> = when (kind.lowercase(Locale.US)) {
        "support" -> "지지" to 0
        "target" -> "목표" to 0
        "stop", "stoploss", "stop_loss" -> "손절" to 0
        else -> "저항" to 0
    }

    private fun kindColor(a: Activity, kind: String): Int = when (kind.lowercase(Locale.US)) {
        "support" -> color(a, R.color.kt_down)
        "target" -> color(a, R.color.kt_amber)
        "stop", "stoploss", "stop_loss" -> color(a, R.color.kt_text_secondary)
        else -> color(a, R.color.kt_up)
    }

    private fun formatLevelPrice(price: Double, currency: String): String {
        return if (currency.equals("KRW", ignoreCase = true) || price >= 1000.0) {
            String.format(Locale.US, "%,.0f", price)
        } else if (kotlin.math.abs(price - price.toLong().toDouble()) < 1e-6) {
            String.format(Locale.US, "%.0f", price)
        } else {
            String.format(Locale.US, "%.2f", price)
        }
    }

    /** 트레이더 렌즈 상세 팝업 */
    fun showLensDetail(a: Activity, preset: ChartPreset, currency: String) {
        val body0 = color(a, R.color.kt_text_body)
        val primary = color(a, R.color.kt_text_primary)
        val secondary = color(a, R.color.kt_text_secondary)

        val ticker = tv(a, preset.normalizedTicker.ifEmpty { preset.ticker }, 14f, primary, mono = true, bold = true)
        val (stanceText, stanceColor) = when (preset.stance.lowercase(Locale.US)) {
            "bull" -> "강세" to color(a, R.color.kt_up)
            "bear" -> "신중" to color(a, R.color.kt_down)
            else -> "중립" to NEUTRAL_STANCE
        }
        val badge = tv(a, stanceText, 11f, stanceColor, mono = true, bold = true).apply {
            background = border(a, color(a, R.color.kt_panel), stanceColor)
            setPadding(dp(a, 6f), dp(a, 1f), dp(a, 6f), dp(a, 1f))
        }
        val f = buildFrame(a, ticker, badge)
        val body = f.body

        // v1.4.0 프리셋 업데이트 기준 시각 1줄
        val updatedLabel = TraderLensStore.updatedLabel
        if (updatedLabel.isNotEmpty()) {
            body.addView(tv(a, updatedLabel, 10.5f, secondary, mono = true).apply {
                setPadding(0, 0, 0, dp(a, 6f))
            })
        }

        if (preset.titleKo.isNotBlank()) {
            body.addView(tv(a, preset.titleKo, 15f, primary, bold = true).apply {
                setLineSpacing(dp(a, 2f).toFloat(), 1f)
            })
        }
        val summaryText = preset.summaryKo.trim().ifEmpty { "상세 해설이 제공되지 않은 관점입니다." }
        body.addView(tv(a, summaryText, 13f, if (preset.summaryKo.isBlank()) secondary else body0).apply {
            setLineSpacing(dp(a, 3f).toFloat(), 1f)
            setPadding(0, dp(a, 8f), 0, 0)
        })

        // 사용 지표: TextView 1줄 (removeAllViews 미사용)
        if (preset.indicators.isNotEmpty()) {
            body.addView(tv(a, TraderLensStore.localizeIndicators(preset.indicators).joinToString("   "), 11.5f, secondary, mono = true).apply {
                setPadding(0, dp(a, 10f), 0, 0)
            })
        }

        // 핵심 가격 레벨
        body.addView(View(a).apply { setBackgroundColor(color(a, R.color.kt_divider)) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(a, 1f).coerceAtLeast(1)).apply { topMargin = dp(a, 12f) })
        if (preset.levels.isEmpty()) {
            body.addView(tv(a, "표시할 가격 레벨이 없습니다.", 12f, secondary).apply { setPadding(0, dp(a, 8f), 0, 0) })
        } else {
            for (lvl in preset.levels.take(MAX_LEVEL_ROWS)) {
                val row = LinearLayout(a).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, dp(a, 6f), 0, 0)
                }
                val kc = kindColor(a, lvl.kind)
                row.addView(tv(a, kindLabel(lvl.kind).first, 11.5f, kc, bold = true), LinearLayout.LayoutParams(dp(a, 40f), ViewGroup.LayoutParams.WRAP_CONTENT))
                row.addView(tv(a, formatLevelPrice(lvl.price, currency), 13f, primary, mono = true, bold = true).apply {
                    gravity = Gravity.END
                    setPadding(0, 0, dp(a, 12f), 0)
                }, LinearLayout.LayoutParams(dp(a, 96f), ViewGroup.LayoutParams.WRAP_CONTENT))
                row.addView(tv(a, lvl.label, 12f, body0).apply {
                    maxLines = 2
                    ellipsize = TextUtils.TruncateAt.END
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                body.addView(row)
            }
        }

        // 출처 행
        body.addView(View(a).apply { setBackgroundColor(color(a, R.color.kt_divider)) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(a, 1f).coerceAtLeast(1)).apply { topMargin = dp(a, 12f) })
        val author = if (preset.authorName.isNotBlank() && preset.authorName != preset.authorHandle) {
            preset.authorName + "  " + preset.authorHandle
        } else {
            preset.authorHandle
        }
        val staleMark = if (preset.stale) " 지연" else ""
        val srcRow = LinearLayout(a).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(a, 8f), 0, 0)
        }
        srcRow.addView(tv(a, author, 11.5f, body0), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        srcRow.addView(tv(a, preset.postedAtKst + "  D+" + preset.ageDays + staleMark, 11.5f, secondary, mono = true))
        body.addView(srcRow)

        f.footer.addView(tv(a, "공개 시장 관점 참고용, 투자 자문 아님", 10.5f, secondary), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        f.footer.addView(actionButton(a, "[X에서 원문 열기]", preset.sourceUrl, f.dialog), LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(a, 40f)))

        showSized(a, f.dialog)
    }

    /** v1.2.2 RSS 요약이 이 길이 이상이면 네트워크 호출 없이 즉시 표시 */
    private const val SUMMARY_ENOUGH_CHARS = 80
    private const val PREVIEW_MIN_HEIGHT_DP = 132f

    private const val LOADING_TEXT = "기사 요약을 불러오는 중입니다..."
    private const val EXCERPT_NOTE = "도입부 발췌, 전체 내용은 원문에서 확인"
    private const val PREVIEW_FAILED_TEXT = "미리보기를 불러오지 못했습니다. 아래 버튼으로 원문을 확인하세요."
    private const val NO_SUMMARY_TEXT = "요약 정보가 제공되지 않은 기사입니다. 아래 버튼으로 원문을 확인하세요."

    /**
     * 속보 기사 상세 팝업.
     * 미리보기 영역은 고정 최소 높이 슬롯 1개(본문 TextView)로 유지하고 텍스트/색만 바꿔
     * 로딩, 정상, 실패 전환 시 레이아웃 밀림을 막는다. 보조 문구 줄도 항상 자리를 차지한다(INVISIBLE).
     */
    fun showNewsDetail(a: Activity, item: NewsItemUi) {
        val body0 = color(a, R.color.kt_text_body)
        val primary = color(a, R.color.kt_text_primary)
        val secondary = color(a, R.color.kt_text_secondary)

        val sourceName = item.source.ifBlank {
            item.title.substringAfterLast(" - ", "").ifBlank { "속보" }
        }
        val head = tv(a, sourceName, 13f, primary, bold = true)
        val time = tv(a, Formatters.formatWireTime(item.pubDate) + " KST", 12f, color(a, R.color.kt_amber), mono = true, bold = true)
        val f = buildFrame(a, head, time)

        val displayTitle = if (item.source.isNotBlank() && item.title.endsWith(" - " + item.source)) {
            item.title.removeSuffix(" - " + item.source)
        } else item.title
        f.body.addView(tv(a, displayTitle, 15f, primary, bold = true).apply {
            setLineSpacing(dp(a, 2f).toFloat(), 1f)
        })

        val summary = item.summary.trim()
        val link = item.link.trim()
        val preview = tv(a, "", 13f, body0).apply {
            setLineSpacing(dp(a, 3f).toFloat(), 1f)
            setPadding(0, dp(a, 10f), 0, 0)
            minHeight = dp(a, PREVIEW_MIN_HEIGHT_DP)
        }
        f.body.addView(preview)
        val note = tv(a, EXCERPT_NOTE, 10.5f, secondary).apply {
            setPadding(0, dp(a, 8f), 0, 0)
            visibility = View.INVISIBLE
        }
        f.body.addView(note)

        // 매일경제 ".." / 연합뉴스 "..." 처럼 발행사가 잘라 보낸 요약은 도입부가 끊겨 있으므로 온디맨드로 보완
        val truncatedByPublisher = summary.endsWith("..") || summary.endsWith("…")
        val needsFetch = (summary.length < SUMMARY_ENOUGH_CHARS || truncatedByPublisher) && link.isNotEmpty()
        if (!needsFetch) {
            // 즉시 표시: RSS 요약 충분, 또는 링크가 없어 가져올 수 없음
            if (summary.isNotEmpty()) {
                preview.text = summary
                preview.setTextColor(body0)
            } else {
                preview.text = NO_SUMMARY_TEXT
                preview.setTextColor(secondary)
            }
        } else {
            preview.text = LOADING_TEXT
            preview.setTextColor(secondary)
            val dialog = f.dialog
            val closed = java.util.concurrent.atomic.AtomicBoolean(false)
            dialog.setOnDismissListener { closed.set(true) }
            Thread({
                var ok = false
                var excerpt = ""
                try {
                    val json = org.json.JSONObject(CoreBridge.getArticlePreviewJson(link))
                    ok = json.optBoolean("ok", false)
                    excerpt = json.optString("excerpt", "").trim()
                } catch (_: Throwable) {
                    ok = false
                }
                val success = ok && excerpt.isNotEmpty()
                a.runOnUiThread {
                    // 팝업이 닫혔거나 화면이 종료된 뒤 도착한 응답은 무시 (크래시 및 누수 방지)
                    if (closed.get() || !dialog.isShowing || a.isFinishing || a.isDestroyed) return@runOnUiThread
                    if (success) {
                        preview.text = excerpt
                        preview.setTextColor(body0)
                        note.visibility = View.VISIBLE
                    } else if (summary.isNotEmpty()) {
                        // 온디맨드 실패 시 기존 RSS 요약이라도 표시
                        preview.text = summary
                        preview.setTextColor(body0)
                    } else {
                        preview.text = PREVIEW_FAILED_TEXT
                        preview.setTextColor(secondary)
                    }
                }
            }, "kterm-article-preview").start()
        }

        f.footer.addView(View(a), LinearLayout.LayoutParams(0, 1, 1f))
        f.footer.addView(actionButton(a, "[원문 열기]", item.link, f.dialog), LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(a, 40f)))

        showSized(a, f.dialog)
    }

}
