package com.learnerspinyin.ime.companion

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Plain-text exports of the review deck. Pure functions so they can be unit-tested. */
object DeckExport {

    private fun csvCell(s: String) =
        if (s.any { it == ',' || it == '"' || it == '\n' }) "\"" + s.replace("\"", "\"\"") + "\"" else s

    fun csv(words: List<WordProgress>): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val sb = StringBuilder("hanzi,traditional,pinyin,meaning,tone,lookups,last_lookup\n")
        for (w in words) {
            sb.append(listOf(
                w.simplified, w.traditional, w.pinyinToned, w.glosses.joinToString("; "),
                w.tone.toString(), w.lookupCount.toString(), fmt.format(Date(w.lastLookupAt)),
            ).joinToString(",") { csvCell(it) }).append('\n')
        }
        return sb.toString()
    }

    /**
     * Anki "Import file" format: tab-separated, front = hanzi, back = pinyin + meanings.
     * The leading #directives are read by Anki 2.1.54+ so no manual field mapping is needed.
     */
    fun anki(words: List<WordProgress>): String {
        val sb = StringBuilder("#separator:tab\n#html:true\n#tags column:3\n")
        for (w in words) {
            val back = "${w.pinyinToned}<br>${w.glosses.joinToString("; ")}"
            sb.append(w.simplified).append('\t').append(back).append('\t').append("learners-pinyin tone${w.tone}").append('\n')
        }
        return sb.toString()
    }
}
