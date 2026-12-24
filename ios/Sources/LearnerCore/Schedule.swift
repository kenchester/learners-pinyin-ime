import Foundation

/// One saved word's learning state. Times are milliseconds since 1970, as on Android.
public struct WordProgress: Equatable {
    public var simplified: String
    public var inDeck: Bool
    public var box: Int
    public var reviewCount: Int
    public var lookupCount: Int
    public var lastLookupAt: Int64
    public var lastReviewedAt: Int64

    public init(simplified: String, inDeck: Bool = true, box: Int = 0, reviewCount: Int = 0,
                lookupCount: Int = 1, lastLookupAt: Int64 = 0, lastReviewedAt: Int64 = 0) {
        self.simplified = simplified; self.inDeck = inDeck; self.box = box; self.reviewCount = reviewCount
        self.lookupCount = lookupCount; self.lastLookupAt = lastLookupAt; self.lastReviewedAt = lastReviewedAt
    }
}

/// Leitner spacing shared by the keyboard's review prompt and the app's drill.
public enum Schedule {
    private static let hour: Int64 = 3_600_000
    private static let day: Int64 = 24 * hour
    /// How long a word rests in each box before it is due again (box 0 = new or forgotten).
    private static let rest: [Int64] = [hour, day, 3 * day, 7 * day, 14 * day]

    public static func nowMillis() -> Int64 { Int64(Date().timeIntervalSince1970 * 1000) }

    public static func isDue(_ w: WordProgress, now: Int64 = nowMillis()) -> Bool {
        if !w.inDeck { return false }
        let since = w.reviewCount == 0 ? w.lastLookupAt : w.lastReviewedAt
        return now - since >= rest[min(max(w.box, 0), 4)]
    }

    public static func nextDue(_ words: [WordProgress], now: Int64 = nowMillis()) -> WordProgress? {
        words.filter { isDue($0, now: now) }.min { a, b in
            (a.box, a.lastReviewedAt, -a.lookupCount) < (b.box, b.lastReviewedAt, -b.lookupCount)
        }
    }
}
