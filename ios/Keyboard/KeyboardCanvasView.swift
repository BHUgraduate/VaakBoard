import UIKit
import VaakCore

/// Draws the keys and suggestion strip from the engine's layout and forwards touches to it. No typing logic lives here.
final class KeyboardCanvasView: UIView {
    var controller: KeyboardController?

    private var pointerIds: [ObjectIdentifier: Int32] = [:]
    private var nextPointer: Int32 = 1
    private var tickGeneration = 0

    // suggestion strip / dropdown state (pure presentation)
    private var chipRects: [CGRect] = []
    private var stripScroll: CGFloat = 0
    private var dropScroll: CGFloat = 0
    private var stripContent: CGFloat = 0
    private var dropContent: CGFloat = 0
    private var dropdownOpen = false
    private var panelTouch: UITouch?
    private var panelDown = CGPoint.zero
    private var panelLast = CGPoint.zero
    private var panelScrolled = false
    private var panelTarget = -1               // chip index, -10 = left button, -11 = right button, -1 = nothing
    private var lastStripSignature = ""

    override init(frame: CGRect) {
        super.init(frame: frame)
        isMultipleTouchEnabled = true
        isOpaque = true
        contentMode = .redraw
    }
    required init?(coder: NSCoder) { fatalError("init(coder:) is not used") }

    func refresh() {
        let signature = (controller?.strip ?? []).map { $0.text }.joined(separator: "\u{1}")
        if signature != lastStripSignature { lastStripSignature = signature; stripScroll = 0; dropScroll = 0; if (controller?.strip.count ?? 0) < 2 { dropdownOpen = false } }
        setNeedsDisplay()
        rebuildAccessibility()
    }

    // MARK: drawing

    override func draw(_ rect: CGRect) {
        guard let c = controller, let ctx = UIGraphicsGetCurrentContext() else { return }
        let p = c.palette
        Colors.color(p.background).setFill(); ctx.fill(bounds)
        if dropdownOpen { drawDropdown(c) } else {
            for k in c.keys { drawKey(k, c) }
            if let pop = c.popup { drawPopup(pop, c) }
            if let pv = c.preview { drawPreview(pv, c) }
        }
        drawStrip(c)
    }

    private func rect(_ k: KeyVM) -> CGRect { CGRect(x: CGFloat(k.x), y: CGFloat(k.y), width: CGFloat(k.w), height: CGFloat(k.h)) }

    private func drawKey(_ k: KeyVM, _ c: KeyboardController) {
        let p = c.palette
        let r = rect(k)
        let pressed = c.pressedIds.contains(k.id)
        let corner = min(r.width, r.height) * 0.22
        Colors.color(p.divider).setFill()
        UIBezierPath(roundedRect: r.offsetBy(dx: 0, dy: 1.5), cornerRadius: corner).fill()
        let fill: Int32
        switch k.style {
        case 3: fill = pressed ? p.keyPressed : p.accent
        case 1: fill = pressed ? p.keyPressed : p.functionKey
        default: fill = pressed ? p.keyPressed : p.key
        }
        Colors.color(fill).setFill()
        UIBezierPath(roundedRect: r, cornerRadius: corner).fill()
        let ink = Colors.color(k.style == 3 && !pressed ? p.onAccent : p.label)

        if let icon = k.iconId {
            Icons.draw(icon, in: r, color: ink, active: c.shiftMode != 0 && icon == "shift")
            if icon == "shift" && c.shiftMode == 2 {
                ink.setFill(); UIBezierPath(rect: CGRect(x: r.midX - r.width * 0.18, y: r.maxY - r.height * 0.2, width: r.width * 0.36, height: 2)).fill()
            }
            return
        }
        let h = r.height
        let isLetter = k.style == 0
        var size: CGFloat
        if k.style == 2 { size = h * 0.27 } else if isLetter && k.label.count == 1 { size = h * 0.50 } else if isLetter { size = h * 0.40 }
        else if k.label.count > 2 { size = h * 0.28 } else { size = h * 0.38 }
        let color = k.style == 2 ? Colors.color(p.secondaryLabel) : ink
        let weight: UIFont.Weight = k.style == 3 ? .semibold : .regular
        drawText(k.label, in: r, size: size, color: color, weight: weight)
        if let hint = k.hint {
            drawCorner(hint, r, align: .right, color: Colors.color(p.secondaryLabel))
        }
        if let sub = k.subHint {
            drawCorner(sub, r, align: .left, color: Colors.color(p.secondaryLabel).withAlphaComponent(0.75))
        }
    }

