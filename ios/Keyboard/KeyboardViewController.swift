import UIKit
import LearnerCore

/// Lets the system play its key-click sound for our taps (honours the user's Keyboard Clicks setting).
private final class RootView: UIView, UIInputViewAudioFeedback {
    var enableInputClicksWhenVisible: Bool { true }
}

/// A toolbar toggle.
private final class Pill: UIButton {
    var on = false { didSet { refresh() } }

    init(_ title: String) {
        super.init(frame: .zero)
        setTitle(title, for: .normal)
        titleLabel?.font = .systemFont(ofSize: 13, weight: .semibold)
        layer.cornerRadius = 8
        contentEdgeInsets = UIEdgeInsets(top: 0, left: 8, bottom: 0, right: 8)
        refresh()
    }

    required init?(coder: NSCoder) { fatalError() }

    private func refresh() {
        backgroundColor = on ? Palette.tone(1) : Palette.cardFooter
        setTitleColor(on ? .white : Palette.textPrimary, for: .normal)
    }
}

final class KeyboardViewController: UIInputViewController, QwertyDelegate {
    private let root = RootView()
    private let pinyinPill = Pill("拼")
    private let tonePill = Pill("Tone")
    private let englishPill = Pill("EN→中")
    private let scriptPill = Pill("简")
    private let deckPill = Pill("Deck")
    private let composeLabel = UILabel()
    private let noteLabel = UILabel()
    private let toneBar = UIStackView()
    private var chips: [UIButton] = []
    private let strip = CandidateStrip()
    private let qwerty = QwertyView()
    private let drawer = DrawerView()
    private let review = ReviewPromptView()
    private let deckList = DeckListView()
    private let practice = PracticeView()
    private let grid = CandidateGridView()
    private let expandButton = UIButton(type: .system)
    private var gridOpen = false

    private let speaker = Speaker()
    private let defaults = UserDefaults.standard
    private var lexicon: Lexicon?
    private var composer: Composer?
    private lazy var deck: DeckStore = {
        let dir = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
        return DeckStore(url: dir.appendingPathComponent("deck.json"))
    }()
    private var rawMode = false
    private var lastState = Composer.State()
    private var alwaysPinyin: Bool { get { defaults.bool(forKey: "alwaysPinyin") } set { defaults.set(newValue, forKey: "alwaysPinyin") } }
    private var heightConstraint: NSLayoutConstraint?

    private let pillsH: CGFloat = 32, composeH: CGFloat = 26, stripH: CGFloat = CardCell.height + 4

    // MARK: - lifecycle

