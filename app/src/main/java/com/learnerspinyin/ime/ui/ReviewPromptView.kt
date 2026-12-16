package com.learnerspinyin.ime.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import com.learnerspinyin.ime.companion.WordProgress

/**
 * A one-word spaced-repetition prompt that fills the empty candidate strip when a deck word is due.
 * Front: the hanzi. Tap to reveal reading + meanings, then grade it. Never shown while composing.
 */
@SuppressLint("ViewConstructor")
class ReviewPromptView(
    context: Context,
    private val palette: Palette,
    private val onAnswer: (WordProgress, Boolean) -> Unit,
    private val onSkip: () -> Unit,
    private val onSpeak: (String) -> Unit,
) : LinearLayout(context) {
    private var word: WordProgress? = null
    private var revealed = false

    private val hanzi = TextView(context)
    private val title = TextView(context)
    private val detail = TextView(context)
    private val actions = LinearLayout(context)
    private val skip = chip("Skip 1h", false)
    private val speak = chip("🔊", false)
    private val again = chip("Again", false)
    private val got = chip("Got it", true)

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(context.dp(14), context.dp(8), context.dp(10), context.dp(8))
        background = GradientDrawable().apply { setColor(palette.card); cornerRadius = context.dp(14).toFloat() }
        visibility = GONE
        isClickable = true
        setOnClickListener { reveal() }

        hanzi.apply { setTextSize(TypedValue.COMPLEX_UNIT_SP, 34f); includeFontPadding = false }
        addView(hanzi, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { marginEnd = context.dp(14) })

        val col = LinearLayout(context).apply { orientation = VERTICAL }
        title.apply { setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f); typeface = Typeface.DEFAULT_BOLD; setTextColor(palette.textPrimary) }
        detail.apply { setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f); setTextColor(palette.textSecondary); maxLines = 2 }
        col.addView(title)
        col.addView(detail)
        addView(col, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))

        actions.orientation = VERTICAL
        actions.gravity = Gravity.END
        addView(actions, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))

        skip.setOnClickListener { onSkip() }
        speak.setOnClickListener { word?.let { onSpeak(it.simplified) } }
        again.setOnClickListener { word?.let { onAnswer(it, false) } }
        got.setOnClickListener { word?.let { onAnswer(it, true) } }
    }

    private fun chip(label: String, filled: Boolean) = TextView(context).apply {
        text = label
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        gravity = Gravity.CENTER
        setTextColor(if (filled) 0xFFFFFFFF.toInt() else palette.textPrimary)
        setPadding(context.dp(12), 0, context.dp(12), 0)
        background = GradientDrawable().apply {
            cornerRadius = context.dp(14).toFloat()
            if (filled) setColor(palette.tone(1)) else setColor(palette.cardFooter)
        }
    }

    fun show(w: WordProgress) {
        word = w
        revealed = false
        hanzi.text = w.simplified
        hanzi.setTextColor(palette.tone(w.tone))
        title.text = "Do you remember this word?"
        detail.text = "Tap to reveal"
        actions.removeAllViews()
        actions.addView(skip, LayoutParams(LayoutParams.WRAP_CONTENT, context.dp(30)))
        visibility = VISIBLE
    }

    private fun reveal() {
        val w = word ?: return
        if (revealed) return
        revealed = true
        title.text = w.pinyinToned
        title.setTextColor(palette.tone(w.tone))
        detail.text = w.glosses.joinToString(" · ")
        actions.removeAllViews()
        val row1 = LinearLayout(context).apply { gravity = Gravity.END }
        row1.addView(speak, LayoutParams(context.dp(40), context.dp(30)))
        actions.addView(row1)
        val row2 = LinearLayout(context)
        row2.addView(again, LayoutParams(LayoutParams.WRAP_CONTENT, context.dp(30)).apply { marginEnd = context.dp(6) })
        row2.addView(got, LayoutParams(LayoutParams.WRAP_CONTENT, context.dp(30)))
        actions.addView(row2, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { topMargin = context.dp(6) })
        onSpeak(w.simplified)
    }

    fun hide() { visibility = GONE; word = null }
}