    private func drawCorner(_ s: String, _ r: CGRect, align: NSTextAlignment, color: UIColor) {
        let font = UIFont.systemFont(ofSize: r.height * 0.22)
        let attrs: [NSAttributedString.Key: Any] = [.font: font, .foregroundColor: color]
        let size = (s as NSString).size(withAttributes: attrs)
        let x = align == .right ? r.maxX - size.width - 5 : r.minX + 5
        (s as NSString).draw(at: CGPoint(x: x, y: r.minY + 3), withAttributes: attrs)
    }

    private func drawText(_ s: String, in r: CGRect, size: CGFloat, color: UIColor, weight: UIFont.Weight = .regular, maxWidth: CGFloat? = nil) {
        var fontSize = size
        let limit = maxWidth ?? r.width * 0.88
        var attrs: [NSAttributedString.Key: Any] = [.font: UIFont.systemFont(ofSize: fontSize, weight: weight), .foregroundColor: color]
        var sz = (s as NSString).size(withAttributes: attrs)
        while sz.width > limit && fontSize > size * 0.65 {
            fontSize *= 0.93
            attrs[.font] = UIFont.systemFont(ofSize: fontSize, weight: weight)
            sz = (s as NSString).size(withAttributes: attrs)
        }
        (s as NSString).draw(at: CGPoint(x: r.midX - min(sz.width, limit) / 2, y: r.midY - sz.height / 2), withAttributes: attrs)
    }

    private func drawPreview(_ k: KeyVM, _ c: KeyboardController) {
        let p = c.palette
        let kr = rect(k)
        let w = kr.width * 1.4, h = kr.height * 1.3
        let x = min(max(0, kr.midX - w / 2), bounds.width - w)
        let r = CGRect(x: x, y: max(0, kr.minY - h - 4), width: w, height: h)
        Colors.color(p.divider).setFill(); UIBezierPath(roundedRect: r.offsetBy(dx: 0, dy: 2), cornerRadius: 12).fill()
        Colors.color(p.key).setFill(); UIBezierPath(roundedRect: r, cornerRadius: 12).fill()
        drawText(k.label, in: r, size: h * 0.55, color: Colors.color(p.label))
    }

    private func drawPopup(_ pop: PopupVM, _ c: KeyboardController) {
        let p = c.palette
        let r = CGRect(x: CGFloat(pop.x), y: CGFloat(pop.y), width: CGFloat(pop.w), height: CGFloat(pop.h))
        Colors.color(p.divider).setFill(); UIBezierPath(roundedRect: r.offsetBy(dx: 0, dy: 2), cornerRadius: 12).fill()
        Colors.color(p.key).setFill(); UIBezierPath(roundedRect: r, cornerRadius: 12).fill()
        let iw = CGFloat(pop.itemWidth)
        for (i, item) in pop.items.enumerated() {
            let cell = CGRect(x: r.minX + CGFloat(i) * iw, y: r.minY, width: iw, height: r.height)
            let sel = Int32(i) == pop.selected
            if sel { Colors.color(p.accent).setFill(); UIBezierPath(roundedRect: cell.insetBy(dx: 3, dy: 3), cornerRadius: 9).fill() }
            drawText(item, in: cell, size: r.height * 0.5, color: Colors.color(sel ? p.onAccent : p.label), maxWidth: iw - 4)
        }
    }

    // MARK: suggestion strip

    private let sideButton: CGFloat = 46

