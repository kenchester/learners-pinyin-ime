import UIKit
import LearnerCore

private func pill(_ title: String, color: UIColor = Palette.textPrimary, fill: UIColor = Palette.cardFooter) -> UIButton {
    let b = UIButton(type: .system)
    b.setTitle(title, for: .normal)
    b.setTitleColor(color, for: .normal)
    b.titleLabel?.font = .systemFont(ofSize: 13, weight: .medium)
    b.backgroundColor = fill
    b.layer.cornerRadius = 8
    b.contentEdgeInsets = UIEdgeInsets(top: 4, left: 10, bottom: 4, right: 10)
    return b
}

/// The More drawer: pinyin, glosses, HSK level, components, compounds, speaker and deck star.
final class DrawerView: UIView {
    var onClose: (() -> Void)?
    var onSpeak: ((String) -> Void)?
    var onDeckToggled: ((Bool) -> Void)?
    var onCompound: ((Compound) -> Void)?
    private let scroll = UIScrollView()
    private let stack = UIStackView()
    private var inDeck = false
    private let star = pill("☆ Save")
    private var current: EntryDetail?

    override init(frame: CGRect) {
        super.init(frame: frame)
        backgroundColor = Palette.background
        stack.axis = .vertical
        stack.spacing = 6
        scroll.addSubview(stack)
        addSubview(scroll)
        stack.translatesAutoresizingMaskIntoConstraints = false
        NSLayoutConstraint.activate([
            stack.leadingAnchor.constraint(equalTo: scroll.contentLayoutGuide.leadingAnchor, constant: 10),
            stack.trailingAnchor.constraint(equalTo: scroll.contentLayoutGuide.trailingAnchor, constant: -10),
            stack.topAnchor.constraint(equalTo: scroll.contentLayoutGuide.topAnchor, constant: 6),
            stack.bottomAnchor.constraint(equalTo: scroll.contentLayoutGuide.bottomAnchor, constant: -6),
            stack.widthAnchor.constraint(equalTo: scroll.frameLayoutGuide.widthAnchor, constant: -20),
        ])
    }

    required init?(coder: NSCoder) { fatalError() }

    override func layoutSubviews() {
        super.layoutSubviews()
        scroll.frame = bounds
    }

    private func label(_ text: String, size: CGFloat = 14, color: UIColor = Palette.textPrimary, weight: UIFont.Weight = .regular) -> UILabel {
        let l = UILabel()
        l.text = text
        l.font = .systemFont(ofSize: size, weight: weight)
        l.textColor = color
        l.numberOfLines = 0
        return l
    }

