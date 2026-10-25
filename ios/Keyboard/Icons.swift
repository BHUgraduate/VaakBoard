import UIKit

/// Vector icons drawn with UIBezierPath so they look identical everywhere (Unicode arrows do not).
enum Icons {
    static func draw(_ id: String, in r: CGRect, color: UIColor, active: Bool) {
        let s = min(r.width, r.height) * 0.25
        let cx = r.midX, cy = r.midY
        color.setStroke(); color.setFill()
        let path = UIBezierPath()
        path.lineWidth = s * 0.17; path.lineCapStyle = .round; path.lineJoinStyle = .round
        func pt(_ dx: CGFloat, _ dy: CGFloat) -> CGPoint { CGPoint(x: cx + dx * s, y: cy + dy * s) }
        switch id {
        case "backspace":
            path.move(to: pt(-1, 0)); path.addLine(to: pt(-0.45, -0.72)); path.addLine(to: pt(1, -0.72))
            path.addLine(to: pt(1, 0.72)); path.addLine(to: pt(-0.45, 0.72)); path.close()
            path.move(to: pt(-0.1, -0.3)); path.addLine(to: pt(0.5, 0.3)); path.move(to: pt(0.5, -0.3)); path.addLine(to: pt(-0.1, 0.3))
            path.stroke()
        case "shift":
            path.move(to: pt(0, -1)); path.addLine(to: pt(0.9, 0.05)); path.addLine(to: pt(0.4, 0.05)); path.addLine(to: pt(0.4, 0.85))
            path.addLine(to: pt(-0.4, 0.85)); path.addLine(to: pt(-0.4, 0.05)); path.addLine(to: pt(-0.9, 0.05)); path.close()
            if active { path.fill() }
            path.stroke()
        case "enter":
            path.move(to: pt(0.9, -0.7)); path.addLine(to: pt(0.9, 0.15)); path.addLine(to: pt(-0.85, 0.15))
            path.move(to: pt(-0.35, -0.4)); path.addLine(to: pt(-0.85, 0.15)); path.addLine(to: pt(-0.35, 0.7))
            path.stroke()
        case "emoji":
            let circle = UIBezierPath(ovalIn: CGRect(x: cx - s * 0.95, y: cy - s * 0.95, width: s * 1.9, height: s * 1.9))
            circle.lineWidth = s * 0.17; circle.stroke()
            UIBezierPath(ovalIn: CGRect(x: cx - s * 0.44, y: cy - s * 0.33, width: s * 0.22, height: s * 0.22)).fill()
            UIBezierPath(ovalIn: CGRect(x: cx + s * 0.22, y: cy - s * 0.33, width: s * 0.22, height: s * 0.22)).fill()
            let smile = UIBezierPath(arcCenter: CGPoint(x: cx, y: cy + s * 0.05), radius: s * 0.5, startAngle: .pi * 0.15, endAngle: .pi * 0.85, clockwise: true)
            smile.lineWidth = s * 0.17; smile.lineCapStyle = .round; smile.stroke()
        case "globe":
            let circle = UIBezierPath(ovalIn: CGRect(x: cx - s * 0.95, y: cy - s * 0.95, width: s * 1.9, height: s * 1.9))
            circle.lineWidth = s * 0.15; circle.stroke()
            let meridian = UIBezierPath(ovalIn: CGRect(x: cx - s * 0.45, y: cy - s * 0.95, width: s * 0.9, height: s * 1.9))
            meridian.lineWidth = s * 0.15; meridian.stroke()
            path.move(to: pt(-0.95, 0)); path.addLine(to: pt(0.95, 0)); path.lineWidth = s * 0.15; path.stroke()
        case "chevron_down":
            path.move(to: pt(-0.7, -0.3)); path.addLine(to: pt(0, 0.4)); path.addLine(to: pt(0.7, -0.3)); path.stroke()
        case "chevron_up":
            path.move(to: pt(-0.7, 0.3)); path.addLine(to: pt(0, -0.4)); path.addLine(to: pt(0.7, 0.3)); path.stroke()
        default: break
        }
    }
}
