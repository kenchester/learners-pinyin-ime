import Foundation

/// The typing state machine behind the keyboard: it owns the pinyin buffer, runs lookups, and decides what
/// to commit. A port of the logic in LearnersPinyinService.kt, with no UI so it can be tested on a Mac.
///
/// The view layer sends key events in and renders `state`; text leaves through `onCommit`.
public final class Composer {
    public struct Alternative: Equatable {
        public let buffer: String
        public let hanzi: String
    }

    public struct State: Equatable {
        /// What to show in the composing strip ("tian'qi", or ":increase" in English mode).
        public var display = ""
        /// A short hint under the strip ("No Hanzi match").
        public var note: String?
        public var candidates: [LexiconEntry] = []
        /// English and measure-word cards swap their last gloss for tone-coloured pinyin.
        public var showPinyin = false
        /// "Did you mean xi'an 西安?" chips.
        public var alternatives: [Alternative] = []
        /// Whether the 1-5 tone buttons should be shown.
        public var toneDigits = false
        /// True while there is something in the buffer.
        public var composing = false

        public init(display: String = "", note: String? = nil, candidates: [LexiconEntry] = [], showPinyin: Bool = false,
                    alternatives: [Alternative] = [], toneDigits: Bool = false, composing: Bool = false) {
            self.display = display; self.note = note; self.candidates = candidates; self.showPinyin = showPinyin
            self.alternatives = alternatives; self.toneDigits = toneDigits; self.composing = composing
        }
    }

    public private(set) var state = State()
    public private(set) var mode = LookupMode()
    public private(set) var traditional = false
    public private(set) var buffer = ""

    /// Text to insert into the document.
    public var onCommit: ((String) -> Void)?
    public var onState: ((State) -> Void)?

    private let lexicon: Lexicon
    private let deck: DeckStore?
    private var candidates: [LexiconEntry] = []
    private var favourites: [String: Int]
    private var showingPredictions = false

    public init(lexicon: Lexicon, deck: DeckStore? = nil) {
        self.lexicon = lexicon
        self.deck = deck
        favourites = deck?.favourites() ?? [:]
    }

    // MARK: - settings

    public func setTraditional(_ on: Bool) { traditional = on }

    public func setStrictTones(_ on: Bool) {
        mode.strictTones = on
        if !on { while let c = buffer.last, c >= "1" && c <= "5" { buffer.removeLast() } } // digits only exist in strict mode
        if !buffer.isEmpty { update() } else { publishEmpty() }
    }

    public func setEnglish(_ on: Bool) {
        mode.english = on
        reset() // the buffer means something different now
    }

    public func reset() {
        buffer = ""
        candidates = []
        showingPredictions = false
        publishEmpty()
    }

    // MARK: - key events

    public func letter(_ ch: Character) {
        buffer.append(ch)
        update()
    }

    /// A shifted letter, or any letter in a field that wants raw text: commit what is pending, then the letter.
    public func literal(_ s: String) {
        if !buffer.isEmpty { commit(buffer) }
        onCommit?(s)
        showingPredictions = false
    }

    public func toneDigit(_ d: Int) {
        guard !mode.english, let last = buffer.last, last >= "a" && last <= "z" else { return }
        buffer.append(String(d))
        update()
    }

    /// Punctuation, digits and the apostrophe.
    public func symbol(_ s: String) {
        if !buffer.isEmpty {
            if s == "'" && !mode.english { buffer.append("'"); update(); return }  // manual syllable break: xi'an
            if s.count == 1, let d = Int(s), (1...5).contains(d), mode.strictTones, !mode.english { toneDigit(d); return }
            commitTopOrRaw()
        }
        onCommit?(s)
        showingPredictions = false
        if s.count == 1, let c = s.first, c >= "1" && c <= "9" { afterCommit(s) } else { setCandidatesOnly([]) }
    }

    /// Returns true when the caller should delete a character from the document.
    public func backspace() -> Bool {
        if !buffer.isEmpty { buffer.removeLast(); update(); return false }
        if showingPredictions { showingPredictions = false; setCandidatesOnly([]) }
        return true
    }

    public func space() {
        if !buffer.isEmpty { commitTopOrRaw(); return }
        onCommit?(" ")
        if showingPredictions { showingPredictions = false; setCandidatesOnly([]) }
    }

    /// Returns true if Return was used up committing the raw buffer (like Gboard); false means pass it on.
    public func enter() -> Bool {
        guard !buffer.isEmpty else { return false }
        commit(buffer)
        return true
    }

    // MARK: - choosing

    public func pick(_ entry: LexiconEntry) {
        if entry.isFallback { commit(entry.simplified); return }
        if entry.id > 0, let deck {
            if deck.recordPick(entry) >= 2 { favourites[entry.simplified + "|" + entry.pinyinNum] = 2 }
            favourites = deck.favourites()
        }
        let text = hanziOf(entry)
        let consumed = entry.consumed
        if !mode.english, consumed >= 1, consumed < buffer.count {
            // Picked a word that covers the front of the buffer: commit it, keep composing the rest.
            onCommit?(text)
            buffer.removeFirst(consumed)
            while buffer.hasPrefix("'") { buffer.removeFirst() }
            update()
        } else {
            onCommit?(text)
            clearBuffer()
            afterCommit(text)
        }
    }

    public func pickCompound(simplified: String, traditional trad: String) {
        let text = traditional ? trad : simplified
        onCommit?(text)
        clearBuffer()
        afterCommit(text)
    }

