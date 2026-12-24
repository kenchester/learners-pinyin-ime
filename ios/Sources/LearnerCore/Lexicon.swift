import Foundation
import SQLite3

private let sqliteTransient = unsafeBitCast(-1, to: sqlite3_destructor_type.self)

public enum LexiconError: Error { case cannotOpen(String) }

/// Read-only access to learner_dict.sqlite (the same file the Android app uses).
///
/// Synchronous and thread-safe; call it from a background queue. In a keyboard extension the file can
/// be opened straight from the bundle, so there is no copy step and nothing extra to keep in memory.
public final class Lexicon {
    private var db: OpaquePointer?
    private let lock = NSLock()
    private var cache: [String: [LexiconEntry]] = [:]
    private var cacheOrder: [String] = []
    private let cacheLimit = 500
    public private(set) var segmenter: PinyinSegmenter!

    public init(path: String) throws {
        guard sqlite3_open_v2(path, &db, SQLITE_OPEN_READONLY | SQLITE_OPEN_FULLMUTEX, nil) == SQLITE_OK else {
            let msg = db.map { String(cString: sqlite3_errmsg($0)) } ?? "unknown"
            sqlite3_close(db)
            throw LexiconError.cannotOpen(msg)
        }
        segmenter = PinyinSegmenter(syllables: loadSyllables())
    }

    deinit { sqlite3_close(db) }

    /// The syllable inventory comes from the data itself: every reading of every single character.
    private func loadSyllables() -> Set<String> {
        var out = Set<String>()
        query("SELECT DISTINCT pinyin_plain FROM entries WHERE length(simplified) = 1 AND instr(pinyin_num, ' ') = 0", []) {
            out.insert(Self.text($0, 0)!)
        }
        // Drop interjection oddities (m, n, ng, hm...) that would wreck segmentation.
        return out.filter { s in s.contains { "aeiouv".contains($0) } && s.count <= 6 }
    }

    // MARK: - sqlite helpers

    private static func text(_ st: OpaquePointer, _ i: Int32) -> String? {
        sqlite3_column_type(st, i) == SQLITE_NULL ? nil : String(cString: sqlite3_column_text(st, i))
    }

    private func query(_ sql: String, _ args: [String], _ row: (OpaquePointer) -> Void) {
        var st: OpaquePointer?
        guard sqlite3_prepare_v2(db, sql, -1, &st, nil) == SQLITE_OK, let stmt = st else { sqlite3_finalize(st); return }
        defer { sqlite3_finalize(stmt) }
        for (i, a) in args.enumerated() { sqlite3_bind_text(stmt, Int32(i + 1), a, -1, sqliteTransient) }
        while sqlite3_step(stmt) == SQLITE_ROW { row(stmt) }
    }

    private func readEntry(_ st: OpaquePointer) -> LexiconEntry {
        var glosses: [String] = []
        for i in 6...8 { if let g = Self.text(st, Int32(i)) { glosses.append(g) } }
        return LexiconEntry(id: sqlite3_column_int64(st, 0), simplified: Self.text(st, 1)!, traditional: Self.text(st, 2)!,
                            pinyinToned: Self.text(st, 3)!, pinyinNum: Self.text(st, 4)!,
                            tone: Int(sqlite3_column_int(st, 5)), glosses: glosses)
    }

    private static let select =
        "SELECT id, simplified, traditional, pinyin_toned, pinyin_num, tone_primary, gloss_1, gloss_2, gloss_3"
    private static let selectE =
        "SELECT e.id, e.simplified, e.traditional, e.pinyin_toned, e.pinyin_num, e.tone_primary, e.gloss_1, e.gloss_2, e.gloss_3"

    /// Lowercase, ü -> v (the database stores ü as v); keep letters, apostrophes and tone digits.
    public static func normalize(_ buffer: String) -> String {
        String(buffer.lowercased().replacingOccurrences(of: "ü", with: "v").filter {
            ($0 >= "a" && $0 <= "z") || $0 == "'" || ($0 >= "1" && $0 <= "5")
        })
    }

