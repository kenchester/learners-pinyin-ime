package com.learnerspinyin.ime.service

import android.content.res.Configuration
import android.inputmethodservice.InputMethodService
import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import com.learnerspinyin.ime.companion.UserProgressDb
import com.learnerspinyin.ime.engine.ClassifierPredictor
import com.learnerspinyin.ime.engine.LexiconEntry
import com.learnerspinyin.ime.engine.LexiconRepository
import com.learnerspinyin.ime.engine.LookupMode
import com.learnerspinyin.ime.ui.KeyboardContainerView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class LearnersPinyinService : InputMethodService(), KeyboardContainerView.Host {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var repo: LexiconRepository
    private var container: KeyboardContainerView? = null

    /** What the user typed, verbatim: letters, apostrophes, and (strict-tone mode) tone digits. */
    private val buffer = StringBuilder()
    private var candidates: List<LexiconEntry> = emptyList()
    private var lookupJob: Job? = null
    private var rawMode = false
    private var traditional = false
    private var toneMode = false
    private var englishMode = false
    private var showingPredictions = false
    private var lastNightMode = false

    private val speaker by lazy {
        com.learnerspinyin.ime.companion.Speaker(this) {
            android.widget.Toast.makeText(this, "No Chinese voice installed. Add one in Settings > Text-to-speech.", android.widget.Toast.LENGTH_LONG).show()
        }
    }
    /** simplified|pinyinNum -> times chosen, for words chosen at least twice. */
    private val favourites = HashMap<String, Int>()
    private val prefs by lazy { getSharedPreferences("keyboard", MODE_PRIVATE) }

    private val mode get() = LookupMode(strictTones = toneMode, english = englishMode)

    override fun onCreate() {
        super.onCreate()
        repo = LexiconRepository(applicationContext)
        scope.launch(Dispatchers.IO) { repo.warmUp() } // copy the dictionary before the first keystroke
        scope.launch(Dispatchers.IO) {
            try {
                UserProgressDb.get(applicationContext).words().frequentPicks()
                    .forEach { favourites[it.simplified + "|" + it.pinyinNum] = it.picks }
            } catch (_: Exception) {}
        }
    }

    override fun onDestroy() {
        scope.cancel()
        speaker.shutdown()
        repo.close()
        super.onDestroy()
    }

    override fun onCreateInputView(): View {
        lastNightMode = isNight()
        return KeyboardContainerView(this, this).also {
            it.setTraditional(traditional)
            it.setToneMode(toneMode)
            it.setEnglishMode(englishMode)
            container = it
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (isNight() != lastNightMode && container != null) setInputView(onCreateInputView())
    }

    private fun isNight() =
        (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

    override fun onStartInputView(info: EditorInfo, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        resetComposing()
        val cls = info.inputType and InputType.TYPE_MASK_CLASS
        val variation = info.inputType and InputType.TYPE_MASK_VARIATION
        rawMode = when (cls) {
            InputType.TYPE_CLASS_NUMBER, InputType.TYPE_CLASS_PHONE, InputType.TYPE_CLASS_DATETIME -> true
            InputType.TYPE_CLASS_TEXT -> variation in RAW_TEXT_VARIATIONS
            else -> false
        }
        container?.apply {
            setRawMode(rawMode)
            showSymbols(cls == InputType.TYPE_CLASS_NUMBER || cls == InputType.TYPE_CLASS_PHONE)
            resetShift()
            setEnterLabel(enterLabelFor(info))
        }
    }

    override fun onFinishInput() {
        super.onFinishInput()
        resetComposing()
    }

    // ---- composing ------------------------------------------------------------------------

    private fun resetComposing() {
        lookupJob?.cancel()
        buffer.clear()
        candidates = emptyList()
        showingPredictions = false
        currentInputConnection?.finishComposingText()
        container?.apply {
            setBuffer("")
            showToneDigits(false)
            closeDrawer()
            setCandidates(emptyList())
        }
    }

    private fun updateComposing() {
        val text = buffer.toString()
        showingPredictions = false
        currentInputConnection?.setComposingText(text, 1)
        container?.closeDrawer()
        lookupJob?.cancel()
        if (text.isEmpty()) {
            candidates = emptyList()
            container?.apply { setBuffer(""); showToneDigits(false); setCandidates(emptyList()) }
            return
        }
        container?.setBuffer(repo.display(text, mode))
        container?.showToneDigits(toneMode && !englishMode)
        val snapshot = mode
        lookupJob = scope.launch {
            val found = repo.candidates(text, snapshot)
            if (buffer.toString() != text || mode != snapshot) return@launch // a newer keystroke owns the UI
            // :EN is on but the text isn't English: fall back to pinyin rather than dead-ending
            val viaPinyin = if (found.isEmpty() && snapshot.english) repo.candidates(text, snapshot.copy(english = false)) else emptyList()
            if (viaPinyin.isNotEmpty()) {
                if (buffer.toString() != text || mode != snapshot) return@launch
                candidates = viaPinyin
                container?.setBuffer(repo.display(text, snapshot.copy(english = false)), "No English match - showing pinyin")
                container?.setCandidates(viaPinyin, showPinyin = false)
                return@launch
            }
            val ranked = if (snapshot.english) found else rerank(found, text)
            candidates = ranked
            when {
                ranked.isNotEmpty() -> {
                    container?.setCandidates(ranked, showPinyin = snapshot.english)
                    if (!snapshot.english && !snapshot.strictTones) offerAlternatives(text, snapshot)
                }
                repo.isIncompleteOnly(text, snapshot) -> container?.setCandidates(emptyList()) // "zh": still typing
                else -> {
                    container?.setBuffer(repo.display(text, snapshot), "No Hanzi match")
                    container?.setCandidates(listOf(rawCard(text)))
                }
            }
        }
    }

    /** Words the learner keeps choosing rise to the top of their own match group (exact, partial, prefix). */
    private fun rerank(found: List<LexiconEntry>, typed: String): List<LexiconEntry> {
        if (favourites.isEmpty() || found.size < 2) return found
        val letters = typed.filter { it in 'a'..'z' }
        fun exact(e: LexiconEntry) = e.pinyinNum.filter { it in 'a'..'z' } == letters
        val out = ArrayList<LexiconEntry>(found.size)
        var i = 0
        while (i < found.size) {
            var j = i
            val key = exact(found[i]) to (found[i].consumed > 0)
            while (j < found.size && (exact(found[j]) to (found[j].consumed > 0)) == key) j++
            out += found.subList(i, j).sortedByDescending { favourites[it.simplified + "|" + it.pinyinNum] ?: 0 }
            i = j
        }
        return out
    }

    /** "xian" could also be xi'an: show the other readings that really are words. */
    private fun offerAlternatives(text: String, snapshot: LookupMode) {
        val seg = repo.segmenter ?: return
        val options = seg.alternatives(text).take(8)
        if (options.isEmpty()) return
        scope.launch {
            val hits = ArrayList<Pair<String, String>>()
            for (syls in options) {
                val alt = syls.joinToString("'")
                // The lookup ignores apostrophes, so pick the first word whose syllables really are these.
                val top = rerank(repo.candidates(alt, snapshot, 40), alt).firstOrNull { e ->
                    e.pinyinNum.split(" ").map { it.filter { c -> c in 'a'..'z' } } == syls
                } ?: continue
                hits += alt to hanziOf(top)
                if (hits.size == 2) break
            }
            if (buffer.toString() == text && mode == snapshot) container?.setAlternatives(hits)
        }
    }

    override fun onAlternativePicked(buffer: String) {
        this.buffer.setLength(0)
        this.buffer.append(buffer)
        updateComposing()
    }

    private fun rawCard(text: String) = LexiconEntry(-1, text, text, text, text, 5, emptyList(), isFallback = true)

    private fun clearBuffer() {
        lookupJob?.cancel()
        buffer.clear()
        candidates = emptyList()
        container?.apply { setBuffer(""); showToneDigits(false); setCandidates(emptyList()) }
    }

    /** Commits [text] in place of the whole composing buffer. */
    private fun commit(text: String) {
        currentInputConnection?.commitText(text, 1)
        clearBuffer()
        afterCommit(text)
    }

    private fun commitTopOrRaw() {
        val top = candidates.firstOrNull()
        if (top != null && !top.isFallback) pickEntry(top) else commit(buffer.toString())
    }

    private fun recordPick(entry: LexiconEntry) {
        val key = entry.simplified + "|" + entry.pinyinNum
        scope.launch(Dispatchers.IO) {
            try {
                val n = UserProgressDb.get(applicationContext).words().recordPick(entry.simplified, entry.pinyinNum)
                if (n >= 2) favourites[key] = n
            } catch (_: Exception) {}
        }
    }

    private fun hanziOf(e: LexiconEntry) = if (traditional) e.traditional else e.simplified

    /** After a number or demonstrative, whisper the measure words; otherwise stay quiet. */
    private fun afterCommit(text: String) {
        if (!englishMode && text.isNotEmpty() && ClassifierPredictor.triggers(text.last())) {
            showingPredictions = true
            container?.setCandidates(ClassifierPredictor.suggestions(), showPinyin = true)
        }
    }

    private fun pickEntry(entry: LexiconEntry) {
        if (entry.isFallback) { commit(entry.simplified); return }
        if (entry.id > 0) recordPick(entry)
        val text = hanziOf(entry)
        val ic = currentInputConnection
        val consumed = entry.consumed
        if (!englishMode && consumed in 1 until buffer.length) {
            // Picked a word that covers the front of the buffer: commit it, keep composing the rest.
            ic?.commitText(text, 1)
            buffer.delete(0, consumed)
            while (buffer.startsWith("'")) buffer.deleteCharAt(0)
            updateComposing()
        } else {
            ic?.commitText(text, 1)
            clearBuffer()
            afterCommit(text)
        }
    }

    // ---- host callbacks from the UI -------------------------------------------------------

    override fun onCandidatePicked(entry: LexiconEntry) = pickEntry(entry)

    override fun onMoreRequested(entry: LexiconEntry) {
        scope.launch {
            val detail = repo.detail(entry) ?: return@launch
            // Opening More is the friction signal: log it (first lookup auto-saves to the deck).
            val row = try {
                withContext(Dispatchers.IO) { UserProgressDb.get(applicationContext).words().recordLookup(detail.entry) }
            } catch (e: Exception) { null } // never let the review log get in the way of typing
            container?.showDrawer(detail, inDeck = row?.inDeck ?: false)
        }
    }

    override fun onDeckToggled(entry: LexiconEntry, inDeck: Boolean) {
        scope.launch(Dispatchers.IO) {
            try { UserProgressDb.get(applicationContext).words().setInDeck(entry, inDeck) } catch (_: Exception) {}
        }
    }

    override fun onCompoundPicked(simplified: String, traditional: String) {
        val text = if (this.traditional) traditional else simplified
        currentInputConnection?.commitText(text, 1)
        clearBuffer()
        afterCommit(text)
    }

    override fun onScriptToggled(traditional: Boolean) {
        this.traditional = traditional
    }

    override fun onToneModeToggled(on: Boolean) {
        toneMode = on
        if (!on) buffer.setLength(buffer.indexOfLast { it !in '1'..'5' } + 1) // tone digits only exist in strict mode
        if (buffer.isNotEmpty()) updateComposing()
    }

    override fun onEnglishModeToggled(on: Boolean) {
        englishMode = on
        resetComposing() // the buffer means something different now
    }

    override fun onToneDigit(digit: Int) {
        if (englishMode || buffer.isEmpty() || buffer.last() !in 'a'..'z') return
        buffer.append(digit)
        updateComposing()
    }

    override fun onLetter(ch: Char, shifted: Boolean) {
        if (rawMode || shifted) {
            if (buffer.isNotEmpty()) commit(buffer.toString())
            currentInputConnection?.commitText((if (shifted) ch.uppercaseChar() else ch).toString(), 1)
            showingPredictions = false
        } else {
            buffer.append(ch)
            updateComposing()
        }
    }

    override fun onSymbol(s: String) {
        if (!rawMode && buffer.isNotEmpty()) {
            if (s == "'" && !englishMode) { // manual syllable break: xi'an
                buffer.append('\'')
                updateComposing()
                return
            }
            if (s.length == 1 && s[0] in '1'..'5' && toneMode && !englishMode) {
                onToneDigit(s[0] - '0')
                return
            }
            commitTopOrRaw()
        }
        currentInputConnection?.commitText(s, 1)
        showingPredictions = false
        if (s.length == 1 && s[0] in '1'..'9') afterCommit(s) else container?.setCandidates(emptyList())
    }

    override fun onBackspace() {
        if (buffer.isNotEmpty()) {
            buffer.deleteCharAt(buffer.length - 1)
            updateComposing()
        } else {
            if (showingPredictions) {
                showingPredictions = false
                container?.setCandidates(emptyList())
            }
            sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
        }
    }

    override fun onSpeak(text: String) = speaker.speak(text)

    override fun onIdle() {
        if (System.currentTimeMillis() < prefs.getLong("reviewSnoozeUntil", 0)) return
        scope.launch {
            val due = withContext(Dispatchers.IO) {
                com.learnerspinyin.ime.companion.Schedule.nextDue(
                    com.learnerspinyin.ime.companion.UserProgressDb.get(applicationContext).words().deck())
            }
            container?.showReviewPrompt(due)
        }
    }

    override fun onReviewAnswer(word: com.learnerspinyin.ime.companion.WordProgress, correct: Boolean) {
        container?.showReviewPrompt(null)
        scope.launch(Dispatchers.IO) {
            com.learnerspinyin.ime.companion.UserProgressDb.get(applicationContext).words().review(word.id, correct)
        }
    }

    override fun onReviewSkip() {
        prefs.edit().putLong("reviewSnoozeUntil", System.currentTimeMillis() + 3_600_000L).apply()
        container?.showReviewPrompt(null)
    }

    override fun onOpenDeck() {
        startActivity(android.content.Intent(this, com.learnerspinyin.ime.companion.MainActivity::class.java)
            .putExtra("deck", true)
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP))
    }

    private var quickMenu: android.widget.PopupWindow? = null

    override fun onSpaceLongPress(anchor: android.view.View) {
        quickMenu?.dismiss()
        val dark = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
        val item = android.widget.TextView(this).apply {
            text = "View deck"
            textSize = 17f
            setTextColor(if (dark) 0xFF111827.toInt() else 0xFFF9FAFB.toInt()) // inverse of the keyboard, so it stands out
            gravity = android.view.Gravity.CENTER_VERTICAL
            val pad = (16 * resources.displayMetrics.density).toInt()
            setPadding(pad, 0, pad, 0)
        }
        val menu = android.widget.PopupWindow(item, (200 * resources.displayMetrics.density).toInt(),
            (52 * resources.displayMetrics.density).toInt(), true).apply {
            isOutsideTouchable = true // tapping anywhere else just closes it
            elevation = 12f * resources.displayMetrics.density
            setBackgroundDrawable(android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = 14f * resources.displayMetrics.density
                setColor(if (dark) 0xFFE5E7EB.toInt() else 0xFF1F2937.toInt())
            })
        }
        item.setOnClickListener { menu.dismiss(); onOpenDeck() }
        quickMenu = menu
        try {
            menu.showAtLocation(anchor, android.view.Gravity.BOTTOM or android.view.Gravity.CENTER_HORIZONTAL, 0,
                (anchor.height * 0.3f).toInt() + (64 * resources.displayMetrics.density).toInt())
        } catch (_: Exception) { quickMenu = null }
    }

    override fun onSpace() {
        if (buffer.isNotEmpty()) commitTopOrRaw() else {
            currentInputConnection?.commitText(" ", 1)
            if (showingPredictions) { showingPredictions = false; container?.setCandidates(emptyList()) }
        }
    }

    override fun onEnter() {
        if (buffer.isNotEmpty()) {
            commit(buffer.toString()) // Enter while composing commits the raw text, like Gboard
            return
        }
        val info = currentInputEditorInfo
        val action = info.imeOptions and EditorInfo.IME_MASK_ACTION
        if (info.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION == 0 &&
            action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED
        ) {
            currentInputConnection?.performEditorAction(action)
        } else {
            sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
        }
    }

    override fun onGlobe() {
        // The full keyboard list, like Gboard's long-press on space, rather than cycling to the next one.
        (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).showInputMethodPicker()
    }

    private fun enterLabelFor(info: EditorInfo): String {
        if (info.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0) return "⏎"
        return when (info.imeOptions and EditorInfo.IME_MASK_ACTION) {
            EditorInfo.IME_ACTION_SEND -> "Send"
            EditorInfo.IME_ACTION_SEARCH -> "Search"
            EditorInfo.IME_ACTION_GO -> "Go"
            EditorInfo.IME_ACTION_NEXT -> "Next"
            EditorInfo.IME_ACTION_DONE -> "Done"
            else -> "⏎"
        }
    }

    private companion object {
        val RAW_TEXT_VARIATIONS = setOf(
            InputType.TYPE_TEXT_VARIATION_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
            InputType.TYPE_TEXT_VARIATION_URI,
        )
    }
}
