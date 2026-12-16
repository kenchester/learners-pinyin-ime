package com.learnerspinyin.ime.engine

/**
 * Splits typed pinyin into syllables ("tianqi" -> tian'qi).
 *
 * Longest-match-first, but a syllable is only taken if the rest can still be segmented, so
 * "tiananmen" -> tian'an'men and not tian'anm.. An apostrophe forces a boundary ("xi'an"),
 * a trailing 1-5 pins the tone of the syllable before it ("tian2"), and an unfinished last
 * syllable ("tianq") is returned as [Result.rest] instead of being rejected.
 */
class PinyinSegmenter(private val syllables: Set<String>) {

    private val prefixes: Set<String> =
        syllables.flatMapTo(HashSet()) { s -> (1..s.length).map { s.substring(0, it) } }
    private val maxLen = syllables.maxOfOrNull { it.length } ?: 1

    /** [end] is the exclusive index into the raw buffer after this syllable and its tone digit. */
    data class Syl(val text: String, val tone: Int?, val end: Int)

    data class Result(val syllables: List<Syl>, val rest: String) {
        val display: String
            get() = (syllables.map { it.text + (it.tone ?: "") } + listOfNotNull(rest.ifEmpty { null }))
                .joinToString("'")
    }

    fun isPrefix(s: String) = s in prefixes

    /**
     * Other complete ways to cut a plain-letter buffer into syllables ("xian" -> xi|an besides xian),
     * for the "did you mean xi'an?" chips. Empty if the buffer has digits or apostrophes already.
     */
    fun alternatives(letters: String): List<List<String>> {
        if (letters.isEmpty() || letters.any { it !in 'a'..'z' }) return emptyList()
        val current = segment(letters).syllables.map { it.text }
        val out = ArrayList<List<String>>()
        fun dfs(p: Int, acc: ArrayList<String>) {
            if (out.size >= 40) return
            if (p == letters.length) { if (acc != current) out += ArrayList(acc); return }
            for (len in minOf(maxLen, letters.length - p) downTo 1) {
                val s = letters.substring(p, p + len)
                if (s in syllables) { acc += s; dfs(p + len, acc); acc.removeAt(acc.lastIndex) }
            }
        }
        dfs(0, ArrayList())
        return out
    }

    fun segment(raw: String): Result {
        val out = ArrayList<Syl>()
        var rest = ""
        var i = 0
        while (i < raw.length) {
            val c = raw[i]
            if (c == '\'' || c !in 'a'..'z') { i++; continue }
            var j = i
            while (j < raw.length && raw[j] in 'a'..'z') j++
            val letters = raw.substring(i, j)
            val tone = if (j < raw.length && raw[j] in '1'..'5') raw[j] - '0' else null
            val runEnd = if (tone != null) j + 1 else j
            val isFinalRun = runEnd >= raw.length
            val (parts, tail) = segmentRun(letters, allowTail = isFinalRun && tone == null)

            var pos = i
            parts.forEachIndexed { idx, p ->
                pos += p.length
                val last = idx == parts.lastIndex && tail.isEmpty()
                out += Syl(p, if (last) tone else null, if (last) runEnd else pos)
            }
            if (tail.isNotEmpty()) { rest = tail; break }
            i = runEnd
        }
        return Result(out, rest)
    }

    private fun segmentRun(s: String, allowTail: Boolean): Pair<List<String>, String> {
        val n = s.length
        val ok = BooleanArray(n + 1)
        ok[n] = true
        for (p in n - 1 downTo 0) {
            ok[p] = (allowTail && s.substring(p) in prefixes) ||
                (1..minOf(maxLen, n - p)).any { s.substring(p, p + it) in syllables && ok[p + it] }
        }
        val parts = ArrayList<String>()
        var p = 0
        while (p < n) {
            val fit = (minOf(maxLen, n - p) downTo 1).firstOrNull { s.substring(p, p + it) in syllables && ok[p + it] }
            if (fit != null) { parts += s.substring(p, p + fit); p += fit; continue }
            if (allowTail && s.substring(p) in prefixes) return parts to s.substring(p)
            // Dead end: still peel off any valid syllable so the front of the word stays usable.
            val any = (minOf(maxLen, n - p) downTo 1).firstOrNull { s.substring(p, p + it) in syllables }
            if (any == null) return parts to s.substring(p)
            parts += s.substring(p, p + any); p += any
        }
        return parts to ""
    }
}