    // MARK: - candidates

    /// True when the buffer is just the start of a syllable ("zh", "sh"): nothing to show, nothing wrong.
    public func isIncompleteOnly(_ buffer: String, mode: LookupMode) -> Bool {
        if mode.english { return false }
        let seg = segmenter.segment(Self.normalize(buffer))
        return seg.syllables.isEmpty && segmenter.isPrefix(seg.rest)
    }

    /// What to show in the composing strip: tian'qi for pinyin, the word itself for English.
    public func display(_ buffer: String, mode: LookupMode) -> String {
        mode.english ? ":\(buffer)" : segmenter.segment(Self.normalize(buffer)).display
    }

    public func candidates(_ buffer: String, mode: LookupMode, limit: Int = 60) -> [LexiconEntry] {
        let key = mode.english ? String(buffer.lowercased().filter { $0 >= "a" && $0 <= "z" }) : Self.normalize(buffer)
        if key.isEmpty { return [] }
        let cacheKey = "\(mode.strictTones)|\(mode.english)|\(limit)|\(key)"
        lock.lock(); defer { lock.unlock() }
        if let hit = cache[cacheKey] { return hit }
        let result = mode.english ? queryEnglish(key, limit) : queryPinyin(key, mode, limit)
        if cache.count >= cacheLimit, let oldest = cacheOrder.first { cache[oldest] = nil; cacheOrder.removeFirst() }
        cache[cacheKey] = result
        cacheOrder.append(cacheKey)
        return result
    }

    private func queryPinyin(_ raw: String, _ mode: LookupMode, _ limit: Int) -> [LexiconEntry] {
        let seg = segmenter.segment(raw)
        let syls = seg.syllables
        let rest = seg.rest
        if syls.isEmpty && rest.isEmpty { return [] }

        let plain = syls.map { $0.text }.joined()
        let fullKey = plain + rest
        var order: [Int64] = []
        var out: [Int64: LexiconEntry] = [:]

        func tonePattern(_ upTo: Int) -> String? {
            if !mode.strictTones || syls.prefix(upTo).allSatisfy({ $0.tone == nil }) { return nil }
            return syls.prefix(upTo).map { $0.text + ($0.tone.map(String.init) ?? "_") }.joined(separator: " ")
        }

        func run(_ sql: String, _ args: [String], consumed: Int) {
            query(sql, args) { st in
                var e = readEntry(st)
                e.consumed = consumed
                if out[e.id] == nil { out[e.id] = e; order.append(e.id) }
            }
        }

        // 1. The whole buffer is complete: exact readings, single syllables before ti'an-style splits.
        if rest.isEmpty && !syls.isEmpty {
            let pat = tonePattern(syls.count)
            // An apostrophe is a promise about syllable count: xi'an means two syllables, never 先.
            let exactCount = raw.contains("'")
                ? " AND length(pinyin_num) - length(replace(pinyin_num, ' ', '')) = \(syls.count - 1)" : ""
            run("\(Self.select) FROM entries WHERE pinyin_plain = ?" + exactCount +
                (pat != nil ? " AND pinyin_num LIKE ?" : "") +
                " ORDER BY (instr(pinyin_num, ' ') > 0), freq_rank LIMIT \(limit)",
                [plain] + (pat.map { [$0] } ?? []), consumed: -1)
        }

        // 2. Words that start with what has been typed ("tianq" -> 天气).
        func prefixMatches() {
            if fullKey.count < 2 { return }
            let pat = tonePattern(syls.count).map { $0 + (rest.isEmpty ? "" : " \(rest)") + "%" }
            run("\(Self.select) FROM entries WHERE pinyin_plain >= ? AND pinyin_plain < ? AND pinyin_plain != ? " +
                "AND instr(pinyin_num, ' ') > 0" + (pat != nil ? " AND pinyin_num LIKE ?" : "") +
                " ORDER BY freq_rank LIMIT 24",
                [fullKey, fullKey + "\u{ffff}", fullKey] + (pat.map { [$0] } ?? []), consumed: -1)
        }

        // 3. Longest-first partial matches: "tianqi" also offers 天 (consuming "tian", keeping "qi").
        func partialMatches() {
            let top = syls.count - (rest.isEmpty ? 1 : 0)
            if top < 1 { return }
            for k in stride(from: top, through: 1, by: -1) {
                let sub = syls.prefix(k).map { $0.text }.joined()
                let pat = tonePattern(k)
                run("\(Self.select) FROM entries WHERE pinyin_plain = ?" + (pat != nil ? " AND pinyin_num LIKE ?" : "") +
                    " ORDER BY freq_rank LIMIT \(k >= syls.count - 1 ? 10 : 5)",
                    [sub] + (pat.map { [$0] } ?? []), consumed: syls[k - 1].end)
            }
        }

        // A finished buffer prefers what it can commit now; an unfinished one prefers completions.
        if rest.isEmpty { partialMatches(); prefixMatches() } else { prefixMatches(); partialMatches() }
        return order.prefix(limit).map { out[$0]! }
    }

