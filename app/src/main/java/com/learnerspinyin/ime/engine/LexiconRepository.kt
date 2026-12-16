package com.learnerspinyin.ime.engine

import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class LexiconEntry(
    val id: Long,
    val simplified: String,
    val traditional: String,
    val pinyinToned: String,
    val pinyinNum: String,
    val tone: Int,
    val glosses: List<String>,
    /** True for the "raw pinyin" fallback card, which has no dictionary entry behind it. */
    val isFallback: Boolean = false,
    /**
     * How many characters of the composing buffer this candidate covers when it is only a
     * prefix of it (typed "tianqi", picked 天 -> 4). -1 means it covers the whole buffer.
     */
    val consumed: Int = -1,
)

data class Compound(val simplified: String, val traditional: String, val pinyinToned: String, val gloss: String)

data class EntryDetail(
    val entry: LexiconEntry,
    val hskLevel: Int?,
    val register: String?,
    /** "舌 (tongue) + 甘 (sweet)" and, after a newline, an etymology hint. Null for most words. */
    val components: String?,
    val fullDefinition: String,
    val compounds: List<Compound>,
)

/** Lookup behaviour switches that come from the toolbar pills. */
data class LookupMode(val strictTones: Boolean = false, val english: Boolean = false)

/**
 * Read-only access to learner_dict.sqlite. The database is copied out of assets on first run
 * (and again after every reinstall/update), then queried on Dispatchers.IO with an LRU cache.
 */
class LexiconRepository(private val context: Context) {

    private val cache = LruCache<String, List<LexiconEntry>>(500)
    @Volatile private var db: SQLiteDatabase? = null
    @Volatile private var segmenterInstance: PinyinSegmenter? = null
    private val lock = Any()

    /** Idempotent; call from a background thread as early as possible. */
    fun warmUp() {
        openDb()
    }

    /** Null until [warmUp] has finished. */
    val segmenter: PinyinSegmenter? get() = segmenterInstance

