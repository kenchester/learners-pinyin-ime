import AVFoundation

/// Mandarin text-to-speech. Reports when the phone has no Chinese voice installed.
final class Speaker {
    private let synth = AVSpeechSynthesizer()

    func speak(_ text: String, onUnavailable: () -> Void) {
        guard let voice = AVSpeechSynthesisVoice(language: "zh-CN") else { onUnavailable(); return }
        let u = AVSpeechUtterance(string: text)
        u.voice = voice
        u.rate = AVSpeechUtteranceDefaultSpeechRate * 0.85
        synth.stopSpeaking(at: .immediate)
        synth.speak(u)
    }
}
