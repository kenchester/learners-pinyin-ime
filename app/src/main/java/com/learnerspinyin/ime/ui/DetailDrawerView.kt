package com.learnerspinyin.ime.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.SpannableString
import android.text.Spanned
import android.text.TextUtils
import android.text.style.AbsoluteSizeSpan
import android.text.style.ForegroundColorSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import com.learnerspinyin.ime.engine.EntryDetail

/**
 * The "More" drawer: hanzi, pinyin, HSK and register tags, character breakdown, and tap-to-insert
 * compounds. Sized to cover the top two rows of keys; the bottom two stay usable.
 */
@SuppressLint("ViewConstructor")
class DetailDrawerView(
    context: Context,
    private val palette: Palette,
    private val onCompound: (simplified: String, traditional: String) -> Unit,
    private val onToggleDeck: (inDeck: Boolean) -> Unit,
    private val onClose: () -> Unit,
    private val onOpenDeck: () -> Unit,
    private val onSpeak: (String) -> Unit,
) : LinearLayout(context) {
    private var inDeck = false
    private val deckToggle = TextView(context)

    private val hanzi = TextView(context)
    private val pinyin = TextView(context)
    private val hskTag = tag()
    private val registerTag = tag()
    private val breakdown = TextView(context)
    private val pillRow = LinearLayout(context)

    init {
        orientation = VERTICAL
        setPadding(context.dp(8), context.dp(3), context.dp(8), context.dp(3))
        background = GradientDrawable().apply {
            setColor(palette.card)
            setStroke(context.dp(1), palette.cardFooter)
            cornerRadius = context.dp(10).toFloat()
        }
        isClickable = true // swallow touches so they never fall through to keys underneath

        val header = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        hanzi.apply { setTextSize(TypedValue.COMPLEX_UNIT_SP, 26f); setTextColor(palette.textPrimary); includeFontPadding = false }
        pinyin.apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(context.dp(8), 0, context.dp(8), 0)
        }
        header.addView(hanzi)
        header.addView(pinyin)
        header.addView(hskTag)
        header.addView(registerTag)
        header.addView(View(context), LayoutParams(0, 1, 1f))
        deckToggle.apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            gravity = Gravity.CENTER
            setPadding(context.dp(10), 0, context.dp(10), 0)
            setOnClickListener { inDeck = !inDeck; renderDeckToggle(); onToggleDeck(inDeck) }
        }
        header.addView(deckToggle, LayoutParams(LayoutParams.WRAP_CONTENT, context.dp(26)).apply { marginEnd = context.dp(2) })
        header.addView(TextView(context).apply {
            text = "✕"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            setTextColor(palette.textSecondary)
            gravity = Gravity.CENTER
            setOnClickListener { onClose() }
        }, LayoutParams(context.dp(40), context.dp(32)))
        addView(header, LayoutParams(LayoutParams.MATCH_PARENT, context.dp(32)))

        breakdown.apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setTextColor(palette.textSecondary)
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            includeFontPadding = false
            setLineSpacing(0f, 0.95f)
        }
        addView(breakdown, LayoutParams(LayoutParams.MATCH_PARENT, context.dp(34)))

        pillRow.orientation = HORIZONTAL
        pillRow.gravity = Gravity.CENTER_VERTICAL
        addView(HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            addView(pillRow)
        }, LayoutParams(LayoutParams.MATCH_PARENT, context.dp(28)))
    }

    private fun tag() = TextView(context).apply {
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
        setTextColor(palette.textSecondary)
        setPadding(context.dp(6), context.dp(1), context.dp(6), context.dp(1))
        visibility = GONE
        background = GradientDrawable().apply {
            cornerRadius = context.dp(8).toFloat()
            setStroke(context.dp(1), palette.textSecondary)
        }
        layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { marginEnd = context.dp(4) }
    }

    private fun renderDeckToggle() {
        deckToggle.text = if (inDeck) "★ In deck" else "☆ Save"
        deckToggle.setTextColor(if (inDeck) 0xFFFFFFFF.toInt() else palette.textSecondary)
        deckToggle.background = GradientDrawable().apply {
            cornerRadius = context.dp(13).toFloat()
            if (inDeck) setColor(palette.tone(1)) else setStroke(context.dp(1), palette.textSecondary)
        }
    }

    fun bind(d: EntryDetail, traditional: Boolean, inDeck: Boolean) {
        this.inDeck = inDeck
        renderDeckToggle()
        val e = d.entry
        hanzi.text = if (traditional) e.traditional else e.simplified
        pinyin.text = e.pinyinToned
        pinyin.setTextColor(palette.tone(e.tone))

        hskTag.visibility = if (d.hskLevel != null) VISIBLE else GONE
        hskTag.text = if (d.hskLevel == 7) "HSK 7-9" else "HSK ${d.hskLevel}"
        registerTag.visibility = if (d.register != null) VISIBLE else GONE
        registerTag.text = "[${d.register}]"

        val parts = d.components?.split("\n", limit = 2)
        breakdown.text = when {
            parts != null -> {
                val formula = "${e.simplified} = ${parts[0]}"
                if (parts.size > 1) "$formula\n${parts[1]}" else formula
            }
            else -> d.fullDefinition
        }

        pillRow.removeAllViews()
        pillRow.addView(TextView(context).apply {
            text = "Deck \u203A"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(0xFFFFFFFF.toInt())
            gravity = Gravity.CENTER
            setPadding(context.dp(12), 0, context.dp(12), 0)
            background = GradientDrawable().apply { setColor(palette.tone(1)); cornerRadius = context.dp(14).toFloat() }
            setOnClickListener { onOpenDeck() }
        }, LayoutParams(LayoutParams.WRAP_CONTENT, context.dp(24)).apply { marginEnd = context.dp(8) })
        pillRow.addView(TextView(context).apply {
            text = "\uD83D\uDD0A"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            gravity = Gravity.CENTER
            setPadding(context.dp(12), 0, context.dp(12), 0)
            background = GradientDrawable().apply { setColor(palette.cardFooter); cornerRadius = context.dp(14).toFloat() }
            setOnClickListener { onSpeak(e.simplified) }
        }, LayoutParams(LayoutParams.WRAP_CONTENT, context.dp(24)).apply { marginEnd = context.dp(8) })
        if (d.compounds.isEmpty()) {
            pillRow.addView(TextView(context).apply {
                text = "No common compounds"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setTextColor(palette.textSecondary)
            })
        }
        for (c in d.compounds) {
            val word = if (traditional) c.traditional else c.simplified
            val label = "$word  ${c.gloss}"
            val span = SpannableString(label).apply {
                setSpan(AbsoluteSizeSpan(16, true), 0, word.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                setSpan(ForegroundColorSpan(palette.textPrimary), 0, word.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                setSpan(AbsoluteSizeSpan(11, true), word.length, label.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                setSpan(ForegroundColorSpan(palette.textSecondary), word.length, label.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            pillRow.addView(TextView(context).apply {
                text = span
                gravity = Gravity.CENTER
                maxLines = 1
                setPadding(context.dp(10), 0, context.dp(10), 0)
                background = GradientDrawable().apply {
                    setColor(palette.cardFooter)
                    cornerRadius = context.dp(14).toFloat()
                }
                setOnClickListener { onCompound(c.simplified, c.traditional) }
            }, LayoutParams(LayoutParams.WRAP_CONTENT, context.dp(24)).apply { marginEnd = context.dp(6) })
        }
    }
}
