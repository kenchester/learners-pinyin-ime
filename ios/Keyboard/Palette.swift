import UIKit
import LearnerCore

/// Light/dark colours, matching the Android palette. Tone accents are identical in both modes.
enum Palette {
    static func rgb(_ v: UInt32) -> UIColor {
        UIColor(red: CGFloat((v >> 16) & 0xFF) / 255, green: CGFloat((v >> 8) & 0xFF) / 255,
                blue: CGFloat(v & 0xFF) / 255, alpha: 1)
    }

    static func dynamic(_ light: UInt32, _ dark: UInt32) -> UIColor {
        UIColor { $0.userInterfaceStyle == .dark ? rgb(dark) : rgb(light) }
    }

    static let background = dynamic(0xE5E7EB, 0x111827)
    static let card = dynamic(0xF3F4F6, 0x1F2937)
    static let cardFooter = dynamic(0xE0E3E8, 0x374151)
    static let textPrimary = dynamic(0x111827, 0xF9FAFB)
    static let textSecondary = dynamic(0x4B5563, 0x9CA3AF)
    static let key = dynamic(0xFFFFFF, 0x374151)
    static let keySpecial = dynamic(0xC9CED6, 0x1F2937)
    static let keyPressed = dynamic(0xB6BCC7, 0x4B5563)
    static let warning = dynamic(0xB45309, 0xFBBF24)

    static func tone(_ t: Int) -> UIColor {
        switch t {
        case 1: return rgb(0x2563EB)
        case 2: return rgb(0x16A34A)
        case 3: return rgb(0x9333EA)
        case 4: return rgb(0xDC2626)
        default: return rgb(0x6B7280)
        }
    }

    /// The tone digit of each syllable of "zeng1 jia1" -> [1, 1]; falls back to the entry's primary tone.
    static func tones(of pinyinNum: String, fallback: Int) -> [Int] {
        let t = pinyinNum.split(separator: " ").compactMap { $0.last.flatMap { Int(String($0)) } }.filter { (1...5).contains($0) }
        return t.isEmpty ? [fallback] : t
    }

    /// "zēngjiā" with each syllable in its own tone colour.
    static func tonePinyin(toned: String, num: String, tone: Int, font: UIFont) -> NSAttributedString {
        let tones = tones(of: num, fallback: tone)
        var syllables = toned.split(separator: " ").map(String.init)
        // "cèsuǒ" has no spaces; cut it using the letter counts of "ce4 suo3" (a toned vowel is one letter).
        if syllables.count == 1 {
            let lengths = num.split(separator: " ").map { $0.filter { $0.isLetter }.count }
            if lengths.count > 1 && lengths.reduce(0, +) == toned.count {
                var rest = Substring(toned)
                syllables = lengths.map { n in defer { rest = rest.dropFirst(n) }; return String(rest.prefix(n)) }
            }
        }
        let out = NSMutableAttributedString()
        for (i, s) in syllables.enumerated() {
            let t = i < tones.count ? tones[i] : tone
            out.append(NSAttributedString(string: s, attributes: [.foregroundColor: Palette.tone(t), .font: font]))
        }
        return out
    }
}
