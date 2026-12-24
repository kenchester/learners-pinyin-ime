import Foundation
import Testing
@testable import LearnerCore

/// The dictionary is generated (python3 -I scripts/build_dict.py), so these skip when it is absent.
private let dictPath: String = {
    if let p = ProcessInfo.processInfo.environment["LEARNER_DICT"] { return p }
    let root = URL(fileURLWithPath: #filePath).deletingLastPathComponent().deletingLastPathComponent()
        .deletingLastPathComponent().deletingLastPathComponent()
    return root.appendingPathComponent("app/src/main/assets/learner_dict.sqlite").path
}()
private let haveDict = FileManager.default.fileExists(atPath: dictPath)
private let lex = haveDict ? try? Lexicon(path: dictPath) : nil

@Suite(.enabled(if: haveDict, "dictionary not built")) struct LexiconTests {
    @Test func tianqiOffersWeather() {
        let words = lex!.candidates("tianqi", mode: LookupMode()).map(\.simplified)
        #expect(words.contains("天气"))
        #expect(words.contains("天"))  // partial match, keeps "qi"
    }

    @Test func partialMatchRemembersWhereItStops() {
        let tian = lex!.candidates("tianqi", mode: LookupMode()).first { $0.simplified == "天" }
        #expect(tian?.consumed == 4)
    }

    @Test func apostropheMeansTwoSyllables() {
        let first = lex!.candidates("xi'an", mode: LookupMode()).first
        #expect(first?.pinyinNum == "xi1 an1")
        #expect(first?.simplified != "先")
    }

    @Test func strictTonesFilters() {
        let c = lex!.candidates("tian2", mode: LookupMode(strictTones: true))
        #expect(!c.isEmpty)
        #expect(c.allSatisfy { $0.pinyinNum.hasPrefix("tian2") })
    }

    @Test func englishLookup() {
        let words = lex!.candidates("increase", mode: LookupMode(english: true)).map(\.simplified)
        #expect(words.contains("增加"))
    }

    @Test func toiletGlossIsClean() {
        let e = lex!.candidates("cesuo", mode: LookupMode()).first { $0.simplified == "厕所" }
        #expect(e?.glosses.first == "toilet")
        #expect(e?.glosses.allSatisfy { !$0.contains(")") } == true)
    }

    @Test func nvTypesAsUmlaut() {
        #expect(lex!.candidates("nv", mode: LookupMode()).contains { $0.simplified == "女" })
    }

    @Test func detailHasCompounds() {
        let tian = lex!.candidates("tian", mode: LookupMode()).first { $0.simplified == "天" }!
        let d = lex!.detail(tian)
        #expect(d?.compounds.isEmpty == false)
        #expect(d?.hskLevel != nil)
    }

    @Test func classifierCardResolvesToRealEntry() {
        let ge = ClassifierPredictor.suggestions()[0]
        #expect(ge.id < 0)
        #expect(lex!.detail(ge)?.entry.simplified == "个")
    }
}

@Suite struct ScheduleTests {
    private let hour: Int64 = 3_600_000

    @Test func newWordDueAfterAnHour() {
        let w = WordProgress(simplified: "天", lastLookupAt: 0)
        #expect(!Schedule.isDue(w, now: hour - 1))
        #expect(Schedule.isDue(w, now: hour))
    }

    @Test func boxLengthensTheRest() {
        let w = WordProgress(simplified: "天", box: 2, reviewCount: 1, lastReviewedAt: 0)
        #expect(!Schedule.isDue(w, now: 24 * hour))
        #expect(Schedule.isDue(w, now: 72 * hour))
    }

    @Test func notInDeckIsNeverDue() { #expect(!Schedule.isDue(WordProgress(simplified: "天", inDeck: false), now: 1_000 * hour)) }

    @Test func lowestBoxFirst() {
        let a = WordProgress(simplified: "a", box: 3, reviewCount: 1)
        let b = WordProgress(simplified: "b", box: 0, reviewCount: 1)
        #expect(Schedule.nextDue([a, b], now: 10_000 * hour)?.simplified == "b")
    }

    @Test func classifiersTriggerAfterNumbers() {
        #expect(ClassifierPredictor.triggers("三"))
        #expect(ClassifierPredictor.triggers("这"))
        #expect(!ClassifierPredictor.triggers("天"))
        #expect(ClassifierPredictor.suggestions().count == 8)
    }
}
