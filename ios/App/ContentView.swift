import SwiftUI

/// Setup guide and a place to try the keyboard. The keyboard itself lives in the VaakBoardKeyboard extension.
struct ContentView: View {
    @State private var draft = ""

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 18) {
                Text("VaakBoard").font(.system(size: 34, weight: .bold))
                Text("वाक् → विचार → लेखन").font(.title3).foregroundColor(.secondary)
                Text("A keyboard for writing Hindi and Sanskrit naturally. Type namaste mera naam abhishek hai and get नमस्ते मेरा नाम अभिषेक है. Everything stays on your device — the keyboard has no network access.")

                GroupBox(label: Label("1  Add the keyboard", systemImage: "keyboard")) {
                    VStack(alignment: .leading, spacing: 8) {
                        Text("Settings → General → Keyboard → Keyboards → Add New Keyboard… → VaakBoard.")
                        Text("Full Access is not needed. (It only enables the light haptic tap.)").font(.footnote).foregroundColor(.secondary)
                        Button("Open Settings") {
                            if let url = URL(string: UIApplication.openSettingsURLString) { UIApplication.shared.open(url) }
                        }.buttonStyle(.borderedProminent)
                    }.frame(maxWidth: .infinity, alignment: .leading)
                }

                GroupBox(label: Label("2  Switch to it", systemImage: "globe")) {
                    Text("In any text field, touch and hold the 🌐 key and choose VaakBoard. On the keyboard, the 🌐 key switches back.")
                        .frame(maxWidth: .infinity, alignment: .leading)
                }

                GroupBox(label: Label("3  Try it", systemImage: "pencil")) {
                    VStack(alignment: .leading, spacing: 8) {
                        TextEditor(text: $draft).frame(minHeight: 120)
                            .overlay(RoundedRectangle(cornerRadius: 8).stroke(Color.secondary.opacity(0.4)))
                        Text("• namaste mera naam abhishek hai\n• Hold a letter for ā ī ū ṛ ś ṣ ṃ ḥ\n• Slide on the space bar to move the cursor\n• The language key switches Hindi · Sanskrit · English · IAST · Devanagari\n• ⌄ at the right of the suggestion bar shows every suggestion")
                            .font(.footnote).foregroundColor(.secondary)
                    }
                }

                GroupBox(label: Label("What is different on iPad / iOS", systemImage: "info.circle")) {
                    Text("iOS keyboards cannot use the microphone — use the system dictation key. Clipboard history is not available to keyboards without Full Access, so it is not built into this version. Your word history is kept inside the keyboard on this device only.")
                        .font(.footnote).frame(maxWidth: .infinity, alignment: .leading)
                }
            }.padding()
        }
    }
}
