import SwiftUI

@main
struct LearnersPinyinApp: App {
    var body: some Scene { WindowGroup { SetupView() } }
}

struct SetupView: View {
    @State private var text = ""

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                Text("Learner's Pinyin").font(.largeTitle.bold())
                Text("A pinyin keyboard for people learning Mandarin: every word shows its tones and meaning as you type.")
                Text("Turn it on").font(.title3.bold()).padding(.top, 6)
                VStack(alignment: .leading, spacing: 6) {
                    Text("1. Open Settings > General > Keyboard > Keyboards.")
                    Text("2. Tap Add New Keyboard and choose Learner's Pinyin.")
                    Text("3. In any text field, hold the globe key and pick Learner's Pinyin.")
                }
                Button("Open Settings") {
                    if let url = URL(string: UIApplication.openSettingsURLString) { UIApplication.shared.open(url) }
                }
                .buttonStyle(.borderedProminent)
                Text("Try it").font(.title3.bold()).padding(.top, 6)
                TextField("Type pinyin here, for example tianqi", text: $text)
                    .textFieldStyle(.roundedBorder)
                Text("Your saved words stay inside the keyboard on this phone. It needs no network and no Full Access.")
                    .font(.footnote).foregroundColor(.secondary)
            }
            .padding()
        }
    }
}
