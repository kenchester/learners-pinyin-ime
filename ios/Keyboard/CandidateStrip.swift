import UIKit
import LearnerCore

/// A vertical gloss card: tone accent + one badge per syllable, hanzi, up to 3 stacked glosses, "More" footer.
final class CardCell: UICollectionViewCell {
    static let height: CGFloat = 106
    private let accent = UIView()
    private let badges = UIStackView()
    private let hanzi = UILabel()
    private let glosses = [UILabel(), UILabel(), UILabel()]
    private let more = UILabel()
    var onPick: (() -> Void)?
    var onMore: (() -> Void)?
    private var isFallback = false

    override init(frame: CGRect) {
        super.init(frame: frame)
        contentView.backgroundColor = Palette.card
        contentView.layer.cornerRadius = 8
        contentView.clipsToBounds = true
        badges.axis = .horizontal
        badges.spacing = 2
        hanzi.font = .systemFont(ofSize: 23)
        hanzi.textColor = Palette.textPrimary
        hanzi.textAlignment = .center
        for g in glosses {
            g.font = .systemFont(ofSize: 10.5)
            g.textAlignment = .center
            g.lineBreakMode = .byTruncatingTail
        }
        more.text = "More"
        more.font = .systemFont(ofSize: 9.5)
        more.textColor = Palette.textSecondary
        more.textAlignment = .center
        more.backgroundColor = Palette.cardFooter
        for v in [accent, badges, hanzi, more] + glosses { contentView.addSubview(v) }
        contentView.addGestureRecognizer(UITapGestureRecognizer(target: self, action: #selector(tapped(_:))))
        contentView.addGestureRecognizer(UILongPressGestureRecognizer(target: self, action: #selector(held(_:))))
    }

    required init?(coder: NSCoder) { fatalError() }

    /// Bottom half of a card opens More (a big target); the top half picks the word.
    @objc private func tapped(_ g: UITapGestureRecognizer) {
        if !isFallback && g.location(in: contentView).y > contentView.bounds.height / 2 { onMore?() } else { onPick?() }
    }

    @objc private func moreAction() -> Bool { onMore?(); return true }

    @objc private func held(_ g: UILongPressGestureRecognizer) {
        if g.state == .began && !isFallback { onMore?() }
    }

    static func width(for e: LexiconEntry, traditional: Bool, showPinyin: Bool) -> CGFloat {
        let h = (traditional ? e.traditional : e.simplified) as NSString
        var w = h.size(withAttributes: [.font: UIFont.systemFont(ofSize: 23)]).width + 16
        let lines = showPinyin && !e.isFallback ? [e.pinyinToned] + e.glosses.prefix(2) : e.glosses
        for l in lines {
            w = max(w, min(66, (l as NSString).size(withAttributes: [.font: UIFont.systemFont(ofSize: 10.5)]).width) + 8)
        }
        let badgeW = CGFloat(min(4, e.pinyinNum.split(separator: " ").count)) * 14 + 6
        return max(54, ceil(max(w, badgeW)))
    }

    func bind(_ e: LexiconEntry, traditional: Bool, showPinyin: Bool) {
        isFallback = e.isFallback
        let color = e.isFallback ? Palette.tone(0) : Palette.tone(e.tone)
        accent.backgroundColor = color
        badges.arrangedSubviews.forEach { $0.removeFromSuperview() }
        if !e.isFallback {
            for t in Palette.tones(of: e.pinyinNum, fallback: e.tone).prefix(4) {
                let b = UILabel()
                b.text = "\(t)"
                b.font = .boldSystemFont(ofSize: 8)
                b.textColor = .white
                b.textAlignment = .center
                b.backgroundColor = Palette.tone(t)
                b.layer.cornerRadius = 6
                b.clipsToBounds = true
                b.widthAnchor.constraint(equalToConstant: 12).isActive = true
                b.heightAnchor.constraint(equalToConstant: 12).isActive = true
                badges.addArrangedSubview(b)
            }
        }
        hanzi.text = traditional ? e.traditional : e.simplified
        // English/classifier cards trade the last gloss for tone-coloured pinyin (zēngjiā).
        let lines = showPinyin && !e.isFallback ? [e.pinyinToned] + e.glosses.prefix(2) : e.glosses
        for (i, g) in glosses.enumerated() {
            g.text = i < lines.count ? lines[i] : ""
            g.textColor = showPinyin && i == 0 && !e.isFallback ? color : Palette.textSecondary
        }
        more.isHidden = e.isFallback
        isAccessibilityElement = true
        accessibilityIdentifier = "card-" + hanzi.text!
        accessibilityLabel = hanzi.text! + ", " + e.glosses.joined(separator: ", ")
        accessibilityHint = "Double tap to type. Open More with the actions menu."
        accessibilityCustomActions = e.isFallback ? [] : [UIAccessibilityCustomAction(name: "More", target: self, selector: #selector(moreAction))]
        setNeedsLayout()
    }

    override func layoutSubviews() {
        super.layoutSubviews()
        let w = contentView.bounds.width, h = contentView.bounds.height
        accent.frame = CGRect(x: 0, y: 0, width: w, height: 3)
        let bw = badges.systemLayoutSizeFitting(UIView.layoutFittingCompressedSize).width
        badges.frame = CGRect(x: w - bw - 3, y: 4, width: bw, height: 12)
        hanzi.frame = CGRect(x: 0, y: 16, width: w, height: 30)
        for (i, g) in glosses.enumerated() { g.frame = CGRect(x: 2, y: 46 + CGFloat(i) * 13, width: w - 4, height: 13) }
        more.frame = CGRect(x: 0, y: h - 18, width: w, height: 18)
    }
}

/// The horizontally scrolling row of cards.
final class CandidateStrip: UIView, UICollectionViewDataSource, UICollectionViewDelegateFlowLayout {
    private let collection: UICollectionView
    private var items: [LexiconEntry] = []
    private var traditional = false
    private var showPinyin = false
    var onPick: ((LexiconEntry) -> Void)?
    var onMore: ((LexiconEntry) -> Void)?

    override init(frame: CGRect) {
        let layout = UICollectionViewFlowLayout()
        layout.scrollDirection = .horizontal
        layout.minimumLineSpacing = 4
        layout.sectionInset = UIEdgeInsets(top: 0, left: 4, bottom: 0, right: 4)
        collection = UICollectionView(frame: .zero, collectionViewLayout: layout)
        super.init(frame: frame)
        collection.backgroundColor = .clear
        collection.showsHorizontalScrollIndicator = false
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
        collection.setContentOffset(.zero, animated: false)
    }

    func collectionView(_ cv: UICollectionView, numberOfItemsInSection section: Int) -> Int { items.count }

    func collectionView(_ cv: UICollectionView, cellForItemAt ip: IndexPath) -> UICollectionViewCell {
        let cell = cv.dequeueReusableCell(withReuseIdentifier: "card", for: ip) as! CardCell
        let e = items[ip.item]
        cell.bind(e, traditional: traditional, showPinyin: showPinyin)
        cell.onPick = { [weak self] in self?.onPick?(e) }
        cell.onMore = { [weak self] in self?.onMore?(e) }
        return cell
    }

    func collectionView(_ cv: UICollectionView, layout: UICollectionViewLayout, sizeForItemAt ip: IndexPath) -> CGSize {
        CGSize(width: CardCell.width(for: items[ip.item], traditional: traditional, showPinyin: showPinyin),
               height: CardCell.height)
    }
}
