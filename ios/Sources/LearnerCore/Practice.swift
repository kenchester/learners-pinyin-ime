import Foundation

/// Plain-text exports of the deck. Pure functions, like the Android `DeckExport`.
public enum DeckExport {
    private static func cell(_ s: String) -> String {
        s.contains(where: { $0 == "," || $0 == "\"" || $0 == "\n" }) ? "\"" + s.replacingOccurrences(of: "\"", with: "\"\"") + "\"" : s
    }

    public static func csv(_ words: [WordProgress], timeZone: TimeZone = .current) -> String {
        let fmt = DateFormatter()
        fmt.locale = Locale(identifier: "en_US_POSIX")
        fmt.timeZone = timeZone
        fmt.dateFormat = "yyyy-MM-dd"
        var out = "hanzi,traditional,pinyin,meaning,tone,lookups,last_lookup\n"
        for w in words {
            let date = fmt.string(from: Date(timeIntervalSince1970: Double(w.lastLookupAt) / 1000))
            out += [w.simplified, w.traditional, w.pinyinToned, w.glosses.joined(separator: "; "),
                    String(w.tone), String(w.lookupCount), date].map(cell).joined(separator: ",") + "\n"
        }
        return out
    }

    /// Anki "Import file" format: tab-separated, front = hanzi, back = pinyin + meanings.
    /// The leading #directives are read by Anki 2.1.54+ so no manual field mapping is needed.
    public static func anki(_ words: [WordProgress]) -> String {
        var out = "#separator:tab\n#html:true\n#tags column:3\n"
        for w in words {
            out += "\(w.simplified)\t\(w.pinyinToned)<br>\(w.glosses.joined(separator: "; "))\tlearners-pinyin tone\(w.tone)\n"
        }
        return out
    }
}

/// "Tones you look up most: 4th (6) · 3rd (4)". Every lookup counts once for each syllable's tone.
public enum ToneStats {
    public static func summary(_ rows: [WordProgress]) -> String {
        var byTone = [Int](repeating: 0, count: 6)
        for w in rows { for t in ToneDrill.tones(w) { byTone[t] += w.lookupCount } }
        let names = ["", "1st", "2nd", "3rd", "4th", "neutral"]
        let top = (1...5).filter { byTone[$0] > 0 }.sorted { byTone[$0] != byTone[$1] ? byTone[$0] > byTone[$1] : $0 < $1 }.prefix(3)
        if top.isEmpty { return "" }
        return "Tones you look up most: " + top.map { "\(names[$0]) (\(byTone[$0]))" }.joined(separator: " · ")
    }
}

/// The tone quiz: tap the tone of every syllable, in order.
public enum ToneDrill {
    /// Tone of each syllable ("ce4 suo3" -> [4, 3]); syllables without a digit count as neutral.
    public static func tones(_ w: WordProgress) -> [Int] {
        let t = w.pinyinNum.split(separator: " ").map { s -> Int in
            if let d = s.last.flatMap({ Int(String($0)) }), (1...5).contains(d) { return d }
            return 5
        }
        return t.isEmpty ? [w.tone] : t
    }

    public static func isCorrect(_ guess: [Int], for w: WordProgress) -> Bool { guess == tones(w) }

    /// Fifteen random words out of the thirty you look up most.
    public static func queue(from rows: [WordProgress], using g: inout some RandomNumberGenerator) -> [WordProgress] {
        Array(rows.prefix(30).shuffled(using: &g).prefix(15))
    }

    public static func queue(from rows: [WordProgress]) -> [WordProgress] {
        var g = SystemRandomNumberGenerator()
        return queue(from: rows, using: &g)
    }
}