    private func drawStrip(_ c: KeyboardController) {
        let p = c.palette
        let h = CGFloat(c.stripHeightPt)
        let strip = CGRect(x: 0, y: 0, width: bounds.width, height: h)
        Colors.color(p.stripBackground).setFill(); UIBezierPath(rect: strip).fill()
        Colors.color(p.divider).setFill(); UIBezierPath(rect: CGRect(x: 0, y: h - 1, width: bounds.width, height: 1)).fill()
        let items = c.strip
        if items.isEmpty {
            chipRects = []
            if let tip = c.tip { drawText(tip, in: strip, size: min(h * 0.34, 15), color: Colors.color(p.secondaryLabel), maxWidth: bounds.width - 24) }
            return
        }
        if items.count > 1 {
            Icons.draw(dropdownOpen ? "chevron_up" : "chevron_down", in: CGRect(x: bounds.width - sideButton, y: 0, width: sideButton, height: h), color: Colors.color(p.secondaryLabel), active: false)
        }
        if dropdownOpen { return }
        let regionL: CGFloat = 4, regionR = bounds.width - (items.count > 1 ? sideButton : 4)
        guard let ctx = UIGraphicsGetCurrentContext() else { return }
        ctx.saveGState(); ctx.clip(to: CGRect(x: regionL, y: 0, width: regionR - regionL, height: h))
        chipRects = []
        let font = UIFont.systemFont(ofSize: min(h * 0.37, 17))
        var x = regionL + 4 - stripScroll
        for (i, it) in items.enumerated() {
            let w = max(46, chipWidth(it.text, font) + 26)
            let r = CGRect(x: x, y: 6, width: w, height: h - 12)
            chipRects.append(r)
            drawChip(it, r, font, p)
            x += w + 6
            _ = i
        }
        stripContent = x + stripScroll - regionL
        ctx.restoreGState()
    }

    private func chipWidth(_ s: String, _ font: UIFont) -> CGFloat { min(190, (s as NSString).size(withAttributes: [.font: font]).width) }

    private func drawChip(_ it: ChipVM, _ r: CGRect, _ font: UIFont, _ p: VaakCore.Palette) {
        let bg = it.isDefault ? Colors.color(p.accent).withAlphaComponent(0.18) : Colors.color(p.key)
        bg.setFill(); UIBezierPath(roundedRect: r, cornerRadius: r.height / 2).fill()
        if !it.isDefault { Colors.color(p.divider).setFill(); UIBezierPath(rect: CGRect(x: r.minX + r.height / 2, y: r.maxY - 1, width: r.width - r.height, height: 1)).fill() }
        let f = it.isDefault ? UIFont.boldSystemFont(ofSize: font.pointSize) : font
        let attrs: [NSAttributedString.Key: Any] = [.font: f, .foregroundColor: Colors.color(p.label)]
        let size = (it.text as NSString).size(withAttributes: attrs)
        let tw = min(size.width, r.width - 16)
        (it.text as NSString).draw(in: CGRect(x: r.midX - tw / 2, y: r.midY - size.height / 2, width: tw, height: size.height), withAttributes: attrs)
    }

    private func drawDropdown(_ c: KeyboardController) {
        let p = c.palette
        let top = CGFloat(c.stripHeightPt)
        Colors.color(p.background).setFill(); UIBezierPath(rect: CGRect(x: 0, y: top, width: bounds.width, height: bounds.height - top)).fill()
        guard let ctx = UIGraphicsGetCurrentContext() else { return }
        ctx.saveGState(); ctx.clip(to: CGRect(x: 0, y: top, width: bounds.width, height: bounds.height - top))
        chipRects = []
        let font = UIFont.systemFont(ofSize: min(top * 0.37, 17))
        let chipH = top - 12
        var x: CGFloat = 10, y = top + 10 - dropScroll
        for it in c.strip {
            let w = max(52, chipWidth(it.text, font) + 28)
            if x + w > bounds.width - 10 { x = 10; y += chipH + 8 }
            let r = CGRect(x: x, y: y, width: w, height: chipH)
            chipRects.append(r)
            drawChip(it, r, font, p)
            x += w + 8
        }
        dropContent = y + chipH + dropScroll - top + 10
        ctx.restoreGState()
    }

    // MARK: touches

    private func pointerId(for t: UITouch) -> Int32 {
        let key = ObjectIdentifier(t)
        if let id = pointerIds[key] { return id }
        let id = nextPointer; nextPointer = nextPointer % 1_000_000 + 1
        pointerIds[key] = id
        return id
    }

    private func ms(_ t: UITouch) -> Int64 { Int64(t.timestamp * 1000) }

    private func target(at pt: CGPoint) -> Int {
        guard let c = controller else { return -1 }
        let h = CGFloat(c.stripHeightPt)
        if pt.y < h {
            if pt.x > bounds.width - sideButton && c.strip.count > 1 { return -11 }
        }
        for (i, r) in chipRects.enumerated() where r.contains(pt) && i < c.strip.count { return i }
        return -1
    }

