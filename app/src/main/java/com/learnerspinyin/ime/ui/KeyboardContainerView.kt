package com.learnerspinyin.ime.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.learnerspinyin.ime.engine.EntryDetail
import com.learnerspinyin.ime.engine.LexiconEntry

/**
 * Root view: composing strip, gloss-card candidate strip (+ expand toggle), and the QWERTY keys.
 * Expanding swaps the keys for a grid of the same cards; it never changes the IME's height.
 * The More drawer covers the top two key rows.
 */
@SuppressLint("ViewConstructor")
class KeyboardContainerView(
    context: Context,
    private val host: Host,
) : LinearLayout(context) {

    interface Host : QwertyKeyboardView.Listener {
        fun onCandidatePicked(entry: LexiconEntry)
        fun onMoreRequested(entry: LexiconEntry)
        fun onCompoundPicked(simplified: String, traditional: String)
        fun onDeckToggled(entry: LexiconEntry, inDeck: Boolean)
        fun onScriptToggled(traditional: Boolean)
        fun onToneModeToggled(on: Boolean)
        fun onEnglishModeToggled(on: Boolean)
        fun onToneDigit(digit: Int)
        fun onOpenDeck()
        fun onAlternativePicked(buffer: String)
        fun onSpeak(text: String)
        fun onReviewAnswer(word: com.learnerspinyin.ime.companion.WordProgress, correct: Boolean)
        fun onReviewSkip()
        /** The strip is empty and nothing is being composed: a good moment to offer a review prompt. */
        fun onIdle()
    }

    private val palette = Palette.from(context)
    private val bufferText = TextView(context)
    private val toneDigits = LinearLayout(context)
    private val tonePill = pill()
    private val enPill = pill()
    private val scriptPill = pill()
    private val pinyinPill = pill()
    private val altRow = LinearLayout(context)
    private val reviewPrompt = ReviewPromptView(
        context, palette,
        onAnswer = { w, ok -> host.onReviewAnswer(w, ok) },
        onSkip = { host.onReviewSkip() },
        onSpeak = { host.onSpeak(it) },
    )
    private val prefs = context.getSharedPreferences("keyboard", Context.MODE_PRIVATE)
    private var alwaysPinyin = prefs.getBoolean("alwaysPinyin", false)
    private val strip = RecyclerView(context)
    private val expandToggle = TextView(context)
    private val grid = RecyclerView(context)
    private val keyboard: QwertyKeyboardView
    private val drawer: DetailDrawerView
    private val candidateRow = LinearLayout(context)
    private val composingRow = LinearLayout(context)

    private val stripAdapter: CandidateCardAdapter
    private val gridAdapter: CandidateCardAdapter

    private var traditional = false
    private var toneMode = false
    private var englishMode = false
    private var rawMode = false
    private var expanded = false
    private var showPinyin = false
    private var candidates: List<LexiconEntry> = emptyList()
    private var drawerEntry: LexiconEntry? = null

    init {
        orientation = VERTICAL
        setBackgroundColor(palette.background)

        // Composing strip: raw pinyin on the left, mode pills on the right.
        composingRow.orientation = HORIZONTAL
        composingRow.gravity = Gravity.CENTER_VERTICAL
        composingRow.setPadding(context.dp(10), 0, context.dp(6), 0)
        bufferText.apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setTextColor(palette.textPrimary)
            maxLines = 1
        }
        composingRow.addView(bufferText, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        altRow.orientation = HORIZONTAL
        composingRow.addView(altRow, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))

        // Strict-tone mode: tappable 1-5 buttons while composing (the QWERTY layer has no digits).
        toneDigits.orientation = HORIZONTAL
        toneDigits.visibility = GONE
        val marks = listOf("\u02C9", "\u02CA", "\u02C7", "\u02CB", "\u02D9") // ˉ ˊ ˇ ˋ ˙
        for (t in 1..5) {
            toneDigits.addView(TextView(context).apply {
                text = "${marks[t - 1]}\n$t"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                setTextColor(0xFFFFFFFF.toInt())
                gravity = Gravity.CENTER
                includeFontPadding = false
                setLineSpacing(0f, 0.85f)
                typeface = android.graphics.Typeface.DEFAULT_BOLD
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = context.dp(10).toFloat()
                    setColor(palette.tone(t))
                }
                setOnClickListener { host.onToneDigit(t) }
            }, LayoutParams(context.dp(28), context.dp(34)).apply { marginEnd = context.dp(4) })
        }
        composingRow.addView(toneDigits)

        tonePill.setOnClickListener { setToneMode(!toneMode); host.onToneModeToggled(toneMode) }
        enPill.setOnClickListener { setEnglishMode(!englishMode); host.onEnglishModeToggled(englishMode) }
        scriptPill.setOnClickListener { setTraditional(!traditional); host.onScriptToggled(traditional) }
        pinyinPill.setOnClickListener {
            alwaysPinyin = !alwaysPinyin
            prefs.edit().putBoolean("alwaysPinyin", alwaysPinyin).apply()
            refreshPills()
            resubmit()
        }
        for (p in listOf(pinyinPill, tonePill, enPill, scriptPill)) {
            composingRow.addView(p, LayoutParams(LayoutParams.WRAP_CONTENT, context.dp(24)).apply { marginStart = context.dp(4) })
        }
        refreshPills()
        addView(composingRow, LayoutParams(LayoutParams.MATCH_PARENT, context.dp(40)))

        // Candidate strip.
        stripAdapter = CandidateCardAdapter(palette, false, ::pick, ::more)
        gridAdapter = CandidateCardAdapter(palette, true, ::pick, ::more)
        strip.layoutManager = LinearLayoutManager(context, LinearLayoutManager.HORIZONTAL, false)
        strip.adapter = stripAdapter
        strip.itemAnimator = null
        strip.overScrollMode = OVER_SCROLL_NEVER
        strip.setPadding(context.dp(2), 0, 0, 0)
        strip.clipToPadding = false
        candidateRow.orientation = HORIZONTAL
        candidateRow.addView(strip, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
        expandToggle.apply {
            text = "▼"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setTextColor(palette.textSecondary)
            gravity = Gravity.CENTER
            visibility = INVISIBLE
            setOnClickListener { setExpanded(!expanded) }
        }
        candidateRow.addView(expandToggle, LayoutParams(context.dp(40), LayoutParams.MATCH_PARENT))
        val candidateHolder = FrameLayout(context)
        candidateHolder.addView(candidateRow, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        candidateHolder.addView(reviewPrompt, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT).apply {
            setMargins(context.dp(4), context.dp(4), context.dp(4), context.dp(4))
        })
        addView(candidateHolder, LayoutParams(LayoutParams.MATCH_PARENT, context.dp(110)))

        // The keys, the overflow grid and the drawer all live in the same slot.
        val keyHeight = context.dp(48) * 4 + context.dp(3)
        val slot = FrameLayout(context)
        grid.layoutManager = GridLayoutManager(context, 5)
        grid.adapter = gridAdapter
        grid.itemAnimator = null
        grid.visibility = GONE
        keyboard = QwertyKeyboardView(context, palette, host)
        drawer = DetailDrawerView(
            context, palette,
            onCompound = { s, t -> closeDrawer(); host.onCompoundPicked(s, t) },
            onToggleDeck = { inDeck -> drawerEntry?.let { host.onDeckToggled(it, inDeck) } },
            onClose = { closeDrawer() },
            onOpenDeck = { host.onOpenDeck() },
            onSpeak = { host.onSpeak(it) },
        ).apply { visibility = GONE }
        slot.addView(keyboard, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, keyHeight))
        slot.addView(grid, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, keyHeight))
        slot.addView(drawer, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, context.dp(48) * 2 + context.dp(3)))
        addView(slot, LayoutParams(LayoutParams.MATCH_PARENT, keyHeight))

        // Android 15 draws edge-to-edge: keep the keys clear of the gesture/nav bar.
        setOnApplyWindowInsetsListener { v, insets ->
            val bottom = if (Build.VERSION.SDK_INT >= 30) {
                insets.getInsets(WindowInsets.Type.navigationBars()).bottom
            } else {
                @Suppress("DEPRECATION") insets.systemWindowInsetBottom
            }
            v.setPadding(0, 0, 0, bottom)
            insets
        }
    }

    private fun pill() = TextView(context).apply {
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
        gravity = Gravity.CENTER
        setPadding(context.dp(9), 0, context.dp(9), 0)
    }

    private fun styled(p: TextView, text: String, on: Boolean) {
        p.text = text
        p.setTextColor(if (on) 0xFFFFFFFF.toInt() else palette.textSecondary)
        p.background = GradientDrawable().apply {
            cornerRadius = context.dp(12).toFloat()
            if (on) setColor(palette.tone(1)) else setStroke(context.dp(1), palette.textSecondary)
        }
    }

    private fun refreshPills() {
        styled(tonePill, if (toneMode) "Tone: On" else "Tone: Off", toneMode)
        styled(enPill, "EN\u2192\u4E2D", englishMode)
        styled(pinyinPill, "\u62FC", alwaysPinyin)
        bufferText.hint = if (englishMode) "Type an English word" else ""
        bufferText.setHintTextColor(palette.textSecondary)
        styled(scriptPill, if (traditional) "繁" else "简", traditional)
    }

    private fun pick(e: LexiconEntry) {
        setExpanded(false)
        closeDrawer()
        host.onCandidatePicked(e)
    }

    private fun more(e: LexiconEntry) {
        setExpanded(false)
        host.onMoreRequested(e)
    }

    // ---- state from the service ---------------------------------------------------------

    /** Shows the segmented pinyin; [note] (e.g. "No Hanzi match") is shown dimmed after it. */
    fun setBuffer(display: String, note: String? = null) {
        altRow.removeAllViews()
        bufferText.text = if (note == null) display else "$display   $note"
        bufferText.setTextColor(if (note == null) palette.textPrimary else palette.warning)
        if (display.isEmpty()) setExpanded(false) else reviewPrompt.hide()
    }

    /** "Did you mean" chips: [alts] are (apostrophe-separated pinyin, top hanzi) pairs. */
    fun setAlternatives(alts: List<Pair<String, String>>) {
        altRow.removeAllViews()
        for ((pinyin, hanzi) in alts.take(2)) {
            altRow.addView(TextView(context).apply {
                text = "$pinyin $hanzi"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setTextColor(palette.tone(1))
                maxLines = 1
                gravity = Gravity.CENTER
                setPadding(context.dp(8), 0, context.dp(8), 0)
                background = GradientDrawable().apply { cornerRadius = context.dp(12).toFloat(); setStroke(context.dp(1), palette.tone(1)) }
                setOnClickListener { host.onAlternativePicked(pinyin) }
            }, LayoutParams(LayoutParams.WRAP_CONTENT, context.dp(24)).apply { marginEnd = context.dp(4) })
        }
    }

    fun setCandidates(list: List<LexiconEntry>, showPinyin: Boolean = false) {
        candidates = list
        if (list.isNotEmpty()) reviewPrompt.hide()
        this.showPinyin = showPinyin
        resubmit()
        strip.scrollToPosition(0)
        expandToggle.visibility = if (list.size > 6) VISIBLE else INVISIBLE
        if (list.size <= 6) setExpanded(false)
        if (list.isEmpty() && bufferText.text.isEmpty() && !rawMode) host.onIdle()
    }

    fun showReviewPrompt(w: com.learnerspinyin.ime.companion.WordProgress?) {
        if (w == null || rawMode || bufferText.text.isNotEmpty() || candidates.isNotEmpty()) reviewPrompt.hide() else reviewPrompt.show(w)
    }

    private fun resubmit() {
        stripAdapter.submit(candidates, traditional, showPinyin || alwaysPinyin)
        gridAdapter.submit(candidates, traditional, showPinyin || alwaysPinyin)
    }

    /** Raw ASCII mode (passwords, numbers): no pinyin strip, no candidates. */
    fun setRawMode(raw: Boolean) {
        rawMode = raw
        if (raw) reviewPrompt.hide()
        val vis = if (raw) GONE else VISIBLE
        composingRow.visibility = vis
        candidateRow.visibility = vis
        if (raw) { setExpanded(false); closeDrawer() }
    }

    fun showToneDigits(show: Boolean) {
        toneDigits.visibility = if (show) VISIBLE else GONE
    }

    fun setToneMode(on: Boolean) { toneMode = on; refreshPills() }
    fun setEnglishMode(on: Boolean) { englishMode = on; refreshPills() }

    fun showSymbols(symbols: Boolean) = keyboard.showSymbols(symbols)
    fun setEnterLabel(label: String) = keyboard.setEnterLabel(label)
    fun resetShift() = keyboard.resetShift()

    fun setTraditional(value: Boolean) {
        traditional = value
        refreshPills()
        resubmit()
    }

    fun showDrawer(detail: EntryDetail, inDeck: Boolean) {
        drawerEntry = detail.entry
        drawer.bind(detail, traditional, inDeck)
        drawer.visibility = VISIBLE
    }

    fun closeDrawer() {
        drawer.visibility = GONE
    }

    private fun setExpanded(value: Boolean) {
        expanded = value && candidates.size > 6
        grid.visibility = if (expanded) VISIBLE else GONE
        keyboard.visibility = if (expanded) INVISIBLE else VISIBLE
        expandToggle.text = if (expanded) "▲" else "▼"
    }
}
