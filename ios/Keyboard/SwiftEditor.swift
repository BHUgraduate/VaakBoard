import UIKit
import VaakCore

/// The text field as seen by the engine, over `UITextDocumentProxy`.
///
/// iOS gives keyboard extensions no marked-text (composing) API, so the engine runs in compatibility mode: the word being
/// typed is rewritten with delete+insert. `deleteBefore` therefore has to remove an exact number of UTF-16 units even
/// though `deleteBackward()` removes one *character*; it measures what each call actually removed and puts back any surplus.
final class SwiftEditor: NSObject, EditorGateway {
    private let proxy: () -> UITextDocumentProxy?

    init(proxy: @escaping () -> UITextDocumentProxy?) { self.proxy = proxy }

    func textBefore(n: Int32) -> String {
        let s = proxy()?.documentContextBeforeInput ?? ""
        let units = Array(s.utf16)
        return String(decoding: units.suffix(Int(n)), as: UTF16.self)
    }

    func textAfter(n: Int32) -> String {
        let s = proxy()?.documentContextAfterInput ?? ""
        let units = Array(s.utf16)
        return String(decoding: units.prefix(Int(n)), as: UTF16.self)
    }

    func selectedText() -> String? {
        guard let s = proxy()?.selectedText, !s.isEmpty else { return nil }
        return s
    }

    // Composing is emulated by CompatEditor on top of insert/delete, so these are only reached as plain insertions.
    func setComposing(text: String) { if !text.isEmpty { proxy()?.insertText(text) } }
    func commit(text: String) { proxy()?.insertText(text) }
    func finishComposing() {}

    func deleteBefore(n: Int32) {
        guard let p = proxy() else { return }
        var remaining = Int(n)
        var guardCount = 0
        while remaining > 0 && guardCount < 400 {
            guardCount += 1
            let before = p.documentContextBeforeInput ?? ""
            let beforeUnits = Array(before.utf16)
            p.deleteBackward()
            let after = p.documentContextBeforeInput ?? ""
            let removed = beforeUnits.count - after.utf16.count
            if removed <= 0 { remaining -= 1; continue }           // context not refreshed yet: assume one unit went
            if removed > remaining {                                // deleteBackward took a whole cluster: restore the surplus
                let removedUnits = Array(beforeUnits.suffix(removed))
                let surplus = String(decoding: removedUnits.prefix(removed - remaining), as: UTF16.self)
                p.insertText(surplus)
                remaining = 0
            } else {
                remaining -= removed
            }
        }
    }

    func deleteSelection() { proxy()?.deleteBackward() }
    func moveCursor(delta: Int32) { proxy()?.adjustTextPosition(byCharacterOffset: Int(delta)) }
    func selectRange(start: Int32, end: Int32) {}                  // not available to keyboard extensions
    func performEnter() { proxy()?.insertText("\n") }
}
