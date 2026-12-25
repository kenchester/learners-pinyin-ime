import Foundation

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
