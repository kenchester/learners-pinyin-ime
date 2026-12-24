import Foundation

public struct LexiconEntry: Equatable, Hashable {
    public var id: Int64
    public var simplified: String
    public var traditional: String
    public var pinyinToned: String
    public var pinyinNum: String
    public var tone: Int
    public var glosses: [String]
    /// True for the "raw pinyin" fallback card, which has no dictionary entry behind it.
    public var isFallback: Bool
    /// How many characters of the composing buffer this candidate covers when it is only a prefix
    /// of it (typed "tianqi", picked 天 -> 4). -1 means it covers the whole buffer.
    public var consumed: Int

    public init(id: Int64, simplified: String, traditional: String, pinyinToned: String, pinyinNum: String,
                tone: Int, glosses: [String], isFallback: Bool = false, consumed: Int = -1) {
        self.id = id; self.simplified = simplified; self.traditional = traditional
        self.pinyinToned = pinyinToned; self.pinyinNum = pinyinNum; self.tone = tone
        self.glosses = glosses; self.isFallback = isFallback; self.consumed = consumed
    }
}

public struct Compound: Equatable {
    public let simplified: String
    public let traditional: String
    public let pinyinToned: String
    public let gloss: String
}

public struct EntryDetail {
    public let entry: LexiconEntry
    public let hskLevel: Int?
    public let register: String?
    /// "舌 (tongue) + 甘 (sweet)" and, after a newline, an etymology hint. Nil for most words.
    public let components: String?
    public let fullDefinition: String
    public let compounds: [Compound]
}

/// Lookup behaviour switches that come from the toolbar pills.
public struct LookupMode: Hashable {
    public var strictTones: Bool
    public var english: Bool
    public init(strictTones: Bool = false, english: Bool = false) {
        self.strictTones = strictTones; self.english = english
    }
}
