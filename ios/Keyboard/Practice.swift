import UIKit
import LearnerCore

private func chip(_ title: String, color: UIColor = Palette.textPrimary, fill: UIColor = Palette.cardFooter, size: CGFloat = 14) -> UIButton {
    let b = UIButton(type: .system)
    b.setTitle(title, for: .normal)
    b.setTitleColor(color, for: .normal)
    b.titleLabel?.font = .systemFont(ofSize: size, weight: .semibold)
    b.backgroundColor = fill
    b.layer.cornerRadius = 8
    b.contentEdgeInsets = UIEdgeInsets(top: 6, left: 14, bottom: 6, right: 14)
    return b
}

/// The two drills from the Android app: a flip-card drill (updates the Leitner boxes) and a tone drill.
final class PracticeView: UIView {
    enum Mode { case flip, tone }

    var onClose: (() -> Void)?
    var onSpeak: ((String) -> Void)?
    var onReview: ((WordProgress, Bool) -> Void)?

    private var mode = Mode.flip
    private var queue: [WordProgress] = []
    private var index = 0
    private var correct = 0
    private var revealed = false
    private var guess: [Int] = []
    private var answered = false

    private let progress = UILabel()
    private let content = UIStackView()
    private let toneRow = UIStackView()

    override init(frame: CGRect) {
        super.init(frame: frame)
        backgroundColor = Palette.background
        progress.font = .systemFont(ofSize: 13)
        progress.textColor = Palette.textSecondary
        content.axis = .vertical
        content.alignment = .center
        content.spacing = 4
        toneRow.axis = .horizontal
        toneRow.spacing = 6
        toneRow.distribution = .fillEqually
        let marks = ["ˉ", "ˊ", "ˇ", "ˋ", "˙"]
        for t in 1...5 {
            let b = UIButton(type: .system)
            b.setTitle("\(marks[t - 1])\n\(t)", for: .normal)
            b.titleLabel?.numberOfLines = 2
            b.titleLabel?.textAlignment = .center
            b.titleLabel?.font = .systemFont(ofSize: 16, weight: .bold)
            b.setTitleColor(.white, for: .normal)
            b.backgroundColor = Palette.tone(t)
            b.layer.cornerRadius = 10
            b.tag = t
            b.accessibilityIdentifier = "tone-\(t)"
            b.heightAnchor.constraint(equalToConstant: 46).isActive = true
            b.addTarget(self, action: #selector(toneTapped(_:)), for: .touchUpInside)
            toneRow.addArrangedSubview(b)
        }
        let done = chip("✕ Done", size: 13)
        done.accessibilityIdentifier = "practice-done"
        done.addTarget(self, action: #selector(closeTapped), for: .touchUpInside)
        done.frame = .zero
        for v in [progress, content, done] as [UIView] { addSubview(v) }
        doneButton = done
    }

    private var doneButton: UIButton!

    required init?(coder: NSCoder) { fatalError() }

    override func layoutSubviews() {
        super.layoutSubviews()
        progress.frame = CGRect(x: 12, y: 8, width: 120, height: 24)
        doneButton.sizeToFit()
        doneButton.frame = CGRect(x: bounds.width - doneButton.bounds.width - 8, y: 6, width: doneButton.bounds.width, height: 28)
        content.frame = CGRect(x: 8, y: 38, width: bounds.width - 16, height: bounds.height - 44)
    }

    func start(_ mode: Mode, words: [WordProgress]) {
        self.mode = mode
        queue = words
        index = 0
        correct = 0
        showCard()
    }

    private func label(_ text: String, size: CGFloat, color: UIColor = Palette.textPrimary, weight: UIFont.Weight = .regular, id: String? = nil) -> UILabel {
        let l = UILabel()
        l.text = text
        l.font = .systemFont(ofSize: size, weight: weight)
        l.textColor = color
        l.textAlignment = .center
        l.numberOfLines = 0
        l.accessibilityIdentifier = id
        return l
    }

    private func showCard() {
        revealed = false
        answered = false
        guess = []
        render()
    }

    private func render() {
        content.arrangedSubviews.forEach { $0.removeFromSuperview() }
        guard index < queue.count else { renderSummary(); return }
        let w = queue[index]
        progress.text = "\(index + 1) / \(queue.count)"
        let top = UIStackView()
        top.axis = .horizontal
        top.spacing = 10
        top.alignment = .center
        top.addArrangedSubview(label(w.simplified, size: 52, id: "practice-hanzi"))
        let speak = chip("🔊", size: 16)
        speak.addTarget(self, action: #selector(speakTapped), for: .touchUpInside)
        top.addArrangedSubview(speak)
        content.addArrangedSubview(top)
        switch mode {
        case .flip: renderFlip(w)
        case .tone: renderTone(w)
        }
    }

    private func renderFlip(_ w: WordProgress) {
        if !revealed {
            content.addArrangedSubview(label("Do you remember this word?", size: 14, color: Palette.textSecondary))
            let show = chip("Show answer")
            show.accessibilityIdentifier = "practice-reveal"
            show.addTarget(self, action: #selector(reveal), for: .touchUpInside)
            content.addArrangedSubview(show)
        } else {
            let py = UILabel()
            py.attributedText = Palette.tonePinyin(toned: w.pinyinToned, num: w.pinyinNum, tone: w.tone, font: .systemFont(ofSize: 20, weight: .semibold))
            content.addArrangedSubview(py)
            content.addArrangedSubview(label(w.glosses.joined(separator: " · "), size: 14, color: Palette.textSecondary))
            let row = UIStackView()
            row.axis = .horizontal
            row.spacing = 12
            let again = chip("Again", color: .white, fill: Palette.tone(4))
            again.accessibilityIdentifier = "practice-again"
            again.addTarget(self, action: #selector(againTapped), for: .touchUpInside)
            let got = chip("Got it", color: .white, fill: Palette.tone(2))
            got.accessibilityIdentifier = "practice-got"
            got.addTarget(self, action: #selector(gotTapped), for: .touchUpInside)
            row.addArrangedSubview(again)
            row.addArrangedSubview(got)
            content.addArrangedSubview(row)
        }
    }

    private func renderTone(_ w: WordProgress) {
        content.addArrangedSubview(label("What are the tones?", size: 14, color: Palette.textSecondary))
        let n = ToneDrill.tones(w).count
        let slots = NSMutableAttributedString()
        for i in 0..<n {
            if i > 0 { slots.append(NSAttributedString(string: "   ")) }
            let t = i < guess.count ? guess[i] : nil
            slots.append(NSAttributedString(string: t.map(String.init) ?? "_", attributes: [
                .font: UIFont.systemFont(ofSize: 28, weight: .bold),
                .foregroundColor: t.map { Palette.tone($0) } ?? Palette.textSecondary,
            ]))
        }
        let sl = UILabel()
        sl.attributedText = slots
        sl.accessibilityIdentifier = "practice-slots"
        content.addArrangedSubview(sl)
        if answered {
            let ok = ToneDrill.isCorrect(guess, for: w)
            let py = NSMutableAttributedString(string: ok ? "✓ " : "✗ ", attributes: [
                .font: UIFont.systemFont(ofSize: 20, weight: .bold), .foregroundColor: Palette.tone(ok ? 2 : 4)])
            py.append(Palette.tonePinyin(toned: w.pinyinToned, num: w.pinyinNum, tone: w.tone, font: .systemFont(ofSize: 20, weight: .semibold)))
            let rl = UILabel()
            rl.attributedText = py
            rl.accessibilityIdentifier = ok ? "practice-right" : "practice-wrong"
            content.addArrangedSubview(rl)
            content.addArrangedSubview(label(w.glosses.joined(separator: " · "), size: 14, color: Palette.textSecondary))
            let next = chip("Next", color: .white, fill: Palette.tone(1))
            next.accessibilityIdentifier = "practice-next"
            next.addTarget(self, action: #selector(nextTapped), for: .touchUpInside)
            content.addArrangedSubview(next)
        } else {
            content.addArrangedSubview(toneRow)
            toneRow.widthAnchor.constraint(equalTo: content.widthAnchor).isActive = true
        }
    }

    private func renderSummary() {
        progress.text = ""
        content.addArrangedSubview(label(mode == .tone ? "\(correct) of \(queue.count) right" : "Reviewed \(queue.count) words", size: 22, weight: .semibold, id: "practice-summary"))
        if mode == .flip { content.addArrangedSubview(label("\(correct) remembered", size: 14, color: Palette.textSecondary)) }
        let done = chip("Done", color: .white, fill: Palette.tone(1))
        done.addTarget(self, action: #selector(closeTapped), for: .touchUpInside)
        content.addArrangedSubview(done)
    }

    @objc private func speakTapped() { if index < queue.count { onSpeak?(queue[index].simplified) } }
    @objc private func closeTapped() { onClose?() }
    @objc private func reveal() { revealed = true; render() }
    @objc private func againTapped() { onReview?(queue[index], false); advance() }
    @objc private func gotTapped() { correct += 1; onReview?(queue[index], true); advance() }
    @objc private func nextTapped() { advance() }

    @objc private func toneTapped(_ b: UIButton) {
        guard !answered, index < queue.count else { return }
        guess.append(b.tag)
        if guess.count == ToneDrill.tones(queue[index]).count {
            answered = true
            if ToneDrill.isCorrect(guess, for: queue[index]) { correct += 1 }
        }
        render()
    }

    private func advance() { index += 1; showCard() }
}

/// The expanded candidate list: every card in a grid, like the Android ▼ button.
final class CandidateGridView: UIView, UICollectionViewDataSource, UICollectionViewDelegateFlowLayout {
    var onPick: ((LexiconEntry) -> Void)?
    var onMore: ((LexiconEntry) -> Void)?
    private let collection: UICollectionView
    private var items: [LexiconEntry] = []
    private var traditional = false
    private var showPinyin = false

    override init(frame: CGRect) {
        let layout = UICollectionViewFlowLayout()
        layout.minimumInteritemSpacing = 4
        layout.minimumLineSpacing = 4
        layout.sectionInset = UIEdgeInsets(top: 4, left: 6, bottom: 4, right: 6)
        collection = UICollectionView(frame: .zero, collectionViewLayout: layout)
        super.init(frame: frame)
        backgroundColor = Palette.background
        collection.backgroundColor = .clear
        collection.dataSource = self
        collection.delegate = self
        collection.register(CardCell.self, forCellWithReuseIdentifier: "card")
        addSubview(collection)
    }

    required init?(coder: NSCoder) { fatalError() }

    override func layoutSubviews() {
        super.layoutSubviews()
        collection.frame = bounds
    }

    func submit(_ list: [LexiconEntry], traditional: Bool, showPinyin: Bool) {
        items = list
        self.traditional = traditional
        self.showPinyin = showPinyin
        collection.reloadData()
    }

    func collectionView(_ cv: UICollectionView, numberOfItemsInSection s: Int) -> Int { items.count }

    func collectionView(_ cv: UICollectionView, cellForItemAt ip: IndexPath) -> UICollectionViewCell {
        let cell = cv.dequeueReusableCell(withReuseIdentifier: "card", for: ip) as! CardCell
        let e = items[ip.item]
        cell.bind(e, traditional: traditional, showPinyin: showPinyin)
        cell.onPick = { [weak self] in self?.onPick?(e) }
        cell.onMore = { [weak self] in self?.onMore?(e) }
        return cell
    }

    func collectionView(_ cv: UICollectionView, layout: UICollectionViewLayout, sizeForItemAt ip: IndexPath) -> CGSize {
        CGSize(width: floor((bounds.width - 12 - 16) / 5), height: CardCell.height)
    }
}
