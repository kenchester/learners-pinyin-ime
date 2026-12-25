import UIKit

protocol QwertyDelegate: AnyObject {
    func qwertyLetter(_ ch: Character, shifted: Bool)
    func qwertySymbol(_ s: String)
    func qwertyBackspace()
    func qwertySpace()
    func qwertyEnter()
}

/// The QWERTY letters layer and a Chinese-punctuation/number layer, laid out by hand.
final class QwertyView: UIView {
    enum Layer { case letters, symbols }
    enum Shift { case off, once, caps }

    weak var delegate: QwertyDelegate?
    let globeKey = KeyButton()
    private(set) var layer_: Layer = .letters
    private(set) var shift: Shift = .off
    private var rows: [[KeyButton]] = []
    private var shiftKey: KeyButton?
    private var enterKey: KeyButton?
    private var enterTitle = "⏎"
    private var lastShiftTap = Date.distantPast
    var showsGlobe = true { didSet { rebuild() } }
    private let bubble = UILabel()
    private var bubbleKey: KeyButton?

    private let letterRows = ["qwertyuiop", "asdfghjkl", "zxcvbnm"]
    private let symbolRows = ["1234567890", "，。？！；：、“”", "…（）《》—·"]

    override init(frame: CGRect) {
        super.init(frame: frame)
        rebuild()
    }

    required init?(coder: NSCoder) { fatalError() }

    func setEnterTitle(_ t: String) { enterTitle = t; enterKey?.label.text = t }

    func resetShift() { if shift != .off { shift = .off; applyShift() } }

    func showSymbols(_ on: Bool) { layer_ = on ? .symbols : .letters; rebuild() }

    private func makeKey(_ title: String, weight: CGFloat = 1, special: Bool = false, size: CGFloat = 22,
                         action: @escaping () -> Void) -> KeyButton {
        let k = KeyButton()
        k.label.text = title
        k.label.font = .systemFont(ofSize: size)
        k.special = special
        k.weight = weight
        k.onTap = action
        if title.count == 1 && title.first!.isLetter || (layer_ == .symbols && title.count == 1) {
            k.addTarget(self, action: #selector(previewOn(_:)), for: .touchDown)
            k.addTarget(self, action: #selector(previewOff), for: [.touchUpInside, .touchUpOutside, .touchCancel])
        }
        k.isAccessibilityElement = true
        k.accessibilityLabel = title
        k.accessibilityIdentifier = "key-" + title
        k.accessibilityTraits = .keyboardKey
        return k
    }

    private func rebuild() {
        subviews.forEach { $0.removeFromSuperview() }
        rows = []
        shiftKey = nil
        let chars = layer_ == .letters ? letterRows : symbolRows
        for (ri, line) in chars.enumerated() {
            var row: [KeyButton] = []
            if ri == 2 && layer_ == .letters {
                let s = makeKey("⇧", weight: 1.5, special: true) { [weak self] in self?.tapShift() }
                shiftKey = s; row.append(s)
            }
            for c in line {
                let s = String(c)
                if layer_ == .letters {
                    row.append(makeKey(s) { [weak self] in
                        guard let self else { return }
                        let shifted = self.shift != .off
                        self.delegate?.qwertyLetter(c, shifted: shifted)
                        if self.shift == .once { self.shift = .off; self.applyShift() }
                    })
                } else {
                    row.append(makeKey(s) { [weak self] in self?.delegate?.qwertySymbol(s) })
                }
            }
            if ri == 2 {
                let b = makeKey("⌫", weight: 1.5, special: true) { [weak self] in self?.delegate?.qwertyBackspace() }
                b.repeats = true
                row.append(b)
            }
            rows.append(row)
        }
        var bottom: [KeyButton] = []
        bottom.append(makeKey(layer_ == .letters ? "123" : "ABC", weight: 1.3, special: true, size: 15) { [weak self] in
            guard let self else { return }
            self.showSymbols(self.layer_ == .letters)
        })
        if showsGlobe {
            globeKey.label.text = "🌐"
            globeKey.label.font = .systemFont(ofSize: 20)
            globeKey.special = true
            globeKey.isAccessibilityElement = true
            globeKey.accessibilityLabel = "Next keyboard"
            globeKey.accessibilityIdentifier = "key-globe"
            globeKey.accessibilityTraits = .keyboardKey
            globeKey.weight = 1.1
            bottom.append(globeKey)
        }
        if layer_ == .letters {
            bottom.append(makeKey("'", weight: 0.9, special: true) { [weak self] in self?.delegate?.qwertySymbol("'") })
        }
        bottom.append(makeKey("space", weight: 4, size: 16) { [weak self] in self?.delegate?.qwertySpace() })
        let enter = makeKey(enterTitle, weight: 1.6, special: true, size: 16) { [weak self] in self?.delegate?.qwertyEnter() }
        enterKey = enter
        bottom.append(enter)
        rows.append(bottom)
        for r in rows { for k in r { addSubview(k) } }
        bubble.isHidden = true
        bubble.font = .systemFont(ofSize: 32)
        bubble.textAlignment = .center
        bubble.textColor = Palette.textPrimary
        bubble.backgroundColor = Palette.key
        bubble.layer.cornerRadius = 8
        bubble.clipsToBounds = true
        bubble.isUserInteractionEnabled = false
        addSubview(bubble)
        applyShift()
        setNeedsLayout()
    }

    @objc private func previewOn(_ k: KeyButton) {
        guard let t = k.label.text else { return }
        bubble.text = t
        bubble.frame = CGRect(x: k.frame.midX - k.frame.width * 0.75, y: k.frame.minY - 54, width: k.frame.width * 1.5, height: 56)
        bubble.isHidden = false
        bringSubviewToFront(bubble)
    }

    @objc private func previewOff() { bubble.isHidden = true }

    private func tapShift() {
        let now = Date()
        if now.timeIntervalSince(lastShiftTap) < 0.35 { shift = .caps }
        else { shift = shift == .off ? .once : .off }
        lastShiftTap = now
        applyShift()
    }

    private func applyShift() {
        guard layer_ == .letters else { return }
        shiftKey?.label.text = shift == .caps ? "⇪" : "⇧"
        shiftKey?.special = shift == .off
        for r in rows.prefix(3) {
            for k in r where k.label.text?.count == 1 && k.label.text!.first!.isLetter {
                k.label.text = shift == .off ? k.label.text!.lowercased() : k.label.text!.uppercased()
                k.accessibilityLabel = k.label.text
            }
        }
    }

    override func layoutSubviews() {
        super.layoutSubviews()
        let gap: CGFloat = 5, vgap: CGFloat = 6, inset: CGFloat = 3
        let rowH = (bounds.height - vgap * CGFloat(rows.count - 1) - 4) / CGFloat(max(rows.count, 1))
        for (ri, row) in rows.enumerated() {
            let total = row.reduce(0) { $0 + $1.weight }
            // Short rows (the 9-letter home row) are centred rather than stretched.
            let unit = ri < 3 && layer_ == .letters ? (bounds.width - inset * 2 - gap * 9) / 10
                : (bounds.width - inset * 2 - gap * CGFloat(row.count - 1)) / total
            let used = row.reduce(0) { $0 + $1.weight * unit } + gap * CGFloat(row.count - 1)
            var x = ri < 3 && layer_ == .letters ? (bounds.width - used) / 2 : inset
            let y = 2 + CGFloat(ri) * (rowH + vgap)
            for k in row {
                let w = k.weight * unit
                k.frame = CGRect(x: x, y: y, width: w, height: rowH)
                x += w + gap
            }
        }
    }
}
