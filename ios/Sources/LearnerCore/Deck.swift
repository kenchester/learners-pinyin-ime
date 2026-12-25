import Foundation

/// One row per (hanzi, reading) the learner has opened "More" on. Times are milliseconds since 1970.
/// Glosses are copied in so the review prompt never has to touch the dictionary.
public struct WordProgress: Codable, Equatable {
    public var simplified: String
    public var traditional: String
    public var pinyinToned: String
    public var pinyinNum: String
    public var tone: Int
    public var glosses: [String]
    public var lookupCount: Int
    public var firstLookupAt: Int64
    public var lastLookupAt: Int64
    public var inDeck: Bool
    /// Leitner box 0...4: 0 = new or forgotten.
    public var box: Int
    public var lastReviewedAt: Int64
    public var reviewCount: Int

    public var key: String { simplified + "|" + pinyinNum }

    public init(simplified: String, traditional: String? = nil, pinyinToned: String = "", pinyinNum: String = "",
                tone: Int = 5, glosses: [String] = [], inDeck: Bool = true, box: Int = 0, reviewCount: Int = 0,
                lookupCount: Int = 1, firstLookupAt: Int64 = 0, lastLookupAt: Int64 = 0, lastReviewedAt: Int64 = 0) {
        self.simplified = simplified; self.traditional = traditional ?? simplified
        self.pinyinToned = pinyinToned; self.pinyinNum = pinyinNum; self.tone = tone; self.glosses = glosses
        self.inDeck = inDeck; self.box = box; self.reviewCount = reviewCount; self.lookupCount = lookupCount
        self.firstLookupAt = firstLookupAt; self.lastLookupAt = lastLookupAt; self.lastReviewedAt = lastReviewedAt
    }
}

/// The learner's deck and pick counts, kept in one small JSON file. The keyboard owns it, so no App Group
/// or paid developer account is needed. Pass `url: nil` for an in-memory store (tests).
public final class DeckStore {
    private struct Saved: Codable { var words: [WordProgress]; var picks: [String: Int] }

    private let url: URL?
    private let lock = NSLock()
    private var words: [String: WordProgress] = [:]
    private var picks: [String: Int] = [:]

    public init(url: URL?) {
        self.url = url
        if let url, let data = try? Data(contentsOf: url), let saved = try? JSONDecoder().decode(Saved.self, from: data) {
            for w in saved.words { words[w.key] = w }
            picks = saved.picks
        }
    }

    private func save() {
        guard let url else { return }
        let saved = Saved(words: Array(words.values), picks: picks)
        guard let data = try? JSONEncoder().encode(saved) else { return }
        try? FileManager.default.createDirectory(at: url.deletingLastPathComponent(), withIntermediateDirectories: true)
        try? data.write(to: url, options: .atomic)
    }

    /// Everything looked up, most-looked-up first (the friction list).
    public func all() -> [WordProgress] {
        lock.lock(); defer { lock.unlock() }
        return words.values.sorted { ($0.lookupCount, $0.lastLookupAt) > ($1.lookupCount, $1.lastLookupAt) }
    }

    public func deck() -> [WordProgress] { all().filter { $0.inDeck } }

    /// Flip-drill order: weakest box first, then the card seen longest ago, then the most looked-up.
    public func drillQueue() -> [WordProgress] {
        deck().sorted { ($0.box, $0.lastReviewedAt, -$0.lookupCount) < ($1.box, $1.lastReviewedAt, -$1.lookupCount) }
    }

    public func find(_ e: LexiconEntry) -> WordProgress? {
        lock.lock(); defer { lock.unlock() }
        return words[e.simplified + "|" + e.pinyinNum]
    }

    /// Logs an opened "More" drawer. The first time a word is opened it goes into the deck automatically;
    /// after that the counter goes up but a word the learner removed stays removed.
    @discardableResult
    public func recordLookup(_ e: LexiconEntry, now: Int64 = Schedule.nowMillis()) -> WordProgress {
        lock.lock(); defer { lock.unlock() }
        let key = e.simplified + "|" + e.pinyinNum
        if var w = words[key] {
            w.lookupCount += 1; w.lastLookupAt = now
            words[key] = w; save()
            return w
        }
        let w = WordProgress(simplified: e.simplified, traditional: e.traditional, pinyinToned: e.pinyinToned,
                             pinyinNum: e.pinyinNum, tone: e.tone, glosses: Array(e.glosses.prefix(3)),
                             firstLookupAt: now, lastLookupAt: now)
        words[key] = w; save()
        return w
    }

    public func setInDeck(_ e: LexiconEntry, _ inDeck: Bool) {
        lock.lock(); defer { lock.unlock() }
        let key = e.simplified + "|" + e.pinyinNum
        guard var w = words[key] else { return }
        w.inDeck = inDeck
        words[key] = w; save()
    }

    /// Takes a word out of (or back into) the deck by its row; the lookup history stays.
    public func setInDeck(_ w: WordProgress, _ inDeck: Bool) {
        lock.lock(); defer { lock.unlock() }
        guard var cur = words[w.key] else { return }
        cur.inDeck = inDeck
        words[w.key] = cur; save()
    }

    public func remove(_ w: WordProgress) {
        lock.lock(); defer { lock.unlock() }
        words[w.key] = nil; save()
    }

    /// Leitner: a right answer climbs a box, a wrong one drops back to 0.
    public func review(_ w: WordProgress, correct: Bool, now: Int64 = Schedule.nowMillis()) {
        lock.lock(); defer { lock.unlock() }
        guard var cur = words[w.key] else { return }
        cur.box = correct ? min(cur.box + 1, 4) : 0
        cur.lastReviewedAt = now
        cur.reviewCount += 1
        words[w.key] = cur; save()
    }

    /// Counts a pick from the candidates; returns the new total.
    @discardableResult
    public func recordPick(_ e: LexiconEntry) -> Int {
        lock.lock(); defer { lock.unlock() }
        let key = e.simplified + "|" + e.pinyinNum
        let n = (picks[key] ?? 0) + 1
        picks[key] = n
        save()
        return n
    }

    /// Words picked at least twice, used to float favourites up.
    public func favourites() -> [String: Int] {
        lock.lock(); defer { lock.unlock() }
        return picks.filter { $0.value >= 2 }
    }
}