    public func pickAlternative(_ a: Alternative) {
        buffer = a.buffer
        update()
    }

    /// Opens the More drawer for a card. Opening it is the friction signal: it is logged, and the first
    /// time a word is opened it is saved to the deck.
    public func detail(for entry: LexiconEntry) -> (detail: EntryDetail, inDeck: Bool)? {
        guard let d = lexicon.detail(entry) else { return nil }
        let row = deck?.recordLookup(d.entry)
        return (d, row?.inDeck ?? false)
    }

    public func setInDeck(_ entry: LexiconEntry, _ inDeck: Bool) { deck?.setInDeck(entry, inDeck) }

    // MARK: - internals

    private func hanziOf(_ e: LexiconEntry) -> String { traditional ? e.traditional : e.simplified }

    private func commitTopOrRaw() {
        if let top = candidates.first, !top.isFallback { pick(top) } else { commit(buffer) }
    }

    /// Commits `text` in place of the whole composing buffer.
    private func commit(_ text: String) {
        onCommit?(text)
        clearBuffer()
        afterCommit(text)
    }

    private func clearBuffer() {
        buffer = ""
        candidates = []
        publishEmpty()
    }

    /// After a number or demonstrative, whisper the measure words; otherwise stay quiet.
    private func afterCommit(_ text: String) {
        if !mode.english, let last = text.last, ClassifierPredictor.triggers(last) {
            showingPredictions = true
            state = State(candidates: ClassifierPredictor.suggestions(), showPinyin: true)
            onState?(state)
        }
    }

    private func setCandidatesOnly(_ list: [LexiconEntry]) {
        state = State(candidates: list)
        onState?(state)
    }

    private func publishEmpty() {
        state = State()
        onState?(state)
    }

    private func rawCard(_ text: String) -> LexiconEntry {
        LexiconEntry(id: -1, simplified: text, traditional: text, pinyinToned: text, pinyinNum: text, tone: 5,
                     glosses: [], isFallback: true)
    }

    private func update() {
        showingPredictions = false
        let text = buffer
        guard !text.isEmpty else { candidates = []; publishEmpty(); return }
        let snap = mode
        var s = State()
        s.composing = true
        s.display = lexicon.display(text, mode: snap)
        s.toneDigits = snap.strictTones && !snap.english
        let found = lexicon.candidates(text, mode: snap)

        // English mode is on but the text isn't English: fall back to pinyin rather than dead-ending.
        if found.isEmpty && snap.english {
            let asPinyin = LookupMode(strictTones: snap.strictTones, english: false)
            let via = lexicon.candidates(text, mode: asPinyin)
            if !via.isEmpty {
                candidates = via
                s.display = lexicon.display(text, mode: asPinyin)
                s.note = "No English match - showing pinyin"
                s.candidates = via
                state = s; onState?(s)
                return
            }
        }

        let ranked = snap.english ? found : rerank(found, typed: text)
        candidates = ranked
        if !ranked.isEmpty {
            s.candidates = ranked
            s.showPinyin = snap.english
            if !snap.english && !snap.strictTones { s.alternatives = alternatives(text, snap) }
        } else if lexicon.isIncompleteOnly(text, mode: snap) {
            // "zh": still typing, nothing to show and nothing wrong
        } else {
            s.note = "No Hanzi match"
            s.candidates = [rawCard(text)]
        }
        state = s
        onState?(s)
    }

    /// Words the learner keeps choosing rise to the top of their own match group (exact, partial, prefix).
    func rerank(_ found: [LexiconEntry], typed: String) -> [LexiconEntry] {
        if favourites.isEmpty || found.count < 2 { return found }
        let letters = typed.filter { $0 >= "a" && $0 <= "z" }
        func groupKey(_ e: LexiconEntry) -> [Bool] {
            [e.pinyinNum.filter { $0 >= "a" && $0 <= "z" } == letters, e.consumed > 0]
        }
        var out: [LexiconEntry] = []
        var i = 0
        while i < found.count {
            var j = i
            let key = groupKey(found[i])
            while j < found.count && groupKey(found[j]) == key { j += 1 }
            let group = Array(found[i..<j])
            // stable sort, most-picked first
            out += group.enumerated().sorted { a, b in
                let fa = favourites[a.element.simplified + "|" + a.element.pinyinNum] ?? 0
                let fb = favourites[b.element.simplified + "|" + b.element.pinyinNum] ?? 0
                return fa != fb ? fa > fb : a.offset < b.offset
            }.map { $0.element }
            i = j
        }
        return out
    }

    /// "xian" could also be xi'an: show the other readings that really are words.
    private func alternatives(_ text: String, _ snap: LookupMode) -> [Alternative] {
        var hits: [Alternative] = []
        for syls in lexicon.segmenter.alternatives(text).prefix(8) {
            let alt = syls.joined(separator: "'")
            // The lookup ignores apostrophes, so pick the first word whose syllables really are these.
            let top = rerank(lexicon.candidates(alt, mode: snap, limit: 40), typed: alt).first { e in
                e.pinyinNum.split(separator: " ").map { $0.filter { c in c >= "a" && c <= "z" } } == syls
            }
            guard let top else { continue }
            hits.append(Alternative(buffer: alt, hanzi: hanziOf(top)))
            if hits.count == 2 { break }
        }
        return hits
    }
}
