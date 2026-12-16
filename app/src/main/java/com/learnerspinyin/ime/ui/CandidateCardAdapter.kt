package com.learnerspinyin.ime.ui

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.learnerspinyin.ime.engine.LexiconEntry

/** A vertical gloss card: tone accent + pill, hanzi, up to 3 stacked glosses, "More" footer. */
class CandidateCardView(context: Context, private val palette: Palette) : LinearLayout(context) {
    private val accent = View(context)
    /** One badge per syllable, each in its own tone colour (厕所 -> 4 3). */
    private val pillRow = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    private val hanzi = TextView(context)
    private val glossViews = Array(3) { TextView(context) }
    val moreButton = TextView(context)

    init {
        orientation = VERTICAL
        background = GradientDrawable().apply {
            setColor(palette.card)
            cornerRadius = context.dp(8).toFloat()
        }
        clipToOutline = true
        minimumWidth = context.dp(54)

        addView(accent, LayoutParams(LayoutParams.MATCH_PARENT, context.dp(3)))

        val top = FrameLayout(context)
        top.addView(pillRow, FrameLayout.LayoutParams(LayoutParams.WRAP_CONTENT, context.dp(12), Gravity.END or Gravity.CENTER_VERTICAL).apply {
            marginEnd = context.dp(3)
        })
        addView(top, LayoutParams(LayoutParams.MATCH_PARENT, context.dp(14)))

        hanzi.apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 23f)
            setTextColor(palette.textPrimary)
            gravity = Gravity.CENTER
            setPadding(context.dp(6), 0, context.dp(6), 0)
            maxLines = 1
            includeFontPadding = false
        }
        addView(hanzi, LayoutParams(LayoutParams.WRAP_CONTENT, context.dp(30)).apply { gravity = Gravity.CENTER_HORIZONTAL })

        for (g in glossViews) {
            g.apply {
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
                setTextColor(palette.textSecondary)
                gravity = Gravity.CENTER
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                includeFontPadding = false
                setPadding(context.dp(4), 0, context.dp(4), 0)
                maxWidth = context.dp(66)
            }
            addView(g, LayoutParams(LayoutParams.WRAP_CONTENT, context.dp(13)).apply { gravity = Gravity.CENTER_HORIZONTAL })
        }

        addView(View(context), LayoutParams(1, 0, 1f)) // pushes the footer to the bottom
        moreButton.apply {
            text = "More"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
            setTextColor(palette.textSecondary)
            gravity = Gravity.CENTER
            setBackgroundColor(palette.cardFooter)
        }
        addView(moreButton, LayoutParams(LayoutParams.MATCH_PARENT, context.dp(18)))
    }

    fun bind(e: LexiconEntry, traditional: Boolean, showPinyin: Boolean) {
        val color = if (e.isFallback) palette.tone(0) else palette.tone(e.tone)
        accent.setBackgroundColor(color)
        pillRow.removeAllViews()
        if (!e.isFallback) {
            val tones = e.pinyinNum.split(" ").mapNotNull { it.lastOrNull()?.takeIf { c -> c in '1'..'5' }?.digitToInt() }
                .ifEmpty { listOf(e.tone) }.take(4)
            for (t in tones) {
                pillRow.addView(TextView(context).apply {
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 8f)
                    setTextColor(0xFFFFFFFF.toInt())
                    gravity = Gravity.CENTER
                    typeface = android.graphics.Typeface.DEFAULT_BOLD
                    includeFontPadding = false
                    text = t.toString()
                    background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(palette.tone(t)) }
                }, LayoutParams(context.dp(12), context.dp(12)).apply { marginStart = context.dp(2) })
            }
        }
        hanzi.text = if (traditional) e.traditional else e.simplified
        // English/classifier cards trade the last gloss for tone-coloured pinyin (zēngjiā).
        val lines = if (showPinyin && !e.isFallback) listOf(e.pinyinToned) + e.glosses.take(2) else e.glosses
        for (i in 0 until 3) {
            glossViews[i].text = lines.getOrNull(i) ?: ""
            glossViews[i].setTextColor(if (showPinyin && i == 0 && !e.isFallback) color else palette.textSecondary)
        }
        moreButton.visibility = if (e.isFallback) INVISIBLE else VISIBLE
    }
}

class CandidateCardAdapter(
    private val palette: Palette,
    /** Grid mode (expanded overflow) stretches cards to the cell; strip mode wraps content. */
    private val gridMode: Boolean,
    private val onPick: (LexiconEntry) -> Unit,
    private val onMore: (LexiconEntry) -> Unit,
) : RecyclerView.Adapter<CandidateCardAdapter.VH>() {

    private var items: List<LexiconEntry> = emptyList()
    private var traditional = false
    private var showPinyin = false

    class VH(val card: CandidateCardView) : RecyclerView.ViewHolder(card)

    fun submit(list: List<LexiconEntry>, traditional: Boolean, showPinyin: Boolean) {
        items = list
        this.traditional = traditional
        this.showPinyin = showPinyin
        @Suppress("NotifyDataSetChanged") notifyDataSetChanged()
    }

    override fun getItemCount() = items.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val ctx = parent.context
        val card = CandidateCardView(ctx, palette)
        val gap = ctx.dp(2)
        card.layoutParams = if (gridMode) {
            RecyclerView.LayoutParams(RecyclerView.LayoutParams.MATCH_PARENT, ctx.dp(106)).apply { setMargins(gap, gap, gap, gap) }
        } else {
            RecyclerView.LayoutParams(RecyclerView.LayoutParams.WRAP_CONTENT, ctx.dp(106)).apply { setMargins(gap, gap, gap, gap) }
        }
        return VH(card)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val e = items[position]
        holder.card.bind(e, traditional, showPinyin)
        // Bottom half of a card opens More (a big target); the top half picks the word.
        var touchY = 0f
        holder.card.setOnTouchListener { _, ev -> touchY = ev.y; false }
        holder.card.setOnClickListener {
            if (!e.isFallback && touchY > holder.card.height / 2f) onMore(e) else onPick(e)
        }
        if (!e.isFallback) {
            holder.card.moreButton.setOnClickListener(null)
            holder.card.moreButton.isClickable = false
            holder.card.setOnLongClickListener { onMore(e); true }
        } else {
            holder.card.setOnLongClickListener(null)
        }
    }
}
