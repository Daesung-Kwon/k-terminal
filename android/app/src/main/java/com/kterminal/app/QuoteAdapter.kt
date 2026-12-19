package com.kterminal.app

import android.graphics.Color
import android.os.SystemClock
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView

class QuoteAdapter(
    private val isPinnedFn: (String) -> Boolean,
    private val onSingleTap: (QuoteItem) -> Unit,
    private val onDoubleTap: (QuoteItem) -> Unit,
    private val onTogglePin: (QuoteItem) -> Unit
) : RecyclerView.Adapter<QuoteAdapter.VH>() {

    private val items = mutableListOf<QuoteItem>()
    private var selectedSymbol: String = ""
    private var krwMode: Boolean = false
    private var usdKrw: Double = 0.0
    private var lastTapSymbol: String = ""
    private var lastTapMs: Long = 0L

    private var colorsInit = false
    private var colorAmber = 0
    private var colorSurface = 0
    private var colorPanel = 0
    private var colorSecondary = 0

    fun updateAll(newItems: List<QuoteItem>, selected: String, krw: Boolean, rate: Double) {
        val oldSelected = selectedSymbol
        val modeChanged = (krwMode != krw) || (krw && kotlin.math.abs(usdKrw - rate) > 0.01)
        selectedSymbol = selected
        krwMode = krw
        usdKrw = rate

        if (items.size != newItems.size) {
            items.clear()
            items.addAll(newItems)
            notifyDataSetChanged()
            return
        }
        for (i in newItems.indices) {
            val old = items[i]
            val cur = newItems[i]
            val oldSel = old.symbol.equals(oldSelected, ignoreCase = true)
            val newSel = cur.symbol.equals(selected, ignoreCase = true)
            val changed = modeChanged ||
                oldSel != newSel ||
                old.symbol != cur.symbol ||
                old.price != cur.price ||
                old.change != cur.change ||
                old.changePct != cur.changePct ||
                old.volume != cur.volume ||
                old.sparkline.size != cur.sparkline.size ||
                (old.sparkline.isNotEmpty() && cur.sparkline.isNotEmpty() && old.sparkline.last() != cur.sparkline.last())
            items[i] = cur
            if (changed) {
                notifyItemChanged(i)
            }
        }
    }

    fun submitList(newItems: List<QuoteItem>) {
        val prevSize = items.size
        items.clear()
        items.addAll(newItems)
        if (prevSize == items.size && prevSize > 0) {
            notifyItemRangeChanged(0, prevSize)
        } else {
            notifyDataSetChanged()
        }
    }

    fun setSelectedSymbol(symbol: String) {
        if (!selectedSymbol.equals(symbol, ignoreCase = true)) {
            val oldIdx = items.indexOfFirst { it.symbol.equals(selectedSymbol, ignoreCase = true) }
            selectedSymbol = symbol
            val newIdx = items.indexOfFirst { it.symbol.equals(selectedSymbol, ignoreCase = true) }
            if (oldIdx >= 0) notifyItemChanged(oldIdx)
            if (newIdx >= 0 && newIdx != oldIdx) notifyItemChanged(newIdx)
        }
    }

    fun setKrwMode(enabled: Boolean, rate: Double) {
        if (krwMode != enabled || usdKrw != rate) {
            krwMode = enabled
            usdKrw = rate
            if (items.isNotEmpty()) {
                notifyItemRangeChanged(0, items.size)
            }
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val ctx = parent.context
        if (!colorsInit) {
            colorAmber = ContextCompat.getColor(ctx, R.color.kt_amber)
            colorSurface = ContextCompat.getColor(ctx, R.color.kt_surface)
            colorPanel = ContextCompat.getColor(ctx, R.color.kt_panel)
            colorSecondary = ContextCompat.getColor(ctx, R.color.kt_text_secondary)
            colorsInit = true
        }
        val view = LayoutInflater.from(ctx).inflate(R.layout.item_quote, parent, false)
        val holder = VH(view)
        holder.itemView.setOnClickListener {
            val pos = holder.bindingAdapterPosition
            if (pos == RecyclerView.NO_POSITION || pos >= items.size) return@setOnClickListener
            val item = items[pos]
            val now = SystemClock.elapsedRealtime()
            if (lastTapSymbol.equals(item.symbol, ignoreCase = true) && (now - lastTapMs) <= 400L) {
                lastTapMs = 0L
                onDoubleTap(item)
            } else {
                lastTapSymbol = item.symbol
                lastTapMs = now
                onSingleTap(item)
            }
        }
        holder.tvPinIcon.setOnClickListener {
            val pos = holder.bindingAdapterPosition
            if (pos == RecyclerView.NO_POSITION || pos >= items.size) return@setOnClickListener
            onTogglePin(items[pos])
        }
        return holder
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val item = items[position]
        val ctx = holder.itemView.context
        val chgColor = Formatters.changeColor(ctx, item.changePct)
        val isSelected = item.symbol.equals(selectedSymbol, ignoreCase = true)

        holder.vSelectedBar.setBackgroundColor(if (isSelected) colorAmber else Color.TRANSPARENT)
        holder.itemView.setBackgroundColor(if (isSelected) colorSurface else colorPanel)

        holder.tvSymbol.text = item.symbol
        holder.tvNameKo.text = item.nameKo
        holder.sparklineView.setData(item.sparkline, chgColor)
        holder.tvPrice.text = Formatters.formatPriceDisplay(item.price, item.currency, krwMode, usdKrw)
        holder.tvChangeDiff.text = Formatters.formatChangeDiffDisplay(
            item.change,
            item.changePct,
            item.currency,
            krwMode,
            usdKrw
        )
        holder.tvChangeDiff.setTextColor(chgColor)
        holder.tvChangePct.text = Formatters.formatChangePct(item.changePct)
        holder.tvChangePct.setTextColor(chgColor)

        val volText = Formatters.formatVolumeCompact(item.volume, item.currency, item.symbol)
        holder.tvVolume.text = volText.ifEmpty { "-" }

        val pinned = isPinnedFn(item.symbol)
        holder.tvPinIcon.text = if (pinned) "★" else "☆"
        holder.tvPinIcon.setTextColor(if (pinned) colorAmber else colorSecondary)
    }

    override fun getItemCount(): Int = items.size

    class VH(view: View) : RecyclerView.ViewHolder(view) {
        val vSelectedBar: View = view.findViewById(R.id.vSelectedBar)
        val tvPinIcon: TextView = view.findViewById(R.id.tvPinIcon)
        val tvSymbol: TextView = view.findViewById(R.id.tvSymbol)
        val tvNameKo: TextView = view.findViewById(R.id.tvNameKo)
        val sparklineView: SparklineView = view.findViewById(R.id.sparklineView)
        val tvPrice: TextView = view.findViewById(R.id.tvPrice)
        val tvChangeDiff: TextView = view.findViewById(R.id.tvChangeDiff)
        val tvChangePct: TextView = view.findViewById(R.id.tvChangePct)
        val tvVolume: TextView = view.findViewById(R.id.tvVolume)
    }
}

class SearchResultAdapter(
    private val isPinnedFn: (String) -> Boolean,
    private val onSelect: (SearchResultItem) -> Unit,
    private val onTogglePin: (SearchResultItem) -> Unit
) : RecyclerView.Adapter<SearchResultAdapter.VH>() {

    private val items = mutableListOf<SearchResultItem>()

    fun submitList(newItems: List<SearchResultItem>) {
        items.clear()
        items.addAll(newItems)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_search_result, parent, false)
        val holder = VH(view)
        holder.itemView.setOnClickListener {
            val pos = holder.bindingAdapterPosition
            if (pos != RecyclerView.NO_POSITION && pos < items.size) {
                onSelect(items[pos])
            }
        }
        holder.btnPin.setOnClickListener {
            val pos = holder.bindingAdapterPosition
            if (pos != RecyclerView.NO_POSITION && pos < items.size) {
                onTogglePin(items[pos])
            }
        }
        return holder
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val item = items[position]
        val ctx = holder.itemView.context
        holder.tvName.text = item.nameKo
        holder.tvSymbol.text = item.symbol
        val pinned = isPinnedFn(item.symbol)
        holder.btnPin.text = if (pinned) "★" else "☆"
        holder.btnPin.setTextColor(
            ContextCompat.getColor(
                ctx,
                if (pinned) R.color.kt_amber else R.color.kt_text_secondary
            )
        )
    }

    override fun getItemCount(): Int = items.size

    class VH(view: View) : RecyclerView.ViewHolder(view) {
        val tvName: TextView = view.findViewById(R.id.tvSearchName)
        val tvSymbol: TextView = view.findViewById(R.id.tvSearchSymbol)
        val btnPin: TextView = view.findViewById(R.id.btnSearchPin)
    }
}
