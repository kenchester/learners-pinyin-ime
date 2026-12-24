import Foundation

/// Splits typed pinyin into syllables ("tianqi" -> tian'qi).
///
/// Longest-match-first, but a syllable is only taken if the rest can still be segmented, so
/// "tiananmen" -> tian'an'men and not tian'anm... An apostrophe forces a boundary ("xi'an"),
/// a trailing 1-5 pins the tone of the syllable before it ("tian2"), and an unfinished last
/// syllable ("tianq") is returned as `Result.rest` instead of being rejected.
public final class PinyinSegmenter {
    private let syllables: Set<String>
    private let prefixes: Set<String>
    private let maxLen: Int

    public init(syllables: Set<String>) {
        self.syllables = syllables
        var p = Set<String>()
        for s in syllables { for n in 1...max(1, s.count) { p.insert(String(s.prefix(n))) } }
        prefixes = p
        maxLen = syllables.map { $0.count }.max() ?? 1
    }

    /// `end` is the exclusive index into the raw buffer after this syllable and its tone digit.
    public struct Syl: Equatable {
        public let text: String
        public let tone: Int?
        public let end: Int
    }

    public struct Result: Equatable {
        public let syllables: [Syl]
        public let rest: String

        public var display: String {
            (syllables.map { $0.text + ($0.tone.map(String.init) ?? "") } + (rest.isEmpty ? [] : [rest]))
                .joined(separator: "'")
        }
    }

    public func isPrefix(_ s: String) -> Bool { prefixes.contains(s) }

    private func sub(_ c: [Character], _ a: Int, _ b: Int) -> String { String(c[a..<b]) }

    private static func isLetter(_ c: Character) -> Bool { c >= "a" && c <= "z" }
    private static func isToneDigit(_ c: Character) -> Bool { c >= "1" && c <= "5" }

    /// Other complete ways to cut a plain-letter buffer into syllables ("xian" -> xi|an besides xian),
    /// for the "did you mean xi'an?" chips. Empty if the buffer has digits or apostrophes already.
    public func alternatives(_ letters: String) -> [[String]] {
        let chars = Array(letters)
        if chars.isEmpty || chars.contains(where: { !Self.isLetter($0) }) { return [] }
        let current = segment(letters).syllables.map { $0.text }
        var out: [[String]] = []
        func dfs(_ p: Int, _ acc: inout [String]) {
            if out.count >= 40 { return }
            if p == chars.count { if acc != current { out.append(acc) }; return }
            for len in stride(from: min(maxLen, chars.count - p), through: 1, by: -1) {
                let s = sub(chars, p, p + len)
                if syllables.contains(s) { acc.append(s); dfs(p + len, &acc); acc.removeLast() }
            }
        }
        var acc: [String] = []
        dfs(0, &acc)
        return out
    }

    public func segment(_ raw: String) -> Result {
        let chars = Array(raw)
        var out: [Syl] = []
        var rest = ""
        var i = 0
        while i < chars.count {
            let c = chars[i]
            if c == "'" || !Self.isLetter(c) { i += 1; continue }
            var j = i
            while j < chars.count && Self.isLetter(chars[j]) { j += 1 }
            let letters = sub(chars, i, j)
            let tone: Int? = (j < chars.count && Self.isToneDigit(chars[j])) ? Int(String(chars[j])) : nil
            let runEnd = tone != nil ? j + 1 : j
            let isFinalRun = runEnd >= chars.count
            let (parts, tail) = segmentRun(letters, allowTail: isFinalRun && tone == nil)

            var pos = i
            for (idx, p) in parts.enumerated() {
                pos += p.count
                let last = idx == parts.count - 1 && tail.isEmpty
                out.append(Syl(text: p, tone: last ? tone : nil, end: last ? runEnd : pos))
            }
            if !tail.isEmpty { rest = tail; break }
            i = runEnd
        }
        return Result(syllables: out, rest: rest)
    }

    private func segmentRun(_ str: String, allowTail: Bool) -> ([String], String) {
        let s = Array(str)
        let n = s.count
        var ok = [Bool](repeating: false, count: n + 1)
        ok[n] = true
        if n > 0 {
            for p in stride(from: n - 1, through: 0, by: -1) {
                ok[p] = (allowTail && prefixes.contains(sub(s, p, n))) ||
                    (1...min(maxLen, n - p)).contains { syllables.contains(sub(s, p, p + $0)) && ok[p + $0] }
            }
        }
        var parts: [String] = []
        var p = 0
        while p < n {
            let top = min(maxLen, n - p)
            if let fit = stride(from: top, through: 1, by: -1).first(where: { syllables.contains(sub(s, p, p + $0)) && ok[p + $0] }) {
                parts.append(sub(s, p, p + fit)); p += fit; continue
            }
            if allowTail && prefixes.contains(sub(s, p, n)) { return (parts, sub(s, p, n)) }
            // Dead end: still peel off any valid syllable so the front of the word stays usable.
            guard let any = stride(from: top, through: 1, by: -1).first(where: { syllables.contains(sub(s, p, p + $0)) }) else {
                return (parts, sub(s, p, n))
            }
            parts.append(sub(s, p, p + any)); p += any
        }
        return (parts, "")
    }
}
