package com.learnerspinyin.ime

import com.learnerspinyin.ime.companion.DeckExport
import com.learnerspinyin.ime.companion.WordProgress
import com.learnerspinyin.ime.engine.PinyinSegmenter
import org.junit.Assert.assertEquals
import org.junit.Test

class PinyinSegmenterTest {
    private val seg = PinyinSegmenter(
        "tian qi wo ai ni hao xi an men zhong guo nv lve er".split(" ").toSet() + setOf("xian", "tiana"),
    )

    @Test fun greedyButFinishable() = assertEquals("tian'an'men", seg.segment("tiananmen").display)
    @Test fun twoSyllables() = assertEquals("tian'qi", seg.segment("tianqi").display)
    @Test fun apostropheForcesBoundary() = assertEquals("xi'an", seg.segment("xi'an").display)
    @Test fun withoutApostropheLongestWins() = assertEquals("xian", seg.segment("xian").display)
    @Test fun offersTheOtherSplit() = assertEquals(listOf(listOf("xi", "an")), seg.alternatives("xian"))
    @Test fun noAlternativesOnceYouTypedAnApostrophe() = assertEquals(emptyList<List<String>>(), seg.alternatives("xi'an"))
    @Test fun incompleteTailKept() {
        val r = seg.segment("tianzh")
        assertEquals(listOf("tian"), r.syllables.map { it.text })
        assertEquals("zh", r.rest)
    }
    @Test fun tonesPinSyllable() {
        val r = seg.segment("tian2qi")
        assertEquals(2, r.syllables[0].tone)
        assertEquals(null, r.syllables[1].tone)
        assertEquals(5, r.syllables[0].end)
    }
    @Test fun garbageIsRest() {
        val r = seg.segment("xqz")
        assertEquals(0, r.syllables.size)
        assertEquals("xqz", r.rest)
    }
    @Test fun frontOfWordSurvivesBadTail() {
        val r = seg.segment("nihaoqz")
        assertEquals(listOf("ni", "hao"), r.syllables.map { it.text })
        assertEquals("qz", r.rest)
    }
    @Test fun endIndexMarksWhereAPartialCommitStops() = assertEquals(4, seg.segment("woaini").syllables[1].end)
}

class DeckExportTest {
    private fun w(simp: String, gloss: String) = WordProgress(
        simplified = simp, traditional = simp, pinyinToned = "tiān", pinyinNum = "tian1", tone = 1,
        gloss1 = gloss, gloss2 = "sky", gloss3 = null, lookupCount = 3, firstLookupAt = 43_200_000, lastLookupAt = 43_200_000, // noon UTC: same date in any timezone
    )

    @Test fun csvQuotesCommas() {
        val out = DeckExport.csv(listOf(w("天", "day, daytime")))
        assertEquals("hanzi,traditional,pinyin,meaning,tone,lookups,last_lookup", out.lines()[0])
        assertEquals("天,天,tiān,\"day, daytime; sky\",1,3,1970-01-01", out.lines()[1])
    }

    @Test fun ankiHasDirectivesAndTabs() {
        val out = DeckExport.anki(listOf(w("天", "day")))
        assertEquals("#separator:tab", out.lines()[0])
        assertEquals("天\ttiān<br>day; sky\tlearners-pinyin tone1", out.lines()[3])
    }
}
