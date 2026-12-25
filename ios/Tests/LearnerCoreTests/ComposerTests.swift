import Foundation
import Testing
@testable import LearnerCore

private let dictPath: String = {
    if let p = ProcessInfo.processInfo.environment["LEARNER_DICT"] { return p }
    let root = URL(fileURLWithPath: #filePath).deletingLastPathComponent().deletingLastPathComponent()
        .deletingLastPathComponent().deletingLastPathComponent()
    return root.appendingPathComponent("app/src/main/assets/learner_dict.sqlite").path
}()
private let haveDict = FileManager.default.fileExists(atPath: dictPath)
private let lex = haveDict ? try? Lexicon(path: dictPath) : nil

private final class Harness {
    let composer: Composer
    let deck: DeckStore
    var typed = ""
    init(deck: DeckStore = DeckStore(url: nil)) {
        self.deck = deck
        composer = Composer(lexicon: lex!, deck: deck)
        composer.onCommit = { [unowned self] in typed += $0 }
    }
    func type(_ s: String) { for c in s { composer.letter(c) } }
    var words: [String] { composer.state.candidates.map(\.simplified) }
}

@Suite(.enabled(if: haveDict, "dictionary not built")) struct ComposerTests {
    @Test func spaceCommitsTheTopCard() {
        let h = Harness()
        h.type("tianqi")
        #expect(h.composer.state.display == "tian'qi")
        h.composer.space()
        #expect(h.typed == "天气")
        #expect(!h.composer.state.composing)
    }

    @Test func pickingAPrefixKeepsComposingTheRest() {
        let h = Harness()
        h.type("tianqi")
        h.composer.pick(h.composer.state.candidates.first { $0.simplified == "天" }!)
        #expect(h.typed == "天")
        #expect(h.composer.buffer == "qi")
        #expect(h.words.contains("气"))
    }

    @Test func backspaceEditsTheBufferThenTheDocument() {
        let h = Harness()
        h.type("ni")
        #expect(h.composer.backspace() == false)
        #expect(h.composer.buffer == "n")
        #expect(h.composer.backspace() == false)
        #expect(h.composer.backspace() == true)
    }

    @Test func noMatchOffersTheRawText() {
        let h = Harness()
        h.type("xqz")
        #expect(h.composer.state.note == "No Hanzi match")
        h.composer.space()
        #expect(h.typed == "xqz")
    }

    @Test func incompleteSyllableIsQuiet() {
        let h = Harness()
        h.type("z")
        #expect(h.composer.state.note == nil)
        #expect(h.composer.state.candidates.isEmpty)
    }

    @Test func enterCommitsRawBuffer() {
        let h = Harness()
        h.type("ni")
        #expect(h.composer.enter())
        #expect(h.typed == "ni")
        #expect(!h.composer.enter())
    }

    @Test func englishModeFindsWordsAndFallsBackToPinyin() {
        let h = Harness()
        h.composer.setEnglish(true)
        h.type("increase")
        #expect(h.words.contains("增加"))
        #expect(h.composer.state.showPinyin)
        h.composer.setEnglish(true)  // resets
        h.type("cesuo")
        #expect(h.composer.state.note == "No English match - showing pinyin")
        #expect(h.words.contains("厕所"))
    }

    @Test func strictTonesNarrowTheList() {
        let h = Harness()
        h.composer.setStrictTones(true)
        h.type("tian")
        #expect(h.composer.state.toneDigits)
        h.composer.toneDigit(2)
        #expect(!h.composer.state.candidates.isEmpty)
        #expect(h.composer.state.candidates.allSatisfy { $0.pinyinNum.hasPrefix("tian2") })
        h.composer.setStrictTones(false)
        #expect(h.composer.buffer == "tian")
    }

    @Test func numbersWhisperMeasureWords() {
        let h = Harness()
        h.type("san")
        h.composer.pick(h.composer.state.candidates.first { $0.simplified == "三" }!)
        #expect(h.composer.state.candidates.count == 8)
        #expect(h.composer.state.showPinyin)
        h.composer.pick(h.composer.state.candidates[0])
        #expect(h.typed == "三个")
        #expect(h.composer.state.candidates.isEmpty)
    }

    @Test func apostropheAndAlternativeChips() {
        let h = Harness()
        h.type("xian")
        #expect(h.composer.state.alternatives.first?.buffer == "xi'an")
        h.composer.pickAlternative(h.composer.state.alternatives[0])
        #expect(h.composer.state.display == "xi'an")
        #expect(h.words.first != "先")
    }

    @Test func pickingTwiceTeachesTheRanking() {
        let h = Harness()
        h.type("xi'an")
        let want = h.composer.state.candidates.first { $0.simplified == "西安" }!
        h.composer.pick(want)
        h.type("xi'an"); h.composer.pick(h.composer.state.candidates.first { $0.simplified == "西安" }!)
        h.type("xian")
        #expect(h.composer.state.alternatives.first?.hanzi == "西安")
    }

    @Test func openingMoreSavesToTheDeckOnce() {
        let h = Harness()
        h.type("tian")
        let tian = h.composer.state.candidates.first { $0.simplified == "天" }!
        #expect(h.composer.detail(for: tian)?.inDeck == true)
        h.composer.setInDeck(tian, false)
        #expect(h.composer.detail(for: tian)?.inDeck == false)  // stays removed
        #expect(h.deck.all().first?.lookupCount == 2)
    }

    @Test func traditionalSwitchesTheCommittedText() {
        let h = Harness()
        h.composer.setTraditional(true)
        h.type("guo")
        h.composer.pick(h.composer.state.candidates.first { $0.simplified == "国" }!)
        #expect(h.typed == "國")
    }

    @Test func shiftedLettersCommitPendingFirst() {
        let h = Harness()
        h.type("ni")
        h.composer.literal("A")
        #expect(h.typed == "niA")
    }
}

@Suite struct DeckStoreTests {
    @Test func reviewClimbsAndDrops() {
        let d = DeckStore(url: nil)
        let e = LexiconEntry(id: 1, simplified: "天", traditional: "天", pinyinToned: "tiān", pinyinNum: "tian1", tone: 1, glosses: ["day"])
        let w = d.recordLookup(e, now: 1000)
        d.review(w, correct: true, now: 2000)
        d.review(w, correct: true, now: 3000)
        #expect(d.all()[0].box == 2)
        d.review(w, correct: false, now: 4000)
        #expect(d.all()[0].box == 0)
        #expect(d.all()[0].reviewCount == 3)
    }

    @Test func survivesRestart() throws {
        let url = FileManager.default.temporaryDirectory.appendingPathComponent("deck-\(UUID().uuidString).json")
        defer { try? FileManager.default.removeItem(at: url) }
        let e = LexiconEntry(id: 1, simplified: "天", traditional: "天", pinyinToned: "tiān", pinyinNum: "tian1", tone: 1, glosses: ["day", "sky"])
        let a = DeckStore(url: url)
        a.recordLookup(e)
        a.recordPick(e); a.recordPick(e)
        let b = DeckStore(url: url)
        #expect(b.deck().first?.glosses == ["day", "sky"])
        #expect(b.favourites()["天|tian1"] == 2)
    }
}
