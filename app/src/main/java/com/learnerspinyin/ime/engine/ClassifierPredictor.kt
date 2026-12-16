package com.learnerspinyin.ime.engine

/**
 * Measure-word whisperer: right after a number or demonstrative is committed, offer the
 * eight most useful classifiers, each labelled with what it counts.
 */
object ClassifierPredictor {

    private val triggers: Set<Char> =
        ("一二三四五六七八九十两几这那哪" + "0123456789０１２３４５６７８９").toSet()

    fun triggers(lastChar: Char) = lastChar in triggers

    private class C(val hanzi: String, val pinyin: String, val num: String, val tone: Int, val counts: String)

    private val list = listOf(
        C("个", "gè", "ge4", 4, "general"),
        C("本", "běn", "ben3", 3, "books"),
        C("张", "zhāng", "zhang1", 1, "flat/paper"),
        C("杯", "bēi", "bei1", 1, "cups"),
        C("条", "tiáo", "tiao2", 2, "long/thin"),
        C("件", "jiàn", "jian4", 4, "clothing"),
        C("家", "jiā", "jia1", 1, "shops/firms"),
        C("只", "zhī", "zhi1", 1, "animals"),
    )

    /** Synthetic entries (negative ids). Traditional forms differ for 个/张/条/件. */
    fun suggestions(): List<LexiconEntry> = list.mapIndexed { i, c ->
        LexiconEntry(
            id = -(100L + i),
            simplified = c.hanzi,
            traditional = when (c.hanzi) { "个" -> "個"; "张" -> "張"; "条" -> "條"; "只" -> "隻"; else -> c.hanzi },
            pinyinToned = c.pinyin,
            pinyinNum = c.num,
            tone = c.tone,
            glosses = listOf(c.counts),
        )
    }
}
