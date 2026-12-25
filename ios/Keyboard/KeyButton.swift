import UIKit

/// A key. A UIControl so the globe key can hand its touches to `handleInputModeList(from:with:)`.
final class KeyButton: UIControl {
    let label = UILabel()
    var onTap: (() -> Void)?
    /// Fires on touch-down and repeats while held (backspace).
    var repeats = false
    var special = false { didSet { refresh() } }
    var weight: CGFloat = 1
    private var timer: Timer?

    override init(frame: CGRect) {
        super.init(frame: frame)
        layer.cornerRadius = 6
        layer.shadowColor = UIColor.black.cgColor
        layer.shadowOpacity = 0.25
        layer.shadowRadius = 0
        layer.shadowOffset = CGSize(width: 0, height: 1)
        label.textAlignment = .center
        label.textColor = Palette.textPrimary
        label.isUserInteractionEnabled = false
        label.adjustsFontSizeToFitWidth = true
        label.minimumScaleFactor = 0.6
        addSubview(label)
        addTarget(self, action: #selector(down), for: .touchDown)
        addTarget(self, action: #selector(up), for: .touchUpInside)
        addTarget(self, action: #selector(cancel), for: [.touchUpOutside, .touchCancel])
        refresh()
    }

    required init?(coder: NSCoder) { fatalError() }

    override func layoutSubviews() {
        super.layoutSubviews()
        label.frame = bounds.insetBy(dx: 2, dy: 0)
    }

    override var isHighlighted: Bool { didSet { refresh() } }

    private func refresh() {
        backgroundColor = isHighlighted ? Palette.keyPressed : (special ? Palette.keySpecial : Palette.key)
    }

    @objc private func down() {
        guard repeats else { return }
        onTap?()
        timer?.invalidate()
        timer = Timer.scheduledTimer(withTimeInterval: 0.4, repeats: false) { [weak self] _ in
            self?.timer = Timer.scheduledTimer(withTimeInterval: 0.06, repeats: true) { _ in self?.onTap?() }
        }
    }

    @objc private func up() {
        timer?.invalidate(); timer = nil
        if !repeats { onTap?() }
    }

    @objc private func cancel() { timer?.invalidate(); timer = nil }
}
