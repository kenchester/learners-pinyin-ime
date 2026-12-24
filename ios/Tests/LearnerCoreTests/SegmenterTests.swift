import Testing
@testable import LearnerCore

private let seg = PinyinSegmenter(
    syllables: Set("tian qi wo ai ni hao xi an men zhong guo nv lve er".split(separator: " ").map(String.init) + ["xian", "tiana"]))

@Suite struct SegmenterTests {
    @Test func greedyButFinishable() { #expect(seg.segment("tiananmen").display == "tian'an'men") }
    @Test func twoSyllables() { #expect(seg.segment("tianqi").display == "tian'qi") }
    @Test func apostropheForcesBoundary() { #expect(seg.segment("xi'an").display == "xi'an") }
    @Test func withoutApostropheLongestWins() { #expect(seg.segment("xian").display == "xian") }
    @Test func offersTheOtherSplit() { #expect(seg.alternatives("xian") == [["xi", "an"]]) }
    @Test func noAlternativesOnceYouTypedAnApostrophe() { #expect(seg.alternatives("xi'an").isEmpty) }
    @Test func incompleteTailKept() {
        let r = seg.segment("tianzh")
        #expect(r.syllables.map(\.text) == ["tian"])
        #expect(r.rest == "zh")
    }
    @Test func tonesPinSyllable() {
        let r = seg.segment("tian2qi")
        #expect(r.syllables[0].tone == 2)
        #expect(r.syllables[1].tone == nil)
        #expect(r.syllables[0].end == 5)
    }
    @Test func garbageIsRest() {
        let r = seg.segment("xqz")
        #expect(r.syllables.isEmpty)
        #expect(r.rest == "xqz")
    }
    @Test func frontOfWordSurvivesBadTail() {
        let r = seg.segment("nihaoqz")
        #expect(r.syllables.map(\.text) == ["ni", "hao"])
        #expect(r.rest == "qz")
    }
    @Test func endIndexMarksWhereAPartialCommitStops() { #expect(seg.segment("woaini").syllables[1].end == 4) }
}