    override func viewDidLoad() {
        super.viewDidLoad()
        root.backgroundColor = Palette.background
        root.translatesAutoresizingMaskIntoConstraints = false
        view.addSubview(root)
        NSLayoutConstraint.activate([
            root.leadingAnchor.constraint(equalTo: view.leadingAnchor), root.trailingAnchor.constraint(equalTo: view.trailingAnchor),
            root.topAnchor.constraint(equalTo: view.topAnchor), root.bottomAnchor.constraint(equalTo: view.bottomAnchor),
        ])

        composeLabel.accessibilityIdentifier = "composing"
        composeLabel.font = .systemFont(ofSize: 17, weight: .semibold)
        composeLabel.textColor = Palette.textPrimary
        noteLabel.accessibilityIdentifier = "note"
        noteLabel.font = .systemFont(ofSize: 12)
        noteLabel.textColor = Palette.warning
        noteLabel.textAlignment = .right
        noteLabel.adjustsFontSizeToFitWidth = true
        noteLabel.minimumScaleFactor = 0.7
        toneBar.axis = .horizontal
        toneBar.spacing = 3
        toneBar.isHidden = true
        let marks = ["ˉ", "ˊ", "ˇ", "ˋ", "˙"]
        for t in 1...5 {
            let b = UIButton(type: .system)
            b.setTitle("\(marks[t - 1])\n\(t)", for: .normal)
            b.titleLabel?.numberOfLines = 2
            b.titleLabel?.textAlignment = .center
            b.titleLabel?.font = .systemFont(ofSize: 11, weight: .bold)
            b.setTitleColor(.white, for: .normal)
            b.backgroundColor = Palette.tone(t)
            b.layer.cornerRadius = 6
            b.tag = t
            b.widthAnchor.constraint(equalToConstant: 28).isActive = true
            b.addTarget(self, action: #selector(toneTapped(_:)), for: .touchUpInside)
            toneBar.addArrangedSubview(b)
        }

        pinyinPill.on = alwaysPinyin
        pinyinPill.addTarget(self, action: #selector(togglePinyin), for: .touchUpInside)
        tonePill.addTarget(self, action: #selector(toggleTone), for: .touchUpInside)
        englishPill.addTarget(self, action: #selector(toggleEnglish), for: .touchUpInside)
        scriptPill.addTarget(self, action: #selector(toggleScript), for: .touchUpInside)
        deckPill.addTarget(self, action: #selector(openDeck), for: .touchUpInside)

        strip.onPick = { [weak self] e in self?.composer?.pick(e) }
        strip.onMore = { [weak self] e in self?.openMore(e) }
        qwerty.delegate = self
        qwerty.globeKey.addTarget(self, action: #selector(handleInputModeList(from:with:)), for: .allTouchEvents)

        drawer.onClose = { [weak self] in self?.drawer.isHidden = true }
        drawer.onSpeak = { [weak self] in self?.speak($0) }
        drawer.onCompound = { [weak self] c in
            self?.drawer.isHidden = true
            self?.composer?.pickCompound(simplified: c.simplified, traditional: c.traditional)
        }
        review.onSpeak = { [weak self] in self?.speak($0) }
        review.onAnswer = { [weak self] w, ok in
            self?.deck.review(w, correct: ok)
            self?.review.isHidden = true
            self?.showReviewIfDue()
        }
        review.onSkip = { [weak self] in
            self?.defaults.set(Date().addingTimeInterval(3600).timeIntervalSince1970, forKey: "reviewSnoozeUntil")
            self?.review.isHidden = true
        }
        deckList.onClose = { [weak self] in self?.deckList.isHidden = true; self?.showReviewIfDue() }
        deckList.onInsert = { [weak self] in self?.textDocumentProxy.insertText($0) }
        deckList.onRemove = { [weak self] in self?.deck.setInDeck($0, false) }
        deckList.onDrill = { [weak self] in self?.startPractice(.flip) }
        deckList.onToneDrill = { [weak self] in self?.startPractice(.tone) }
        deckList.onExport = { [weak self] anki in self?.exportDeck(anki: anki) }
        practice.onClose = { [weak self] in self?.practice.isHidden = true; self?.openDeck() }
        practice.onSpeak = { [weak self] in self?.speak($0) }
        practice.onReview = { [weak self] w, ok in self?.deck.review(w, correct: ok) }
        grid.onPick = { [weak self] e in self?.closeGrid(); self?.composer?.pick(e) }
        grid.onMore = { [weak self] e in self?.closeGrid(); self?.openMore(e) }
        expandButton.setTitle("▼", for: .normal)
        expandButton.titleLabel?.font = .systemFont(ofSize: 14, weight: .bold)
        expandButton.setTitleColor(Palette.textPrimary, for: .normal)
        expandButton.backgroundColor = Palette.cardFooter
        expandButton.layer.cornerRadius = 8
        expandButton.accessibilityIdentifier = "expand"
        expandButton.addTarget(self, action: #selector(toggleGrid), for: .touchUpInside)
        expandButton.isHidden = true
        [drawer, review, deckList, practice, grid].forEach { $0.isHidden = true }

        for v in [pinyinPill, tonePill, englishPill, scriptPill, deckPill, composeLabel, noteLabel, toneBar, strip, qwerty, review, drawer, grid, expandButton, deckList, practice] as [UIView] {
            root.addSubview(v)
        }
        loadDictionary()
    }

    override func viewWillAppear(_ animated: Bool) {
        super.viewWillAppear(animated)
        if heightConstraint == nil {
            let h = view.heightAnchor.constraint(equalToConstant: 342)
            h.priority = UILayoutPriority(999)
            h.isActive = true
            heightConstraint = h
        }
        qwerty.showsGlobe = needsInputModeSwitchKey
        adaptToField()
        showReviewIfDue()
    }

    override func textDidChange(_ textInput: UITextInput?) {
        super.textDidChange(textInput)
        adaptToField()
    }

    private func adaptToField() {
        let p = textDocumentProxy
        let numeric: [UIKeyboardType] = [.numberPad, .phonePad, .decimalPad, .asciiCapableNumberPad, .namePhonePad]
        let rawTypes: [UIKeyboardType] = [.emailAddress, .URL, .twitter]
        let kt = p.keyboardType ?? .default
        let nowRaw = numeric.contains(kt) || rawTypes.contains(kt) || (p.isSecureTextEntry ?? false)
        if nowRaw != rawMode { composer?.reset() }
        rawMode = nowRaw
        qwerty.showSymbols(numeric.contains(kt))
        qwerty.setEnterTitle(enterTitle(p.returnKeyType ?? .default))
        qwerty.resetShift()
    }

    private func enterTitle(_ t: UIReturnKeyType) -> String {
        switch t {
        case .go: return "Go"
        case .search, .google, .yahoo: return "Search"
        case .send: return "Send"
        case .next: return "Next"
        case .done: return "Done"
        case .join: return "Join"
        case .route: return "Route"
        default: return "⏎"
        }
    }

    // MARK: - dictionary

    private func loadDictionary() {
        guard let path = Bundle.main.path(forResource: "learner_dict", ofType: "sqlite") else {
            noteLabel.text = "Dictionary missing: run scripts/build_dict.py, then rebuild"
            return
        }
        noteLabel.text = "Loading dictionary…"
        DispatchQueue.global(qos: .userInitiated).async { [weak self] in
            let lex = try? Lexicon(path: path)
            DispatchQueue.main.async {
                guard let self else { return }
                guard let lex else { self.noteLabel.text = "Could not open the dictionary"; return }
                self.lexicon = lex
                let c = Composer(lexicon: lex, deck: self.deck)
                c.onCommit = { [weak self] in self?.textDocumentProxy.insertText($0) }
                c.onState = { [weak self] in self?.render($0) }
                self.composer = c
                self.noteLabel.text = nil
                self.showReviewIfDue()
            }
        }
    }

    // MARK: - rendering

    private func render(_ st: Composer.State) {
        lastState = st
        composeLabel.text = st.display
        noteLabel.text = st.note
        toneBar.isHidden = !st.toneDigits
        noteLabel.isHidden = st.toneDigits
        strip.submit(st.candidates, traditional: composer?.traditional ?? false, showPinyin: st.showPinyin || alwaysPinyin)
        chips.forEach { $0.removeFromSuperview() }
        chips = st.alternatives.enumerated().map { i, a in
            let b = UIButton(type: .system)
            b.setTitle("\(a.buffer) \(a.hanzi)", for: .normal)
            b.titleLabel?.font = .systemFont(ofSize: 13, weight: .medium)
            b.setTitleColor(Palette.textPrimary, for: .normal)
            b.backgroundColor = Palette.cardFooter
            b.layer.cornerRadius = 8
            b.contentEdgeInsets = UIEdgeInsets(top: 0, left: 8, bottom: 0, right: 8)
            b.tag = i
            b.addTarget(self, action: #selector(chipTapped(_:)), for: .touchUpInside)
            root.addSubview(b)
            return b
        }
        grid.submit(st.candidates, traditional: composer?.traditional ?? false, showPinyin: st.showPinyin || alwaysPinyin)
        expandButton.isHidden = !(st.candidates.count > 5)
        if st.candidates.count <= 5 { closeGrid() }
        if st.composing { drawer.isHidden = true; deckList.isHidden = true; practice.isHidden = true; review.isHidden = true }
        else if st.candidates.isEmpty { showReviewIfDue() }
        else { review.isHidden = true }
        view.setNeedsLayout()
    }

    override func viewDidLayoutSubviews() {
        super.viewDidLayoutSubviews()
        let w = root.bounds.width
        // pills, right-aligned
        var x = w - 6
        for p in [deckPill, scriptPill, englishPill, tonePill, pinyinPill] {
            let pw = max(38, p.intrinsicContentSize.width)
            x -= pw
            p.frame = CGRect(x: x, y: 4, width: pw, height: pillsH - 6)
            x -= 5
        }
        let cy = pillsH
        composeLabel.sizeToFit()
        composeLabel.frame = CGRect(x: 10, y: cy, width: min(composeLabel.frame.width, w * 0.4), height: composeH)
        var cx = composeLabel.frame.maxX + 8
        for b in chips {
            let bw = b.intrinsicContentSize.width
            b.frame = CGRect(x: cx, y: cy + 2, width: bw, height: composeH - 4)
            cx += bw + 6
        }
        let rightX = max(cx, w * 0.45)
        noteLabel.frame = CGRect(x: rightX, y: cy, width: w - rightX - 50, height: composeH)
        let tbw: CGFloat = 5 * 28 + 4 * 3
        toneBar.frame = CGRect(x: w - tbw - 50, y: cy + 1, width: tbw, height: composeH - 2)
        expandButton.frame = CGRect(x: w - 42, y: cy + 1, width: 36, height: composeH - 2)
        let sy = cy + composeH
        strip.frame = CGRect(x: 0, y: sy, width: w, height: stripH)
        review.frame = strip.frame.insetBy(dx: 4, dy: 2)
        let qy = sy + stripH
        qwerty.frame = CGRect(x: 0, y: qy, width: w, height: root.bounds.height - qy)
        drawer.frame = CGRect(x: 0, y: sy, width: w, height: stripH + qwerty.frame.height * 0.5)
        deckList.frame = CGRect(x: 0, y: pillsH, width: w, height: root.bounds.height - pillsH)
        practice.frame = deckList.frame
        grid.frame = CGRect(x: 0, y: sy, width: w, height: root.bounds.height - sy)
    }

    // MARK: - toolbar

    @objc private func togglePinyin() {
        alwaysPinyin.toggle()
        pinyinPill.on = alwaysPinyin
        render(lastState)
    }

    @objc private func toggleTone() {
        guard let c = composer else { return }
        c.setStrictTones(!c.mode.strictTones)
        tonePill.on = c.mode.strictTones
    }

    @objc private func toggleEnglish() {
        guard let c = composer else { return }
        c.setEnglish(!c.mode.english)
        englishPill.on = c.mode.english
        noteLabel.text = c.mode.english ? "Type an English word" : nil
    }

    @objc private func toggleScript() {
        guard let c = composer else { return }
        c.setTraditional(!c.traditional)
        scriptPill.setTitle(c.traditional ? "繁" : "简", for: .normal)
        scriptPill.on = c.traditional
        render(lastState)
    }

    @objc private func openDeck() {
        composer?.reset()
        review.isHidden = true
        drawer.isHidden = true
        deckList.show(deck.deck())
        deckList.isHidden = false
    }

    @objc private func toneTapped(_ b: UIButton) { composer?.toneDigit(b.tag) }
    @objc private func chipTapped(_ b: UIButton) { composer?.pickAlternative(lastState.alternatives[b.tag]) }

    @objc private func toggleGrid() { gridOpen ? closeGrid() : openGrid() }

    private func openGrid() {
        gridOpen = true
        grid.isHidden = false
        expandButton.setTitle("▲", for: .normal)
    }

    private func closeGrid() {
        gridOpen = false
        grid.isHidden = true
        expandButton.setTitle("▼", for: .normal)
    }

    private func startPractice(_ mode: PracticeView.Mode) {
        let words = mode == .flip ? Array(deck.drillQueue().prefix(20)) : ToneDrill.queue(from: deck.all())
        guard !words.isEmpty else { return }
        deckList.isHidden = true
        practice.isHidden = false
        practice.start(mode, words: words)
    }

    /// A keyboard cannot open the share sheet, so the export is typed into the text field: copy it from there.
    private func exportDeck(anki: Bool) {
        let words = deck.deck()
        guard !words.isEmpty else { return }
        textDocumentProxy.insertText(anki ? DeckExport.anki(words) : DeckExport.csv(words))
        deckList.isHidden = true
        noteLabel.text = anki ? "Anki file typed above: copy it into a .txt file" : "CSV typed above: copy it into a .csv file"
    }

    // MARK: - drawer, review, speech

    private func openMore(_ e: LexiconEntry) {
        guard let c = composer, let r = c.detail(for: e) else { return }
        drawer.onDeckToggled = { [weak c] on in c?.setInDeck(r.detail.entry, on) }
        drawer.show(r.detail, traditional: c.traditional, inDeck: r.inDeck)
        drawer.isHidden = false
        review.isHidden = true
    }

    private func showReviewIfDue() {
        guard composer != nil, drawer.isHidden, deckList.isHidden, lastState.composing == false,
              lastState.candidates.isEmpty, !rawMode,
              Date().timeIntervalSince1970 >= defaults.double(forKey: "reviewSnoozeUntil"),
              let due = Schedule.nextDue(deck.deck()) else { review.isHidden = true; return }
        review.show(due)
        review.isHidden = false
    }

    private func speak(_ text: String) {
        speaker.speak(text) { [weak self] in
            self?.noteLabel.text = "No Chinese voice: Settings > Accessibility > Spoken Content > Voices"
        }
    }

    // MARK: - QwertyDelegate

    func qwertyLetter(_ ch: Character, shifted: Bool) {
        UIDevice.current.playInputClick()
        let text = shifted ? String(ch).uppercased() : String(ch)
        if rawMode || composer == nil { textDocumentProxy.insertText(text) }
        else if shifted { composer?.literal(text) }
        else { composer?.letter(ch) }
    }

    func qwertySymbol(_ s: String) {
        UIDevice.current.playInputClick()
        if rawMode || composer == nil { textDocumentProxy.insertText(s) } else { composer?.symbol(s) }
    }

    func qwertyBackspace() {
        UIDevice.current.playInputClick()
        if rawMode || composer == nil || composer!.backspace() { textDocumentProxy.deleteBackward() }
    }

    func qwertySpace() {
        UIDevice.current.playInputClick()
        if rawMode || composer == nil { textDocumentProxy.insertText(" ") } else { composer?.space() }
    }

    func qwertyEnter() {
        UIDevice.current.playInputClick()
        if rawMode || composer == nil || composer?.enter() != true { textDocumentProxy.insertText("\n") }
    }
}
