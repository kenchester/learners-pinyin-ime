package com.learnerspinyin.ime.companion

import android.app.Activity
import android.content.Intent
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.learnerspinyin.ime.ui.Palette
import com.learnerspinyin.ime.ui.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Companion app: guided keyboard setup, and the review deck built from "More" lookups. */
class MainActivity : Activity() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val speaker by lazy {
        Speaker(this) { Toast.makeText(this, "No Chinese voice installed. Add one in Settings > Text-to-speech.", Toast.LENGTH_LONG).show() }
    }
    private lateinit var palette: Palette
    private lateinit var content: FrameLayout
    private lateinit var setupTab: TextView
    private lateinit var deckTab: TextView
    private lateinit var setup: SetupPage
    private lateinit var deck: DeckPage
    private var pendingExport: ((List<WordProgress>) -> String)? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        palette = Palette.from(this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(palette.background)
            setOnApplyWindowInsetsListener { v, insets ->
                // Target 35 is edge-to-edge: keep content clear of the status and gesture bars.
                val top: Int
                val bottom: Int
                if (android.os.Build.VERSION.SDK_INT >= 30) {
                    val b = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime())
                    top = b.top; bottom = b.bottom
                } else {
                    @Suppress("DEPRECATION") top = insets.systemWindowInsetTop
                    @Suppress("DEPRECATION") bottom = insets.systemWindowInsetBottom
                }
                v.setPadding(0, top, 0, bottom)
                insets
            }
        }
        content = FrameLayout(this)
        root.addView(content, LinearLayout.LayoutParams(MATCH, 0, 1f))

        val tabs = LinearLayout(this).apply { setBackgroundColor(palette.card) }
        setupTab = tab("Setup") { show(0) }
        deckTab = tab("Review deck") { show(1) }
        tabs.addView(setupTab, LinearLayout.LayoutParams(0, dp(52), 1f))
        tabs.addView(deckTab, LinearLayout.LayoutParams(0, dp(52), 1f))
        root.addView(tabs, LinearLayout.LayoutParams(MATCH, WRAP))
        setContentView(root)

        setup = SetupPage()
        deck = DeckPage()
        content.addView(setup.view)
        content.addView(deck.view)
        show(if (intent.getBooleanExtra("deck", false)) 1 else 0)
    }

    override fun onResume() {
        super.onResume()
        setup.refresh()
        if (deck.view.visibility == View.VISIBLE) deck.reload()
    }

    override fun onDestroy() {
        scope.cancel()
        speaker.shutdown()
        super.onDestroy()
    }

    private fun show(i: Int) {
        setup.view.visibility = if (i == 0) View.VISIBLE else View.GONE
        deck.view.visibility = if (i == 1) View.VISIBLE else View.GONE
        for ((t, on) in listOf(setupTab to (i == 0), deckTab to (i == 1))) {
            t.setTextColor(if (on) palette.tone(1) else palette.textSecondary)
            t.typeface = if (on) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        }
        if (i == 1) deck.reload() else setup.refresh()
    }

    private fun tab(label: String, onClick: () -> Unit) = TextView(this).apply {
        text = label; gravity = Gravity.CENTER; textSize = 15f; setOnClickListener { onClick() }
    }

    private fun text(t: String, sp: Float, color: Int = palette.textPrimary, bold: Boolean = false) =
        TextView(this).apply {
            text = t; setTextSize(TypedValue.COMPLEX_UNIT_SP, sp); setTextColor(color)
            if (bold) typeface = Typeface.DEFAULT_BOLD
        }

    private fun button(label: String, filled: Boolean = false, onClick: () -> Unit) = Button(this).apply {
        text = label; isAllCaps = false; setOnClickListener { onClick() }
        setTextColor(if (filled) 0xFFFFFFFF.toInt() else palette.textPrimary)
        background = GradientDrawable().apply {
            cornerRadius = dp(10).toFloat()
            if (filled) setColor(palette.tone(1)) else setColor(palette.cardFooter)
        }
    }

    // ===================================================================== Setup

    private inner class SetupPage {
        val view: ScrollView
        private val enableStatus = text("", 14)
        private val selectStatus = text("", 14)

        private fun text(t: String, sp: Int) = this@MainActivity.text(t, sp.toFloat(), palette.textSecondary)

        init {
            val col = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(20), dp(24), dp(20), dp(24))
            }
            col.addView(text("Learner's Pinyin", 28f, bold = true))
            col.addView(text("A Chinese keyboard that shows what every character means.", 15f, palette.textSecondary).apply {
                setPadding(0, dp(4), 0, dp(20))
            })

            col.addView(step("1  Turn the keyboard on", enableStatus))
            col.addView(button("Open keyboard settings") { startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)) })

            col.addView(step("2  Make it your active keyboard", selectStatus).apply { setPadding(0, dp(20), 0, 0) })
            col.addView(button("Choose keyboard", filled = true) {
                (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).showInputMethodPicker()
            })

            col.addView(step("3  Try it", null).apply { setPadding(0, dp(20), 0, 0) })
            col.addView(text("Type tian, tianqi or nihao and tap a card. Tap More on a card to see its breakdown; " +
                "that word then shows up in your Review deck.", 14).apply { setPadding(0, 0, 0, dp(8)) })
            col.addView(EditText(this@MainActivity).apply {
                hint = "Type pinyin here"; textSize = 18f; minLines = 3; gravity = Gravity.TOP
                setTextColor(palette.textPrimary); setHintTextColor(palette.textSecondary)
            })
            col.addView(text("About and credits", 14f, palette.textSecondary, bold = true).apply { setPadding(0, dp(28), 0, dp(4)) })
            col.addView(text(
                "Free and open source (MIT): github.com/kenchester/learners-pinyin-ime. Works offline and collects nothing.\n\n" +
                    "Dictionary data: CC-CEDICT (CC BY-SA 4.0, mdbg.net); word frequencies from SUBTLEX-CH by Cai & Brysbaert " +
                    "(2010), used with the authors' permission for free educational use; character parts from Make Me a Hanzi " +
                    "(LGPL 3.0 or later); HSK 3.0 levels from complete-hsk-vocabulary (MIT). The dictionary in this app is " +
                    "shared under CC BY-SA 4.0, and because of the SUBTLEX-CH permission this app must stay free. Full details " +
                    "and the build script are in the project.",
                12f, palette.textSecondary))
            view = ScrollView(this@MainActivity).apply { addView(col); isFillViewport = true }
        }

        private fun step(title: String, status: TextView?) = LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.VERTICAL
            addView(this@MainActivity.text(title, 18f, bold = true))
            if (status != null) addView(status)
        }

        fun refresh() {
            val pkg = packageName
            val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
            val enabled = imm.enabledInputMethodList.any { it.packageName == pkg }
            val selected = Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
                ?.startsWith("$pkg/") == true
            enableStatus.text = if (enabled) "✓ On" else "Not on yet"
            enableStatus.setTextColor(if (enabled) palette.tone(2) else palette.warning)
            selectStatus.text = if (selected) "✓ Active" else "Not active yet"
            selectStatus.setTextColor(if (selected) palette.tone(2) else palette.warning)
        }
    }

    // ===================================================================== Review deck

    private inner class DeckPage {
        val view = FrameLayout(this@MainActivity)
        private val list = RecyclerView(this@MainActivity)
        private val summary = text("", 14f, palette.textSecondary)
        private val stats = text("", 13f, palette.textSecondary)
        private val empty = text(
            "Nothing here yet.\n\nOpen More on any candidate card while typing and the word lands here, " +
                "most-looked-up first.", 15f, palette.textSecondary,
        ).apply { gravity = Gravity.CENTER; setPadding(dp(32), dp(32), dp(32), dp(32)) }
        private val adapter = Adapter()
        private var words: List<WordProgress> = emptyList()
        private val drill = DrillOverlay()
        private val toneDrill = ToneDrillOverlay()

        init {
            val col = LinearLayout(this@MainActivity).apply { orientation = LinearLayout.VERTICAL }
            val head = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(16), dp(16), dp(16), dp(8))
            }
            head.addView(text("Review deck", 24f, bold = true))
            head.addView(summary)
            head.addView(stats)
            val actions = LinearLayout(this@MainActivity).apply { setPadding(0, dp(8), 0, 0) }
            actions.addView(button("Drill", filled = true) { startDrill() }, LinearLayout.LayoutParams(0, WRAP, 1f))
            actions.addView(button("Tones") { startToneDrill() }, LinearLayout.LayoutParams(0, WRAP, 1f))
            actions.addView(button("CSV") { export("csv", "text/csv", DeckExport::csv) }, LinearLayout.LayoutParams(0, WRAP, 1f))
            actions.addView(button("Anki") { export("txt", "text/plain", DeckExport::anki) }, LinearLayout.LayoutParams(0, WRAP, 1f))
            head.addView(actions)
            col.addView(head)

            list.layoutManager = LinearLayoutManager(this@MainActivity)
            list.adapter = adapter
            list.clipToPadding = false
            list.setPadding(dp(8), 0, dp(8), dp(8))
            col.addView(list, LinearLayout.LayoutParams(MATCH, 0, 1f))
            view.addView(col)
            view.addView(empty, FrameLayout.LayoutParams(MATCH, MATCH))
            view.addView(drill.view)
            view.addView(toneDrill.view)
            view.visibility = View.GONE
        }

        fun reload() {
            scope.launch {
                val rows = withContext(Dispatchers.IO) { UserProgressDb.get(applicationContext).words().all() }
                words = rows
                adapter.notifyDataSetChanged()
                val inDeck = rows.count { it.inDeck }
                summary.text = "${rows.size} looked up · $inDeck in deck"
                stats.text = frictionSummary(rows)
                stats.visibility = if (stats.text.isEmpty()) View.GONE else View.VISIBLE
                empty.visibility = if (rows.isEmpty()) View.VISIBLE else View.GONE
            }
        }

        private fun frictionSummary(rows: List<WordProgress>): String {
            // Every lookup counts once for each syllable's tone, so 厕所 (4, 3) adds to both.
            val byTone = IntArray(6)
            for (w in rows) for (syl in w.pinyinNum.split(" ")) {
                val t = syl.lastOrNull()?.digitToIntOrNull() ?: continue
                if (t in 1..5) byTone[t] += w.lookupCount
            }
            val names = listOf("", "1st", "2nd", "3rd", "4th", "neutral")
            val top = (1..5).filter { byTone[it] > 0 }.sortedByDescending { byTone[it] }.take(3)
            if (top.isEmpty()) return ""
            return "Tones you look up most: " + top.joinToString(" · ") { "${names[it]} (${byTone[it]})" }
        }

        private fun startToneDrill() {
            scope.launch {
                val rows = withContext(Dispatchers.IO) { UserProgressDb.get(applicationContext).words().all() }
                if (rows.isEmpty()) Toast.makeText(this@MainActivity, "Look up some words first", Toast.LENGTH_SHORT).show()
                else toneDrill.start(rows.take(30).shuffled().take(15))
            }
        }

        private fun startDrill() {
            scope.launch {
                val queue = withContext(Dispatchers.IO) { UserProgressDb.get(applicationContext).words().drillQueue() }
                if (queue.isEmpty()) {
                    Toast.makeText(this@MainActivity, "Save some words first", Toast.LENGTH_SHORT).show()
                } else drill.start(queue.take(20))
            }
        }

        private fun export(ext: String, mime: String, build: (List<WordProgress>) -> String) {
            pendingExport = build
            val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = mime
                putExtra(Intent.EXTRA_TITLE, "learners-pinyin-deck.$ext")
            }
            @Suppress("DEPRECATION") startActivityForResult(intent, REQ_EXPORT)
        }

        private inner class Adapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
            override fun getItemCount() = words.size
            override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
                val row = LinearLayout(this@MainActivity).apply {
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(12), dp(10), dp(8), dp(10))
                    layoutParams = RecyclerView.LayoutParams(MATCH, WRAP).apply { setMargins(0, dp(3), 0, dp(3)) }
                }
                return object : RecyclerView.ViewHolder(row) {}
            }

            override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
                val w = words[position]
                val row = holder.itemView as LinearLayout
                row.removeAllViews()
                row.background = GradientDrawable().apply {
                    setColor(palette.card); cornerRadius = dp(10).toFloat()
                    setStroke(dp(3), palette.tone(w.tone)) // tone colour as a left-ish accent
                }
                row.addView(text(w.simplified, 26f).apply { minWidth = dp(64) })
                val mid = LinearLayout(this@MainActivity).apply { orientation = LinearLayout.VERTICAL }
                mid.addView(text(w.pinyinToned, 15f, palette.tone(w.tone), bold = true))
                mid.addView(text(w.glosses.joinToString(" · "), 13f, palette.textSecondary))
                row.addView(mid, LinearLayout.LayoutParams(0, WRAP, 1f))
                row.addView(text("×${w.lookupCount}", 13f, palette.textSecondary).apply { setPadding(dp(8), 0, dp(8), 0) })
                row.addView(text(if (w.inDeck) "★" else "☆", 22f, if (w.inDeck) palette.tone(1) else palette.textSecondary).apply {
                    setPadding(dp(8), dp(4), dp(8), dp(4))
                    setOnClickListener {
                        scope.launch {
                            withContext(Dispatchers.IO) { UserProgressDb.get(applicationContext).words().setInDeck(w.id, !w.inDeck) }
                            reload()
                        }
                    }
                })
                row.setOnLongClickListener {
                    scope.launch {
                        withContext(Dispatchers.IO) { UserProgressDb.get(applicationContext).words().delete(w.id) }
                        reload()
                    }
                    true
                }
            }
        }
    }

    // ===================================================================== Flip drill

    /** Full-screen flashcards: tap to flip, then mark "Again" or "Got it". */
    private inner class DrillOverlay {
        val view = LinearLayout(this@MainActivity)
        private val progress = text("", 14f, palette.textSecondary)
        private val hanzi = text("", 72f)
        private val answer = text("", 20f)
        private val hint = text("Tap the card to reveal", 14f, palette.textSecondary)
        private val buttons = LinearLayout(this@MainActivity)
        private var queue: List<WordProgress> = emptyList()
        private var index = 0
        private var revealed = false
        private var correct = 0

        init {
            view.orientation = LinearLayout.VERTICAL
            view.setBackgroundColor(palette.background)
            view.gravity = Gravity.CENTER_HORIZONTAL
            view.setPadding(dp(20), dp(20), dp(20), dp(20))
            view.visibility = View.GONE
            view.isClickable = true

            val top = LinearLayout(this@MainActivity).apply { gravity = Gravity.CENTER_VERTICAL }
            top.addView(progress, LinearLayout.LayoutParams(0, WRAP, 1f))
            top.addView(text("\uD83D\uDD0A", 20f, palette.textSecondary).apply {
                setPadding(dp(12), dp(8), dp(12), dp(8)); setOnClickListener { speaker.speak(queue[index].simplified) }
            })
            top.addView(text("✕ Done", 15f, palette.textSecondary).apply {
                setPadding(dp(12), dp(8), dp(4), dp(8)); setOnClickListener { finish(early = true) }
            })
            view.addView(top, LinearLayout.LayoutParams(MATCH, WRAP))

            val card = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(16), dp(16), dp(16), dp(16))
                background = GradientDrawable().apply { setColor(palette.card); cornerRadius = dp(16).toFloat() }
                setOnClickListener { reveal() }
            }
            hanzi.gravity = Gravity.CENTER
            answer.gravity = Gravity.CENTER
            hint.gravity = Gravity.CENTER
            card.addView(hanzi, LinearLayout.LayoutParams(MATCH, WRAP))
            card.addView(answer, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(16) })
            card.addView(hint, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(16) })
            view.addView(card, LinearLayout.LayoutParams(MATCH, 0, 1f).apply { topMargin = dp(12); bottomMargin = dp(12) })

            buttons.addView(button("Again") { grade(false) }, LinearLayout.LayoutParams(0, WRAP, 1f))
            buttons.addView(button("Got it", filled = true) { grade(true) }, LinearLayout.LayoutParams(0, WRAP, 1f))
            view.addView(buttons, LinearLayout.LayoutParams(MATCH, WRAP))
        }

        fun start(words: List<WordProgress>) {
            queue = words; index = 0; correct = 0
            view.visibility = View.VISIBLE
            showCard()
        }

        private fun showCard() {
            val w = queue[index]
            revealed = false
            progress.text = "${index + 1} / ${queue.size}"
            hanzi.text = w.simplified
            hanzi.setTextColor(palette.tone(w.tone))
            answer.text = ""
            hint.visibility = View.VISIBLE
            buttons.visibility = View.INVISIBLE
        }

        private fun reveal() {
            if (revealed) return
            val w = queue[index]
            revealed = true
            answer.text = w.pinyinToned + "\n" + w.glosses.joinToString("\n")
            hint.visibility = View.GONE
            buttons.visibility = View.VISIBLE
            speaker.speak(w.simplified)
        }

        private fun grade(ok: Boolean) {
            val w = queue[index]
            if (ok) correct++
            scope.launch(Dispatchers.IO) { UserProgressDb.get(applicationContext).words().review(w.id, ok) }
            if (index + 1 < queue.size) { index++; showCard() } else finish(early = false)
        }

        private fun finish(early: Boolean) {
            view.visibility = View.GONE
            if (!early) Toast.makeText(this@MainActivity, "Done: $correct of ${queue.size} remembered", Toast.LENGTH_LONG).show()
            deck.reload()
        }
    }

    private inner class ToneDrillOverlay {
        val view = LinearLayout(this@MainActivity)
        private val progress = text("", 14f, palette.textSecondary)
        private val hanzi = text("", 72f)
        private val slots = text("", 30f, bold = true)
        private val result = text("", 20f)
        private val gloss = text("", 15f, palette.textSecondary)
        private val toneRow = LinearLayout(this@MainActivity)
        private val next = button("Next", filled = true) { advance() }
        private var queue: List<WordProgress> = emptyList()
        private var index = 0
        private var correct = 0
        private var guess = mutableListOf<Int>()
        private var answered = false

        init {
            view.orientation = LinearLayout.VERTICAL
            view.setBackgroundColor(palette.background)
            view.gravity = Gravity.CENTER_HORIZONTAL
            view.setPadding(dp(20), dp(20), dp(20), dp(20))
            view.visibility = View.GONE
            view.isClickable = true

            val top = LinearLayout(this@MainActivity).apply { gravity = Gravity.CENTER_VERTICAL }
            top.addView(progress, LinearLayout.LayoutParams(0, WRAP, 1f))
            top.addView(text("\uD83D\uDD0A", 20f, palette.textSecondary).apply {
                setPadding(dp(12), dp(8), dp(12), dp(8)); setOnClickListener { speaker.speak(queue[index].simplified) }
            })
            top.addView(text("✕ Done", 15f, palette.textSecondary).apply {
                setPadding(dp(12), dp(8), dp(4), dp(8)); setOnClickListener { finish(early = true) }
            })
            view.addView(top, LinearLayout.LayoutParams(MATCH, WRAP))

            val card = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(16), dp(16), dp(16), dp(16))
                background = GradientDrawable().apply { setColor(palette.card); cornerRadius = dp(16).toFloat() }
            }
            for (t in listOf(hanzi, slots, result, gloss)) t.gravity = Gravity.CENTER
            card.addView(hanzi, LinearLayout.LayoutParams(MATCH, WRAP))
            card.addView(text("What are the tones?", 14f, palette.textSecondary).apply { gravity = Gravity.CENTER },
                LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(8) })
            card.addView(slots, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(8) })
            card.addView(result, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(16) })
            card.addView(gloss, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(4) })
            view.addView(card, LinearLayout.LayoutParams(MATCH, 0, 1f).apply { topMargin = dp(12); bottomMargin = dp(12) })

            val marks = listOf("\u02C9", "\u02CA", "\u02C7", "\u02CB", "\u02D9")
            for (t in 1..5) {
                toneRow.addView(TextView(this@MainActivity).apply {
                    text = "${marks[t - 1]}\n$t"
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
                    setTextColor(0xFFFFFFFF.toInt())
                    gravity = Gravity.CENTER
                    typeface = Typeface.DEFAULT_BOLD
                    background = GradientDrawable().apply { setColor(palette.tone(t)); cornerRadius = dp(14).toFloat() }
                    setOnClickListener { choose(t) }
                }, LinearLayout.LayoutParams(0, dp(64), 1f).apply { marginStart = dp(3); marginEnd = dp(3) })
            }
            view.addView(toneRow, LinearLayout.LayoutParams(MATCH, WRAP))
            view.addView(next, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(8) })
        }

        fun start(words: List<WordProgress>) {
            queue = words; index = 0; correct = 0
            view.visibility = View.VISIBLE
            showCard()
        }

        private fun sylCount(w: WordProgress) = w.pinyinNum.split(" ").size

        private fun showCard() {
            val w = queue[index]
            guess = mutableListOf(); answered = false
            progress.text = "${index + 1} / ${queue.size}"
            hanzi.text = w.simplified
            result.text = ""; gloss.text = ""
            renderSlots()
            toneRow.visibility = View.VISIBLE
            next.visibility = View.INVISIBLE
            speaker.speak(w.simplified)
        }

        private fun renderSlots() {
            val n = sylCount(queue[index])
            val sb = android.text.SpannableStringBuilder()
            for (i in 0 until n) {
                if (i > 0) sb.append("   ")
                val t = guess.getOrNull(i)
                val start = sb.length
                sb.append(t?.toString() ?: "_")
                sb.setSpan(android.text.style.ForegroundColorSpan(if (t != null) palette.tone(t) else palette.textSecondary),
                    start, sb.length, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            slots.text = sb
        }

        private fun choose(t: Int) {
            if (answered) return
            guess.add(t)
            renderSlots()
            val w = queue[index]
            if (guess.size < sylCount(w)) return
            answered = true
            val actual = w.pinyinNum.split(" ").map { it.last().digitToInt() }
            val ok = guess == actual
            if (ok) correct++
            result.text = (if (ok) "✓ " else "✗ ") + w.pinyinToned
            result.setTextColor(if (ok) 0xFF16A34A.toInt() else 0xFFDC2626.toInt())
            gloss.text = w.glosses.joinToString(" · ")
            toneRow.visibility = View.INVISIBLE
            next.visibility = View.VISIBLE
            next.text = if (index + 1 < queue.size) "Next" else "Finish"
            speaker.speak(w.simplified)
        }

        private fun advance() {
            if (index + 1 < queue.size) { index++; showCard() } else finish(early = false)
        }

        private fun finish(early: Boolean) {
            view.visibility = View.GONE
            if (!early) Toast.makeText(this@MainActivity, "Tones: $correct of ${queue.size} right", Toast.LENGTH_LONG).show()
        }
    }

    // ===================================================================== export result

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION") super.onActivityResult(requestCode, resultCode, data)
        val uri: Uri? = data?.data
        val build = pendingExport
        if (requestCode != REQ_EXPORT || resultCode != RESULT_OK || uri == null || build == null) return
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                try {
                    val rows = UserProgressDb.get(applicationContext).words().deck()
                    contentResolver.openOutputStream(uri)?.use { it.write(build(rows).toByteArray(Charsets.UTF_8)) }
                    rows.size
                } catch (e: Exception) { -1 }
            }
            Toast.makeText(
                this@MainActivity,
                if (ok >= 0) "Exported $ok words" else "Export failed",
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

    private companion object {
        const val REQ_EXPORT = 41
        const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
    }
}