    /// `increase` -> 增加, 添... Whole-word glosses first, then words that merely contain it.
    private func queryEnglish(_ word: String, _ limit: Int) -> [LexiconEntry] {
        var order: [Int64] = []
        var out: [Int64: LexiconEntry] = [:]
        func run(_ sql: String, _ args: [String]) {
            query(sql, args) { st in
                let e = readEntry(st)
                if out[e.id] == nil { out[e.id] = e; order.append(e.id) }
            }
        }
        run("\(Self.selectE) FROM gloss_index g JOIN entries e ON e.id = g.entry_id WHERE g.word = ? " +
            "ORDER BY g.weight, g.freq_rank LIMIT \(limit)", [word])
        if order.count < limit && word.count >= 2 {
            run("\(Self.selectE) FROM gloss_index g JOIN entries e ON e.id = g.entry_id " +
                "WHERE g.word >= ? AND g.word < ? AND g.word != ? ORDER BY g.weight, g.freq_rank LIMIT \(limit - order.count)",
                [word, word + "\u{ffff}", word])
        }
        return order.map { out[$0]! }
    }

    // MARK: - detail drawer

    public func detail(_ entry: LexiconEntry) -> EntryDetail? {
        lock.lock(); defer { lock.unlock() }
        // Classifier cards have synthetic ids: resolve them to the real entry by hanzi.
        var id = entry.id
        if id <= 0 {
            var found: Int64?
            query("SELECT id FROM entries WHERE simplified = ? ORDER BY freq_rank LIMIT 1", [entry.simplified]) {
                found = sqlite3_column_int64($0, 0)
            }
            guard let f = found else { return nil }
            id = f
        }
        var real: LexiconEntry?
        var hsk: Int?, register: String?, components: String?, full = ""
        query("\(Self.select), hsk_level, register_tag, components, full_definition FROM entries WHERE id = ?", [String(id)]) { st in
            real = readEntry(st)
            hsk = sqlite3_column_type(st, 9) == SQLITE_NULL ? nil : Int(sqlite3_column_int(st, 9))
            register = Self.text(st, 10)
            components = Self.text(st, 11)
            full = Self.text(st, 12) ?? ""
        }
        guard let r = real else { return nil }
        var compounds: [Compound] = []
        query("SELECT compound_simp, compound_trad, pinyin_toned, short_gloss FROM compounds " +
              "WHERE base_char = ? AND compound_simp != ? ORDER BY freq_rank LIMIT 6",
              [String(r.simplified.first!), r.simplified]) { st in
            compounds.append(Compound(simplified: Self.text(st, 0)!, traditional: Self.text(st, 1)!,
                                      pinyinToned: Self.text(st, 2)!, gloss: Self.text(st, 3)!))
        }
        return EntryDetail(entry: r, hskLevel: hsk, register: register, components: components,
                           fullDefinition: full, compounds: compounds)
    }
}
