import UIKit
import VaakCore

/// Emoji and symbol panels (covers the keys, like the Android panels). Content comes from the engine.
final class PanelView: UIView {
    private let controller: KeyboardController
    private var pages: [PanelPageVM] = []
    private let tabs = UIScrollView()
    private let content = UIScrollView()
    private let bottom = UIView()
    private var tabButtons: [UIButton] = []
    private var selected = 0

    init(controller: KeyboardController) {
        self.controller = controller
        super.init(frame: .zero)
        addSubview(content); addSubview(tabs); addSubview(bottom)
        tabs.showsHorizontalScrollIndicator = false
    }
    required init?(coder: NSCoder) { fatalError("init(coder:) is not used") }

    func rebuild() {
        let p = controller.palette
        backgroundColor = Colors.color(p.background)
        tabs.backgroundColor = Colors.color(p.stripBackground)
        bottom.backgroundColor = Colors.color(p.stripBackground)
        pages = controller.panelPages()
        tabButtons.forEach { $0.removeFromSuperview() }
        tabButtons = pages.enumerated().map { (i, page) in
            let b = UIButton(type: .system)
            b.setTitle(page.title, for: .normal)
            b.titleLabel?.font = UIFont.systemFont(ofSize: page.title.count <= 2 ? 22 : 14, weight: .semibold)
            b.accessibilityLabel = page.title
            b.tag = i
            b.addTarget(self, action: #selector(tabTapped(_:)), for: .touchUpInside)
            tabs.addSubview(b)
            return b
        }
        bottom.subviews.forEach { $0.removeFromSuperview() }
        let abc = makeBottom("ABC", #selector(closeTapped)); abc.accessibilityLabel = "Back to letters"
        let emoji = makeBottom("☺", #selector(emojiTapped)); emoji.accessibilityLabel = "Emoji"
        let sym = makeBottom("Ω", #selector(symbolsTapped)); sym.accessibilityLabel = "Symbols"
        let del = makeBottom("⌫", #selector(deleteTapped)); del.accessibilityLabel = "Delete"
        [abc, emoji, sym, del].forEach { bottom.addSubview($0) }
        select(min(selected, max(0, pages.count - 1)))
        setNeedsLayout()
    }

    private func makeBottom(_ title: String, _ action: Selector) -> UIButton {
        let b = UIButton(type: .system)
        b.setTitle(title, for: .normal)
        b.setTitleColor(Colors.color(controller.palette.label), for: .normal)
        b.titleLabel?.font = UIFont.systemFont(ofSize: 18, weight: .semibold)
        b.addTarget(self, action: action, for: .touchUpInside)
        return b
    }

    @objc private func tabTapped(_ b: UIButton) { select(b.tag) }
    @objc private func closeTapped() { controller.closePanel() }
    @objc private func emojiTapped() { controller.openPanel(name: "emoji"); selected = 0; rebuild() }
    @objc private func symbolsTapped() { controller.openPanel(name: "symbols"); selected = 0; rebuild() }
    @objc private func deleteTapped() { controller.panelBackspace() }
    @objc private func itemTapped(_ b: UIButton) { if let t = b.title(for: .normal) { controller.panelInsert(text: t) } }

    private func select(_ i: Int) {
        guard i >= 0, i < pages.count else { return }
        selected = i
        let p = controller.palette
        for (j, b) in tabButtons.enumerated() { b.setTitleColor(Colors.color(j == i ? p.label : p.secondaryLabel), for: .normal) }
        content.subviews.forEach { $0.removeFromSuperview() }
        layoutContent()
    }

    override func layoutSubviews() {
        super.layoutSubviews()
        let w = bounds.width
        tabs.frame = CGRect(x: 0, y: 0, width: w, height: 44)
        bottom.frame = CGRect(x: 0, y: bounds.height - 48, width: w, height: 48)
        content.frame = CGRect(x: 0, y: 44, width: w, height: bounds.height - 92)
        var x: CGFloat = 0
        for b in tabButtons {
            let bw = max(46, b.intrinsicContentSize.width + 24)
            b.frame = CGRect(x: x, y: 0, width: bw, height: 44); x += bw
        }
        tabs.contentSize = CGSize(width: x, height: 44)
        let slots = bottom.subviews.count
        for (i, v) in bottom.subviews.enumerated() {
            let bw: CGFloat = 64
            v.frame = i == slots - 1 ? CGRect(x: w - bw - 8, y: 0, width: bw, height: 48) : CGRect(x: 8 + CGFloat(i) * bw, y: 0, width: bw, height: 48)
        }
        layoutContent()
    }

    private func layoutContent() {
        guard selected < pages.count, bounds.width > 0 else { return }
        content.subviews.forEach { $0.removeFromSuperview() }
        let p = controller.palette
        let w = bounds.width
        let cell: CGFloat = 50
        let cols = max(6, Int(w / cell))
        let cw = (w - 16) / CGFloat(cols)
        var x = 0, y: CGFloat = 8
        for item in pages[selected].items {
            if item.isHeader {
                if x != 0 { x = 0; y += cell }
                let l = UILabel(frame: CGRect(x: 12, y: y, width: w - 24, height: 26))
                l.text = item.text; l.font = UIFont.systemFont(ofSize: 12, weight: .semibold); l.textColor = Colors.color(p.secondaryLabel)
                content.addSubview(l); y += 28
                continue
            }
            let b = UIButton(type: .system)
            let isMark = item.text.unicodeScalars.count == 1 && (item.text.unicodeScalars.first.map { CharacterSet.nonBaseCharacters.contains($0) } ?? false)
            b.setTitle(item.text, for: .normal)
            b.accessibilityLabel = isMark ? "combining mark " + item.text : item.text
            if isMark { b.setTitle("\u{25CC}" + item.text, for: .normal); b.accessibilityLabel = "combining mark" }
            b.titleLabel?.font = UIFont.systemFont(ofSize: 24)
            b.setTitleColor(Colors.color(p.label), for: .normal)
            b.frame = CGRect(x: 8 + CGFloat(x) * cw, y: y, width: cw, height: cell - 4)
            if isMark { b.addTarget(self, action: #selector(markTapped(_:)), for: .touchUpInside); b.tag = Int(item.text.unicodeScalars.first!.value) }
            else { b.addTarget(self, action: #selector(itemTapped(_:)), for: .touchUpInside) }
            content.addSubview(b)
            x += 1
            if x >= cols { x = 0; y += cell }
        }
        content.contentSize = CGSize(width: w, height: y + (x == 0 ? 0 : cell) + 12)
    }

    @objc private func markTapped(_ b: UIButton) {
        if let scalar = UnicodeScalar(b.tag) { controller.panelInsert(text: String(Character(scalar))) }
    }
}