    private fun openDb(): SQLiteDatabase {
        db?.let { return it }
        synchronized(lock) {
            db?.let { return it }
            val file = context.getDatabasePath(DB_NAME)
            val prefs = context.getSharedPreferences("lexicon", Context.MODE_PRIVATE)
            val installStamp = context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime
            if (!file.exists() || prefs.getLong("installStamp", -1) != installStamp) {
                copyFromAssets(file)
                prefs.edit().putLong("installStamp", installStamp).apply()
            }
            val d = SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY)
            segmenterInstance = PinyinSegmenter(loadSyllables(d))
            db = d
            return d
        }
    }

    /** The syllable inventory comes from the data itself: every reading of every single character. */
    private fun loadSyllables(d: SQLiteDatabase): Set<String> {
        val out = HashSet<String>()
        d.rawQuery(
            "SELECT DISTINCT pinyin_plain FROM entries WHERE length(simplified) = 1 AND instr(pinyin_num, ' ') = 0",
            null,
        ).use { c -> while (c.moveToNext()) out += c.getString(0) }
        // Drop interjection oddities (m, n, ng, hm...) that would wreck segmentation.
        return out.filterTo(HashSet()) { s -> s.any { it in "aeiouv" } && s.length <= 6 }
    }

    private fun copyFromAssets(dest: File) {
        dest.parentFile?.mkdirs()
        val tmp = File(dest.path + ".tmp")
        context.assets.open(DB_NAME).use { input -> tmp.outputStream().use { input.copyTo(it, 64 * 1024) } }
        if (dest.exists()) dest.delete()
        check(tmp.renameTo(dest)) { "could not install $DB_NAME" }
    }

    // ---- candidates ------------------------------------------------------------------------

    /** True when the buffer is just the start of a syllable ("zh", "sh"): nothing to show, nothing wrong. */
    fun isIncompleteOnly(buffer: String, mode: LookupMode): Boolean {
        if (mode.english) return false
        val seg = segmenter?.segment(normalize(buffer)) ?: return false
        return seg.syllables.isEmpty() && segmenter!!.isPrefix(seg.rest)
    }

    /** What to show in the composing strip: tian'qi for pinyin, the word itself for English. */
    fun display(buffer: String, mode: LookupMode): String {
        if (mode.english) return ":$buffer"
        return segmenter?.segment(normalize(buffer))?.display ?: buffer
    }

    suspend fun candidates(buffer: String, mode: LookupMode, limit: Int = 60): List<LexiconEntry> {
        val key = if (mode.english) buffer.lowercase().filter { it in 'a'..'z' } else normalize(buffer)
        if (key.isEmpty()) return emptyList()
        val cacheKey = "${mode.strictTones}|${mode.english}|$limit|$key"
        cache.get(cacheKey)?.let { return it }
        val result = withContext(Dispatchers.IO) {
            if (mode.english) queryEnglish(key, limit) else queryPinyin(key, mode, limit)
        }
        cache.put(cacheKey, result)
        return result
    }

    private fun queryPinyin(raw: String, mode: LookupMode, limit: Int): List<LexiconEntry> {
        val d = openDb()
        val seg = segmenterInstance!!.segment(raw)
        val syls = seg.syllables
        val rest = seg.rest
        if (syls.isEmpty() && rest.isEmpty()) return emptyList()

        val plain = syls.joinToString("") { it.text }
        val fullKey = plain + rest
        val out = LinkedHashMap<Long, LexiconEntry>()

        fun tonePattern(upTo: Int): String? {
            if (!mode.strictTones || syls.take(upTo).none { it.tone != null }) return null
            return syls.take(upTo).joinToString(" ") { it.text + (it.tone ?: "_") }
        }

        fun run(sql: String, args: List<String>, consumed: Int) {
            d.rawQuery(sql, args.toTypedArray()).use { c ->
                while (c.moveToNext()) {
                    val e = read(c).copy(consumed = consumed)
                    out.putIfAbsent(e.id, e)
                }
            }
        }

        // 1. The whole buffer is complete: exact readings, single syllables before ti'an-style splits.
        if (rest.isEmpty() && syls.isNotEmpty()) {
            val pat = tonePattern(syls.size)
            // An apostrophe is a promise about syllable count: xi'an means two syllables, never 先.
            val exactCount = if ('\'' in raw) {
                " AND length(pinyin_num) - length(replace(pinyin_num, ' ', '')) = ${syls.size - 1}"
            } else ""
            run(
                "$SELECT FROM entries WHERE pinyin_plain = ?" + exactCount +
                    (if (pat != null) " AND pinyin_num LIKE ?" else "") +
                    " ORDER BY (instr(pinyin_num, ' ') > 0), freq_rank LIMIT ?",
                listOfNotNull(plain, pat, limit.toString()), -1,
            )
        }

        // 2. Words that start with what has been typed ("tianq" -> 天气).
        fun prefixMatches() {
            if (fullKey.length < 2) return
            val pat = tonePattern(syls.size)?.let { it + (if (rest.isNotEmpty()) " $rest" else "") + "%" }
            run(
                "$SELECT FROM entries WHERE pinyin_plain >= ? AND pinyin_plain < ? AND pinyin_plain != ? " +
                    "AND instr(pinyin_num, ' ') > 0" + (if (pat != null) " AND pinyin_num LIKE ?" else "") +
                    " ORDER BY freq_rank LIMIT 24",
                listOfNotNull(fullKey, fullKey + '\uffff', fullKey, pat), -1,
            )
        }

        // 3. Longest-first partial matches: "tianqi" also offers 天 (consuming "tian", keeping "qi").
        fun partialMatches() {
            for (k in syls.size - (if (rest.isEmpty()) 1 else 0) downTo 1) {
                val sub = syls.take(k).joinToString("") { it.text }
                val pat = tonePattern(k)
                run(
                    "$SELECT FROM entries WHERE pinyin_plain = ?" + (if (pat != null) " AND pinyin_num LIKE ?" else "") +
                        " ORDER BY freq_rank LIMIT ${if (k >= syls.size - 1) 10 else 5}",
                    listOfNotNull(sub, pat), syls[k - 1].end,
                )
            }
        }

        // A finished buffer prefers what it can commit now; an unfinished one prefers completions.
        if (rest.isEmpty()) { partialMatches(); prefixMatches() } else { prefixMatches(); partialMatches() }
        return out.values.take(limit)
    }

    /** `:increase` -> 增加, 添... Whole-word glosses first, then words that merely contain it. */
    private fun queryEnglish(word: String, limit: Int): List<LexiconEntry> {
        val d = openDb()
        val out = LinkedHashMap<Long, LexiconEntry>()
        fun run(sql: String, args: Array<String>) {
            d.rawQuery(sql, args).use { c -> while (c.moveToNext()) read(c).let { out.putIfAbsent(it.id, it) } }
        }
        val cols = SELECT_E
        run(
            "$cols FROM gloss_index g JOIN entries e ON e.id = g.entry_id WHERE g.word = ? " +
                "ORDER BY g.weight, g.freq_rank LIMIT ?",
            arrayOf(word, limit.toString()),
        )
        if (out.size < limit && word.length >= 2) {
            run(
                "$cols FROM gloss_index g JOIN entries e ON e.id = g.entry_id " +
                    "WHERE g.word >= ? AND g.word < ? AND g.word != ? ORDER BY g.weight, g.freq_rank LIMIT ?",
                arrayOf(word, word + '￿', word, (limit - out.size).toString()),
            )
        }
        return out.values.toList()
    }

    // ---- detail drawer -----------------------------------------------------------------------

    suspend fun detail(entry: LexiconEntry): EntryDetail? = withContext(Dispatchers.IO) {
        val d = openDb()
        // Classifier cards have synthetic ids: resolve them to the real entry by hanzi.
        val id = if (entry.id > 0) entry.id else
            d.rawQuery("SELECT id FROM entries WHERE simplified = ? ORDER BY freq_rank LIMIT 1", arrayOf(entry.simplified))
                .use { if (it.moveToFirst()) it.getLong(0) else return@withContext null }
        var hsk: Int? = null
        var register: String? = null
        var components: String? = null
        var full = ""
        var real = entry
        d.rawQuery(
            "$SELECT, hsk_level, register_tag, components, full_definition FROM entries WHERE id = ?",
            arrayOf(id.toString()),
        ).use { c ->
            if (!c.moveToFirst()) return@withContext null
            real = read(c)
            hsk = if (c.isNull(9)) null else c.getInt(9)
            register = if (c.isNull(10)) null else c.getString(10)
            components = if (c.isNull(11)) null else c.getString(11)
            full = c.getString(12)
        }
        val base = real.simplified.first().toString()
        val compounds = ArrayList<Compound>()
        d.rawQuery(
            "SELECT compound_simp, compound_trad, pinyin_toned, short_gloss FROM compounds " +
                "WHERE base_char = ? AND compound_simp != ? ORDER BY freq_rank LIMIT 6",
            arrayOf(base, real.simplified),
        ).use { c -> while (c.moveToNext()) compounds += Compound(c.getString(0), c.getString(1), c.getString(2), c.getString(3)) }
        EntryDetail(real, hsk, register, components, full, compounds)
    }

    private fun read(c: Cursor): LexiconEntry {
        val glosses = ArrayList<String>(3)
        for (i in 6..8) if (!c.isNull(i)) glosses += c.getString(i)
        return LexiconEntry(
            id = c.getLong(0),
            simplified = c.getString(1),
            traditional = c.getString(2),
            pinyinToned = c.getString(3),
            pinyinNum = c.getString(4),
            tone = c.getInt(5),
            glosses = glosses,
        )
    }

    fun close() {
        synchronized(lock) { db?.close(); db = null }
    }

    companion object {
        const val DB_NAME = "learner_dict.sqlite"
        private const val SELECT =
            "SELECT id, simplified, traditional, pinyin_toned, pinyin_num, tone_primary, gloss_1, gloss_2, gloss_3"

        private const val SELECT_E =
            "SELECT e.id, e.simplified, e.traditional, e.pinyin_toned, e.pinyin_num, e.tone_primary, " +
                "e.gloss_1, e.gloss_2, e.gloss_3"

        /** Lowercase, ü -> v (the database stores ü as v); keep letters, apostrophes and tone digits. */
        fun normalize(buffer: String): String =
            buffer.lowercase().replace("ü", "v").filter { it in 'a'..'z' || it == '\'' || it in '1'..'5' }
    }
}