    func show(_ d: EntryDetail, traditional: Bool, inDeck: Bool) {
        current = d
        self.inDeck = inDeck
        stack.arrangedSubviews.forEach { $0.removeFromSuperview() }
        let e = d.entry
        let hanzi = traditional ? e.traditional : e.simplified

        let head = UIStackView()
        head.axis = .horizontal
        head.spacing = 8
        head.alignment = .center
        head.addArrangedSubview(label(hanzi, size: 34))
        let py = UILabel()
        py.attributedText = Palette.tonePinyin(toned: e.pinyinToned, num: e.pinyinNum, tone: e.tone, font: .systemFont(ofSize: 18, weight: .semibold))
        head.addArrangedSubview(py)
        head.addArrangedSubview(UIView())
        let speak = pill("🔊")
        speak.addTarget(self, action: #selector(speakTapped), for: .touchUpInside)
        star.addTarget(self, action: #selector(starTapped), for: .touchUpInside)
        let close = pill("✕")
        close.addTarget(self, action: #selector(closeTapped), for: .touchUpInside)
        [speak, star, close].forEach { head.addArrangedSubview($0) }
        refreshStar()
        stack.addArrangedSubview(head)

        stack.addArrangedSubview(label(e.glosses.joined(separator: " · "), size: 15))
        var meta: [String] = []
        if let h = d.hskLevel { meta.append("HSK \(h)") }
        if let r = d.register { meta.append(r) }
        if !meta.isEmpty { stack.addArrangedSubview(label(meta.joined(separator: " · "), size: 12, color: Palette.textSecondary)) }
        if let c = d.components { stack.addArrangedSubview(label(c, size: 12, color: Palette.textSecondary)) }
        // The dictionary's measure-word notes, "(CL:個|个[ge4])", are noise here.
        let full = d.fullDefinition.replacingOccurrences(of: "\\s*\\(CL:[^)]*\\)", with: "", options: .regularExpression)
        if full.count > e.glosses.joined().count + 6 {
            stack.addArrangedSubview(label(full, size: 12, color: Palette.textSecondary))
        }
        if !d.compounds.isEmpty {
            stack.addArrangedSubview(label("Compounds", size: 12, color: Palette.textSecondary, weight: .semibold))
            let chips = UIScrollView()
            chips.showsHorizontalScrollIndicator = false
            let row = UIStackView()
            row.axis = .horizontal
            row.spacing = 6
            for (i, c) in d.compounds.enumerated() {
                let b = pill("\(traditional ? c.traditional : c.simplified)  \(c.gloss)")
                b.tag = i
                b.addTarget(self, action: #selector(compoundTapped(_:)), for: .touchUpInside)
                row.addArrangedSubview(b)
            }
            chips.addSubview(row)
            row.translatesAutoresizingMaskIntoConstraints = false
            NSLayoutConstraint.activate([
                row.leadingAnchor.constraint(equalTo: chips.contentLayoutGuide.leadingAnchor),
                row.trailingAnchor.constraint(equalTo: chips.contentLayoutGuide.trailingAnchor),
                row.topAnchor.constraint(equalTo: chips.contentLayoutGuide.topAnchor),
                row.bottomAnchor.constraint(equalTo: chips.contentLayoutGuide.bottomAnchor),
                row.heightAnchor.constraint(equalTo: chips.frameLayoutGuide.heightAnchor),
                chips.heightAnchor.constraint(equalToConstant: 32),
            ])
            stack.addArrangedSubview(chips)
        }
        scroll.setContentOffset(.zero, animated: false)
    }

    private func refreshStar() { star.setTitle(inDeck ? "★ In deck" : "☆ Save", for: .normal) }

    @objc private func speakTapped() { if let e = current?.entry { onSpeak?(e.simplified) } }
    @objc private func closeTapped() { onClose?() }
    @objc private func starTapped() { inDeck.toggle(); refreshStar(); onDeckToggled?(inDeck) }
    @objc private func compoundTapped(_ b: UIButton) {
        if let c = current?.compounds[b.tag] { onCompound?(c) }
    }
}

/// A due deck word shown in the empty candidate strip: reveal, then Again / Got it.
final class ReviewPromptView: UIView {
    var onAnswer: ((WordProgress, Bool) -> Void)?
    var onSkip: (() -> Void)?
    var onSpeak: ((String) -> Void)?
    private var word: WordProgress?
    private var revealed = false
    private let content = UIStackView()

    override init(frame: CGRect) {
        super.init(frame: frame)
        backgroundColor = Palette.card
        layer.cornerRadius = 8
        content.axis = .vertical
        content.spacing = 4
        content.alignment = .center
        addSubview(content)
        addGestureRecognizer(UITapGestureRecognizer(target: self, action: #selector(reveal)))
    }

    required init?(coder: NSCoder) { fatalError() }

    override func layoutSubviews() {
        super.layoutSubviews()
        content.frame = bounds.insetBy(dx: 8, dy: 6)
    }

    func show(_ w: WordProgress) {
        word = w
        revealed = false
        render()
    }

    @objc private func reveal() {
        guard !revealed else { return }
        revealed = true
        render()
    }

    private func render() {
        guard let w = word else { return }
        content.arrangedSubviews.forEach { $0.removeFromSuperview() }
        let hanzi = UILabel()
        hanzi.text = w.simplified
        hanzi.font = .systemFont(ofSize: 30)
        hanzi.textColor = Palette.textPrimary
        content.addArrangedSubview(hanzi)
        if !revealed {
            let q = UILabel()
            q.text = "Do you remember this word? Tap to check"
            q.font = .systemFont(ofSize: 12)
            q.textColor = Palette.textSecondary
            content.addArrangedSubview(q)
            let skipButton = pill("Skip 1h")
            skipButton.addTarget(self, action: #selector(skip), for: .touchUpInside)
            content.addArrangedSubview(skipButton)
        } else {
            let py = UILabel()
            py.attributedText = Palette.tonePinyin(toned: w.pinyinToned, num: w.pinyinNum, tone: w.tone, font: .systemFont(ofSize: 15, weight: .semibold))
            let gl = UILabel()
            gl.text = w.glosses.joined(separator: " · ")
            gl.font = .systemFont(ofSize: 12)
            gl.textColor = Palette.textSecondary
            content.addArrangedSubview(py)
            content.addArrangedSubview(gl)
            let row = UIStackView()
            row.axis = .horizontal
            row.spacing = 8
            let speakButton = pill("🔊")
            speakButton.addTarget(self, action: #selector(speak), for: .touchUpInside)
            let again = pill("Again", color: .white, fill: Palette.tone(4))
            again.addTarget(self, action: #selector(againTapped), for: .touchUpInside)
            let got = pill("Got it", color: .white, fill: Palette.tone(2))
            got.addTarget(self, action: #selector(gotTapped), for: .touchUpInside)
            [speakButton, again, got].forEach { row.addArrangedSubview($0) }
            content.addArrangedSubview(row)
        }
    }

    @objc private func skip() { onSkip?() }
    @objc private func speak() { if let w = word { onSpeak?(w.simplified) } }
    @objc private func againTapped() { if let w = word { onAnswer?(w, false) } }
    @objc private func gotTapped() { if let w = word { onAnswer?(w, true) } }
}

/// The saved words, most looked-up first. Tap to type one, swipe to remove.
final class DeckListView: UIView, UITableViewDataSource, UITableViewDelegate {
    var onClose: (() -> Void)?
    var onInsert: ((String) -> Void)?
    var onRemove: ((WordProgress) -> Void)?
    var onDrill: (() -> Void)?
    var onToneDrill: (() -> Void)?
    var onExport: ((Bool) -> Void)?  // true = Anki, false = CSV
    private let stats = UILabel()
    private let actions = UIStackView()
    private let header = UILabel()
    private let table = UITableView()
    private let done = pill("Done")
    private var rows: [WordProgress] = []

    override init(frame: CGRect) {
        super.init(frame: frame)
        backgroundColor = Palette.background
        header.font = .systemFont(ofSize: 15, weight: .semibold)
        header.textColor = Palette.textPrimary
        table.dataSource = self
        table.delegate = self
        table.backgroundColor = .clear
        table.rowHeight = 44
        table.register(UITableViewCell.self, forCellReuseIdentifier: "row")
        done.addTarget(self, action: #selector(closeTapped), for: .touchUpInside)
        stats.font = .systemFont(ofSize: 12)
        stats.textColor = Palette.textSecondary
        actions.axis = .horizontal
        actions.spacing = 6
        actions.distribution = .fillEqually
        for (title, id, sel) in [("Drill", "deck-drill", #selector(drillTapped)), ("Tones", "deck-tones", #selector(tonesTapped)),
                                 ("CSV", "deck-csv", #selector(csvTapped)), ("Anki", "deck-anki", #selector(ankiTapped))] {
            let b = pill(title)
            b.accessibilityIdentifier = id
            b.addTarget(self, action: sel, for: .touchUpInside)
            actions.addArrangedSubview(b)
        }
        [header, stats, actions, table, done].forEach { addSubview($0) }
    }

    required init?(coder: NSCoder) { fatalError() }

    override func layoutSubviews() {
        super.layoutSubviews()
        header.frame = CGRect(x: 12, y: 6, width: bounds.width - 100, height: 28)
        done.frame = CGRect(x: bounds.width - 76, y: 6, width: 66, height: 28)
        stats.frame = CGRect(x: 12, y: 36, width: bounds.width - 24, height: 16)
        actions.frame = CGRect(x: 10, y: 56, width: bounds.width - 20, height: 30)
        table.frame = CGRect(x: 0, y: 92, width: bounds.width, height: bounds.height - 92)
    }

    func show(_ words: [WordProgress]) {
        rows = words
        stats.text = ToneStats.summary(words)
        actions.isHidden = words.isEmpty
        header.text = words.isEmpty ? "Deck is empty. Tap More on a word to save it." : "Deck · \(words.count) \(words.count == 1 ? "word" : "words")"
        table.reloadData()
    }

    func tableView(_ t: UITableView, numberOfRowsInSection s: Int) -> Int { rows.count }

    func tableView(_ t: UITableView, cellForRowAt ip: IndexPath) -> UITableViewCell {
        let c = t.dequeueReusableCell(withIdentifier: "row", for: ip)
        let w = rows[ip.row]
        let text = NSMutableAttributedString(string: w.simplified + "  ", attributes: [.font: UIFont.systemFont(ofSize: 20), .foregroundColor: Palette.textPrimary])
        text.append(Palette.tonePinyin(toned: w.pinyinToned, num: w.pinyinNum, tone: w.tone, font: .systemFont(ofSize: 14, weight: .semibold)))
        text.append(NSAttributedString(string: "  " + (w.glosses.first ?? "") + "  ×\(w.lookupCount)",
                                       attributes: [.font: UIFont.systemFont(ofSize: 12), .foregroundColor: Palette.textSecondary]))
        c.textLabel?.attributedText = text
        c.backgroundColor = .clear
        return c
    }

    func tableView(_ t: UITableView, didSelectRowAt ip: IndexPath) {
        t.deselectRow(at: ip, animated: true)
        onInsert?(rows[ip.row].simplified)
    }

    func tableView(_ t: UITableView, trailingSwipeActionsConfigurationForRowAt ip: IndexPath) -> UISwipeActionsConfiguration? {
        let w = rows[ip.row]
        let a = UIContextualAction(style: .destructive, title: "Remove") { [weak self] _, _, done in
            self?.onRemove?(w)
            self?.rows.remove(at: ip.row)
            t.deleteRows(at: [ip], with: .automatic)
            done(true)
        }
        return UISwipeActionsConfiguration(actions: [a])
    }

    @objc private func closeTapped() { onClose?() }
    @objc private func drillTapped() { onDrill?() }
    @objc private func tonesTapped() { onToneDrill?() }
    @objc private func csvTapped() { onExport?(false) }
    @objc private func ankiTapped() { onExport?(true) }
}