    override func touchesBegan(_ touches: Set<UITouch>, with event: UIEvent?) {
        guard let c = controller else { return }
        for t in touches {
            let pt = t.location(in: self)
            if pt.y < CGFloat(c.stripHeightPt) || dropdownOpen {
                panelTouch = t; panelDown = pt; panelLast = pt; panelScrolled = false; panelTarget = target(at: pt)
                continue
            }
            c.pointerDown(id: pointerId(for: t), x: Float(pt.x), y: Float(pt.y), timeMs: ms(t))
        }
        scheduleTick()
    }

    override func touchesMoved(_ touches: Set<UITouch>, with event: UIEvent?) {
        guard let c = controller else { return }
        for t in touches {
            let pt = t.location(in: self)
            if t === panelTouch { panelMove(pt, c); continue }
            if let id = pointerIds[ObjectIdentifier(t)] { c.pointerMove(id: id, x: Float(pt.x), y: Float(pt.y), timeMs: ms(t)) }
        }
        scheduleTick()
    }

    override func touchesEnded(_ touches: Set<UITouch>, with event: UIEvent?) {
        guard let c = controller else { return }
        for t in touches {
            let pt = t.location(in: self)
            if t === panelTouch {
                if !panelScrolled && panelTarget != -1 && target(at: pt) == panelTarget { activate(panelTarget, c) }
                panelTouch = nil; panelTarget = -1
                continue
            }
            if let id = pointerIds.removeValue(forKey: ObjectIdentifier(t)) { c.pointerUp(id: id, x: Float(pt.x), y: Float(pt.y), timeMs: ms(t)) }
        }
        setNeedsDisplay()
    }

    override func touchesCancelled(_ touches: Set<UITouch>, with event: UIEvent?) {
        guard let c = controller else { return }
        for t in touches {
            if t === panelTouch { panelTouch = nil; continue }
            if let id = pointerIds.removeValue(forKey: ObjectIdentifier(t)) { c.pointerCancel(id: id) }
        }
        setNeedsDisplay()
    }

    private func panelMove(_ pt: CGPoint, _ c: KeyboardController) {
        if !panelScrolled && (abs(pt.x - panelDown.x) > 10 || abs(pt.y - panelDown.y) > 10) { panelScrolled = true }
        guard panelScrolled else { return }
        let stripH = CGFloat(c.stripHeightPt)
        if dropdownOpen && panelDown.y >= stripH {
            dropScroll = min(max(0, dropScroll - (pt.y - panelLast.y)), max(0, dropContent - (bounds.height - stripH)))
        } else if !dropdownOpen {
            stripScroll = min(max(0, stripScroll - (pt.x - panelLast.x)), max(0, stripContent - (bounds.width - sideButton - 8)))
        }
        panelLast = pt
        setNeedsDisplay()
    }

    private func activate(_ target: Int, _ c: KeyboardController) {
        if target == -11 { dropdownOpen.toggle(); dropScroll = 0; setNeedsDisplay(); return }
        if target >= 0 { dropdownOpen = false; c.pickSuggestion(index: Int32(target)) }
    }

    /// Long-press and key repeat need a clock: ask the engine when it next needs one.
    private func scheduleTick() {
        guard let c = controller else { return }
        tickGeneration += 1
        let gen = tickGeneration
        let wait = c.tick(nowMs: Int64(ProcessInfo.processInfo.systemUptime * 1000))
        guard wait >= 0 else { return }
        DispatchQueue.main.asyncAfter(deadline: .now() + .milliseconds(Int(wait))) { [weak self] in
            guard let self = self, gen == self.tickGeneration else { return }
            self.scheduleTick()
        }
    }

    // MARK: VoiceOver

    private func rebuildAccessibility() {
        guard let c = controller else { return }
        var elements: [UIAccessibilityElement] = []
        for k in c.keys {
            let e = UIAccessibilityElement(accessibilityContainer: self)
            e.accessibilityLabel = k.a11y
            e.accessibilityTraits = .keyboardKey
            e.accessibilityFrameInContainerSpace = rect(k)
            elements.append(e)
        }
        accessibilityElements = elements
    }
}
