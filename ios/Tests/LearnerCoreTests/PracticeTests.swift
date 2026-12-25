import Foundation
import Testing
@testable import LearnerCore

private func word(_ simp: String, toned: String, num: String, tone: Int, glosses: [String], looks: Int = 3, last: Int64 = 43_200_000) -> WordProgress {
    WordProgress(simplified: simp, traditional: simp, pinyinToned: toned, pinyinNum: num, tone: tone, glosses: glosses,
                 lookupCount: looks, firstLookupAt: last, lastLookupAt: last)
}

@Suite struct PracticeTests {
    private let utc = TimeZone(identifier: "UTC")!

    @Test func csvQuotesCommas() {
        let out = DeckExport.csv([word("天", toned: "tiān", num: "tian1", tone: 1, glosses: ["day, daytime", "sky"])], timeZone: utc)
        let lines = out.split(separator: "\n").map(String.init)
        #expect(lines[0] == "hanzi,traditional,pinyin,meaning,tone,lookups,last_lookup")
        #expect(lines[1] == "天,天,tiān,\"day, daytime; sky\",1,3,1970-01-01")
    }

    @Test func ankiHasDirectivesAndTabs() {
        let out = DeckExport.anki([word("天", toned: "tiān", num: "tian1", tone: 1, glosses: ["day", "sky"])])
        let lines = out.split(separator: "\n").map(String.init)
        #expect(lines[0] == "#separator:tab")
        #expect(lines[3] == "天\ttiān<br>day; sky\tlearners-pinyin tone1")
    }

    @Test func statsCountEverySyllable() {
        let rows = [word("厕所", toned: "cèsuǒ", num: "ce4 suo3", tone: 4, glosses: ["toilet"], looks: 2),
                    word("天", toned: "tiān", num: "tian1", tone: 1, glosses: ["day"], looks: 1)]
        #expect(ToneStats.summary(rows) == "Tones you look up most: 3rd (2) · 4th (2) · 1st (1)")
        #expect(ToneStats.summary([]) == "")
    }

    @Test func toneDrillGradesEachSyllableInOrder() {
        let w = word("厕所", toned: "cèsuǒ", num: "ce4 suo3", tone: 4, glosses: ["toilet"])
        #expect(ToneDrill.tones(w) == [4, 3])
        #expect(ToneDrill.isCorrect([4, 3], for: w))
        #expect(!ToneDrill.isCorrect([3, 4], for: w))
        #expect(!ToneDrill.isCorrect([4], for: w))
    }

    @Test func neutralToneWithoutDigit() {
        #expect(ToneDrill.tones(word("吗", toned: "ma", num: "ma", tone: 5, glosses: [])) == [5])
    }

    @Test func drillQueueIsWeakestFirst() {
        let d = DeckStore(url: nil)
        func entry(_ s: String, _ n: String) -> LexiconEntry {
            LexiconEntry(id: 1, simplified: s, traditional: s, pinyinToned: n, pinyinNum: n, tone: 1, glosses: ["x"])
        }
        let a = d.recordLookup(entry("甲", "jia3"), now: 1), b = d.recordLookup(entry("乙", "yi3"), now: 2)
        d.review(a, correct: true, now: 5)
        #expect(d.drillQueue().map(\.simplified) == ["乙", "甲"])
        _ = b
    }
}
