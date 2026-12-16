package com.learnerspinyin.ime.companion

import android.content.Context
import android.speech.tts.TextToSpeech
import java.util.Locale

/** Leitner spacing shared by the keyboard's review prompt and the app's drill. */
object Schedule {
    private const val HOUR = 3_600_000L
    private const val DAY = 24 * HOUR

    /** How long a word rests in each box before it is due again (box 0 = new or forgotten). */
    private val REST = longArrayOf(HOUR, DAY, 3 * DAY, 7 * DAY, 14 * DAY)

    fun isDue(w: WordProgress, now: Long = System.currentTimeMillis()): Boolean {
        if (!w.inDeck) return false
        val since = if (w.reviewCount == 0) w.lastLookupAt else w.lastReviewedAt
        return now - since >= REST[w.box.coerceIn(0, 4)]
    }

    fun nextDue(words: List<WordProgress>, now: Long = System.currentTimeMillis()): WordProgress? =
        words.filter { isDue(it, now) }.minWithOrNull(compareBy({ it.box }, { it.lastReviewedAt }, { -it.lookupCount }))
}

/** Thin wrapper over Android text-to-speech for Mandarin; reports when no Chinese voice is installed. */
class Speaker(context: Context, private val onUnavailable: () -> Unit) {
    private val appContext = context.applicationContext
    private var tts: TextToSpeech? = null
    private var ready = false
    private var failed = false
    private var pending: String? = null

    fun speak(text: String) {
        if (failed) { onUnavailable(); return }
        val engine = tts
        if (engine == null) {
            pending = text
            tts = TextToSpeech(appContext) { status ->
                val e = tts
                val ok = status == TextToSpeech.SUCCESS && e != null &&
                    e.setLanguage(Locale.SIMPLIFIED_CHINESE).let { it != TextToSpeech.LANG_MISSING_DATA && it != TextToSpeech.LANG_NOT_SUPPORTED }
                if (ok) {
                    ready = true
                    e!!.setSpeechRate(0.85f)
                    pending?.let { e.speak(it, TextToSpeech.QUEUE_FLUSH, null, "word") }
                } else {
                    failed = true
                    onUnavailable()
                }
                pending = null
            }
        } else if (ready) {
            engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "word")
        } else pending = text
    }

    fun shutdown() {
        tts?.shutdown()
        tts = null
    }
}
