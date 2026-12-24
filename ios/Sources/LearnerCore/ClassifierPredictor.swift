import Foundation

/// Measure-word whisperer: right after a number or demonstrative is committed, offer the
/// eight most useful classifiers, each labelled with what it counts.
public enum ClassifierPredictor {
    private static let triggerChars = Set("一二三四五六七八九十两几这那哪0123456789０１２３４５６７８９")

    public static func triggers(_ lastChar: Character) -> Bool { triggerChars.contains(lastChar) }

    private static let list: [(hanzi: String, pinyin: String, num: String, tone: Int, counts: String)] = [
        ("个", "gè", "ge4", 4, "general"),
        ("本", "běn", "ben3", 3, "books"),
        ("张", "zhāng", "zhang1", 1, "flat/paper"),
        ("杯", "bēi", "bei1", 1, "cups"),
        ("条", "tiáo", "tiao2", 2, "long/thin"),
        ("件", "jiàn", "jian4", 4, "clothing"),
        ("家", "jiā", "jia1", 1, "shops/firms"),
        ("只", "zhī", "zhi1", 1, "animals"),
    ]

    /// Synthetic entries (negative ids). Traditional forms differ for 个/张/条/只.
    public static func suggestions() -> [LexiconEntry] {
        list.enumerated().map { i, c in
            let trad: String
            switch c.hanzi { case "个": trad = "個"; case "张": trad = "張"; case "条": trad = "條"; case "只": trad = "隻"; default: trad = c.hanzi }
            return LexiconEntry(id: -(100 + Int64(i)), simplified: c.hanzi, traditional: trad,
                                pinyinToned: c.pinyin, pinyinNum: c.num, tone: c.tone, glosses: [c.counts])
        }
    }
}
