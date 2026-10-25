package app.vaakboard

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF

/** Small vector icons drawn with Canvas, so they look identical on every device and font (Unicode arrows do not). */
object Icons {
    private val path = Path()
    private val rect = RectF()

    /** [s] is the half-size in px. [p] supplies the colour; its style/stroke are set here. */
    fun draw(c: Canvas, id: String, cx: Float, cy: Float, s: Float, p: Paint, active: Boolean = false) {
        val oldStyle = p.style; val oldW = p.strokeWidth; val oldCap = p.strokeCap; val oldJoin = p.strokeJoin
        p.strokeWidth = s * 0.17f; p.strokeCap = Paint.Cap.ROUND; p.strokeJoin = Paint.Join.ROUND
        p.style = Paint.Style.STROKE
        path.reset()
        when (id) {
            "backspace" -> {
                path.moveTo(cx - s, cy); path.lineTo(cx - s * 0.45f, cy - s * 0.72f); path.lineTo(cx + s, cy - s * 0.72f)
                path.lineTo(cx + s, cy + s * 0.72f); path.lineTo(cx - s * 0.45f, cy + s * 0.72f); path.close()
                c.drawPath(path, p)
                c.drawLine(cx - s * 0.1f, cy - s * 0.3f, cx + s * 0.5f, cy + s * 0.3f, p)
                c.drawLine(cx + s * 0.5f, cy - s * 0.3f, cx - s * 0.1f, cy + s * 0.3f, p)
            }
            "shift" -> {
                path.moveTo(cx, cy - s); path.lineTo(cx + s * 0.9f, cy + s * 0.05f); path.lineTo(cx + s * 0.4f, cy + s * 0.05f)
                path.lineTo(cx + s * 0.4f, cy + s * 0.85f); path.lineTo(cx - s * 0.4f, cy + s * 0.85f); path.lineTo(cx - s * 0.4f, cy + s * 0.05f)
                path.lineTo(cx - s * 0.9f, cy + s * 0.05f); path.close()
                if (active) p.style = Paint.Style.FILL_AND_STROKE
                c.drawPath(path, p)
            }
            "enter" -> {
                path.moveTo(cx + s * 0.9f, cy - s * 0.7f); path.lineTo(cx + s * 0.9f, cy + s * 0.15f); path.lineTo(cx - s * 0.85f, cy + s * 0.15f)
                c.drawPath(path, p)
                path.reset(); path.moveTo(cx - s * 0.35f, cy - s * 0.4f); path.lineTo(cx - s * 0.85f, cy + s * 0.15f); path.lineTo(cx - s * 0.35f, cy + s * 0.7f)
                c.drawPath(path, p)
            }
            "emoji" -> {
                c.drawCircle(cx, cy, s * 0.95f, p)
                p.style = Paint.Style.FILL
                c.drawCircle(cx - s * 0.33f, cy - s * 0.22f, s * 0.11f, p); c.drawCircle(cx + s * 0.33f, cy - s * 0.22f, s * 0.11f, p)
                p.style = Paint.Style.STROKE
                rect.set(cx - s * 0.5f, cy - s * 0.2f, cx + s * 0.5f, cy + s * 0.55f)
                c.drawArc(rect, 20f, 140f, false, p)
            }
            "mic" -> {
                rect.set(cx - s * 0.32f, cy - s * 0.95f, cx + s * 0.32f, cy + s * 0.2f)
                c.drawRoundRect(rect, s * 0.32f, s * 0.32f, p)
                rect.set(cx - s * 0.62f, cy - s * 0.35f, cx + s * 0.62f, cy + s * 0.55f)
                c.drawArc(rect, 0f, 180f, false, p)
                c.drawLine(cx, cy + s * 0.55f, cx, cy + s * 0.95f, p); c.drawLine(cx - s * 0.35f, cy + s * 0.95f, cx + s * 0.35f, cy + s * 0.95f, p)
            }
            "clipboard" -> {
                rect.set(cx - s * 0.7f, cy - s * 0.75f, cx + s * 0.7f, cy + s * 0.95f); c.drawRoundRect(rect, s * 0.15f, s * 0.15f, p)
                rect.set(cx - s * 0.32f, cy - s * 0.98f, cx + s * 0.32f, cy - s * 0.5f); c.drawRoundRect(rect, s * 0.12f, s * 0.12f, p)
                c.drawLine(cx - s * 0.35f, cy + s * 0.0f, cx + s * 0.35f, cy + s * 0.0f, p); c.drawLine(cx - s * 0.35f, cy + s * 0.4f, cx + s * 0.2f, cy + s * 0.4f, p)
            }
            "chevron_down" -> { path.moveTo(cx - s * 0.7f, cy - s * 0.3f); path.lineTo(cx, cy + s * 0.4f); path.lineTo(cx + s * 0.7f, cy - s * 0.3f); c.drawPath(path, p) }
            "chevron_up" -> { path.moveTo(cx - s * 0.7f, cy + s * 0.3f); path.lineTo(cx, cy - s * 0.4f); path.lineTo(cx + s * 0.7f, cy + s * 0.3f); c.drawPath(path, p) }
            "globe" -> {
                c.drawCircle(cx, cy, s * 0.95f, p)
                rect.set(cx - s * 0.45f, cy - s * 0.95f, cx + s * 0.45f, cy + s * 0.95f); c.drawOval(rect, p)
                c.drawLine(cx - s * 0.95f, cy, cx + s * 0.95f, cy, p)
            }
        }
        p.style = oldStyle; p.strokeWidth = oldW; p.strokeCap = oldCap; p.strokeJoin = oldJoin
    }
}
