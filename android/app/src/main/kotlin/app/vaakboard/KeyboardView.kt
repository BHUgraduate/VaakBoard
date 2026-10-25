package app.vaakboard

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.SystemClock
import android.util.SparseArray
import android.view.MotionEvent
import android.view.View
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.customview.widget.ExploreByTouchHelper
import app.vaakboard.core.gesture.GestureConfig
import app.vaakboard.core.gesture.GestureOutput
import app.vaakboard.core.gesture.KeyGestureController
import app.vaakboard.core.layout.ComputedLayout
import app.vaakboard.core.layout.KeyAction
import app.vaakboard.core.layout.KeyStyle
import app.vaakboard.core.layout.LayoutEngine
import app.vaakboard.core.layout.PlacedKey
import app.vaakboard.core.session.StripItem
import app.vaakboard.core.session.StripKind
import app.vaakboard.core.theme.Palette
import app.vaakboard.core.theme.Themes
import kotlin.math.max
import kotlin.math.min

/**
 * Draws the suggestion strip and keys from the core's [ComputedLayout] and forwards touches to one
 * [KeyGestureController] per finger. It contains no typing logic. Deliberately plain Canvas drawing:
 * no animations, no allocation in onDraw, one invalidate per touch event.
 */
class KeyboardView(context: Context) : View(context) {

    interface Listener {
        fun onOutputs(outputs: List<GestureOutput>)
        fun onStripPick(item: StripItem)
        fun modeLabels(): List<String>
    }

    var listener: Listener? = null
    var palette: Palette = Themes.light
        set(v) { field = v; invalidate() }
    var layout: ComputedLayout? = null
        set(v) { field = v; requestLayout(); invalidate(); a11y.invalidateRoot() }
    var strip: List<StripItem> = emptyList()
        set(v) { field = v; invalidate(); a11y.invalidateRoot() }
    var tip: String? = null
    var keyPreview = true
    var gestureConfig = GestureConfig()

    private val d = resources.displayMetrics.density
    private val sp = resources.displayMetrics.scaledDensity
    private val controllers = SparseArray<KeyGestureController>()
    private val pressed = SparseArray<PlacedKey>()
    private var stripPointer = -1
    private var stripDownIndex = -1
    private var preview: PlacedKey? = null
    private var popup: GestureOutput.PopupOpen? = null
    private var popupSel = 0

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val small = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.RIGHT }
    private val rect = RectF()

    private val ticker = object : Runnable {
        override fun run() {
            val now = SystemClock.uptimeMillis()
            var next = Long.MAX_VALUE
            for (i in 0 until controllers.size()) {
                val c = controllers.valueAt(i)
                dispatch(c.tick(now))
                c.nextWakeupMs()?.let { next = min(next, it) }
            }
            if (next != Long.MAX_VALUE) postDelayed(this, max(8L, next - now))
        }
    }

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
        ViewCompat.setAccessibilityDelegate(this, a11yHelper())
    }

    // ---- measuring & drawing ---------------------------------------------------------------------------------------

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val w = MeasureSpec.getSize(widthSpec)
        setMeasuredDimension(w, ((layout?.heightDp ?: 200f) * d).toInt())
    }

    override fun onDraw(canvas: Canvas) {
        val lay = layout ?: return
        val p = palette
        canvas.drawColor(p.background)
        drawStrip(canvas, lay, p)
        val corner = 7f * d
        for (pk in lay.keys) {
            val k = pk.def
            val isPressed = (0 until pressed.size()).any { pressed.valueAt(it) === pk }
            rect.set(pk.rect.left * d, pk.rect.top * d, pk.rect.right * d, pk.rect.bottom * d)
            // a 1 dp "edge" under every key gives tactile depth without gradients or shadows
            fill.color = p.divider
            canvas.drawRoundRect(rect.left, rect.top + d, rect.right, rect.bottom + d, corner, corner, fill)
            fill.color = when {
                k.style == KeyStyle.PRIMARY_ACTION -> if (isPressed) p.keyPressed else p.accent
                isPressed -> p.keyPressed
                k.style == KeyStyle.FUNCTION -> p.functionKey
                else -> p.key
            }
            canvas.drawRoundRect(rect, corner, corner, fill)
            drawLabel(canvas, pk, p)
        }
        popup?.let { drawPopup(canvas, it, p) }
        if (keyPreview) preview?.let { drawPreview(canvas, it, p) }
    }

    private fun drawStrip(canvas: Canvas, lay: ComputedLayout, p: Palette) {
        val h = lay.stripHeightDp * d
        fill.color = p.stripBackground
        canvas.drawRect(0f, 0f, width.toFloat(), h, fill)
        text.textSize = min(lay.stripHeightDp * d * 0.40f, 20f * sp)
        text.typeface = Typeface.DEFAULT
        val items = strip.take(4)
        if (items.isEmpty()) {
            tip?.let { text.color = p.secondaryLabel; canvas.drawText(fit(it, width - 2 * MIC_WIDTH_DP * d, text), width / 2f, h / 2f + text.textSize * 0.35f, text) }
            text.color = p.label; text.textSize = h * 0.5f
            canvas.drawText("🎤", width - MIC_WIDTH_DP * d / 2f, h / 2f + text.textSize * 0.35f, text)
            return
        }
        val slot = width / items.size.toFloat()
        for ((i, it) in items.withIndex()) {
            text.color = if (it.kind == StripKind.COMPLETION || it.kind == StripKind.PREDICTION) p.secondaryLabel else p.label
            text.typeface = if (it.isDefault) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            val label = fit(it.text, slot - 12f * d, text)
            canvas.drawText(label, slot * i + slot / 2f, h / 2f + text.textSize * 0.35f, text)
            if (i > 0) { fill.color = p.divider; canvas.drawRect(slot * i, h * 0.25f, slot * i + d, h * 0.75f, fill) }
        }
        fill.color = p.divider
        canvas.drawRect(0f, h - d, width.toFloat(), h, fill)
    }

    private fun drawLabel(canvas: Canvas, pk: PlacedKey, p: Palette) {
        val k = pk.def
        val wPx = pk.rect.width * d
        val rowPx = pk.rect.height * d
        val isLetter = k.style == KeyStyle.LETTER
        text.typeface = Typeface.DEFAULT
        text.color = if (k.style == KeyStyle.PRIMARY_ACTION) p.onAccent else if (k.style == KeyStyle.SPACE) p.secondaryLabel else p.label
        text.textSize = when {
            k.style == KeyStyle.SPACE -> rowPx * 0.28f
            isLetter -> rowPx * 0.46f
            k.label.length > 2 -> rowPx * 0.30f
            else -> rowPx * 0.40f
        }
        val label = fit(k.label, wPx * 0.88f, text)
        canvas.drawText(label, pk.rect.centerX * d, pk.rect.centerY * d + text.textSize * 0.35f, text)
        k.hint?.let {
            small.textSize = rowPx * 0.24f; small.color = p.secondaryLabel
            canvas.drawText(it, pk.rect.right * d - 5f * d, pk.rect.top * d + small.textSize + 3f * d, small)
        }
    }

    private fun drawPreview(canvas: Canvas, pk: PlacedKey, p: Palette) {
        if (pk.def.action !is KeyAction.Text) return
        val w = pk.rect.width * d * 1.35f
        val h = pk.rect.height * d * 1.25f
        val cx = pk.rect.centerX * d
        val left = (cx - w / 2).coerceIn(0f, width - w)
        val top = max(0f, pk.rect.top * d - h - 4f * d)
        rect.set(left, top, left + w, top + h)
        fill.color = p.divider; canvas.drawRoundRect(rect.left, rect.top + d, rect.right, rect.bottom + d, 10f * d, 10f * d, fill)
        fill.color = p.key; canvas.drawRoundRect(rect, 10f * d, 10f * d, fill)
        text.color = p.label; text.textSize = h * 0.55f
        canvas.drawText(pk.def.label, rect.centerX(), rect.centerY() + text.textSize * 0.35f, text)
    }

    private fun drawPopup(canvas: Canvas, pop: GestureOutput.PopupOpen, p: Palette) {
        val a = pop.anchor
        rect.set(a.left * d, a.top * d, a.right * d, a.bottom * d)
        fill.color = p.divider; canvas.drawRoundRect(rect.left, rect.top + d, rect.right, rect.bottom + d, 9f * d, 9f * d, fill)
        fill.color = p.key; canvas.drawRoundRect(rect, 9f * d, 9f * d, fill)
        val iw = pop.itemWidthDp * d
        text.textSize = (a.height * d) * 0.46f
        for ((i, item) in pop.items.withIndex()) {
            val sel = i == popupSel
            if (sel) { fill.color = p.accent; canvas.drawRoundRect(rect.left + i * iw + 2f * d, rect.top + 2f * d, rect.left + (i + 1) * iw - 2f * d, rect.bottom - 2f * d, 7f * d, 7f * d, fill) }
            text.color = if (sel) p.onAccent else p.label
            canvas.drawText(fit(item, iw - 4f * d, text), rect.left + i * iw + iw / 2, rect.centerY() + text.textSize * 0.35f, text)
        }
    }

    private fun fit(s: String, maxWidth: Float, paint: Paint): String {
        if (paint.measureText(s) <= maxWidth) return s
        val original = paint.textSize
        while (paint.textSize > original * 0.6f && paint.measureText(s) > maxWidth) paint.textSize *= 0.92f
        return if (paint.measureText(s) <= maxWidth) s else s.take(max(1, (s.length * maxWidth / paint.measureText(s)).toInt()))
    }

    // ---- touch ---------------------------------------------------------------------------------------------------------

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val lay = layout ?: return false
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val i = e.actionIndex; val id = e.getPointerId(i)
                val x = e.getX(i) / d; val y = e.getY(i) / d
                if (y < lay.stripHeightDp) {
                    stripPointer = id; stripDownIndex = if (strip.isEmpty() && x > width / d - MIC_WIDTH_DP) MIC_INDEX else stripIndexAt(x); return true
                }
                parent?.requestDisallowInterceptTouchEvent(true)
                val c = KeyGestureController({ layout!! }, { listener?.modeLabels().orEmpty() }, gestureConfig)
                controllers.put(id, c)
                LayoutEngine.hitTest(lay, x, y)?.let { pressed.put(id, it) }
                dispatch(c.down(x, y, e.eventTime))
                removeCallbacks(ticker); post(ticker)
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> {
                for (i in 0 until e.pointerCount) {
                    val id = e.getPointerId(i)
                    controllers.get(id)?.let { c ->
                        val x = e.getX(i) / d; val y = e.getY(i) / d
                        LayoutEngine.hitTest(lay, x, y)?.let { pressed.put(id, it) }
                        dispatch(c.move(x, y, e.eventTime))
                    }
                }
                invalidate()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val i = e.actionIndex; val id = e.getPointerId(i)
                val x = e.getX(i) / d; val y = e.getY(i) / d
                if (id == stripPointer) {
                    if (y < lay.stripHeightDp && stripDownIndex == MIC_INDEX && x > width / d - MIC_WIDTH_DP) listener?.onOutputs(listOf(GestureOutput.Press(KeyAction.Voice)))
                    else if (y < lay.stripHeightDp && stripIndexAt(x) == stripDownIndex && stripDownIndex >= 0) strip.getOrNull(stripDownIndex)?.let { listener?.onStripPick(it) }
                    stripPointer = -1; stripDownIndex = -1
                } else {
                    controllers.get(id)?.let { dispatch(it.up(x, y, e.eventTime)) }
                    controllers.remove(id); pressed.remove(id)
                }
                invalidate()
            }
            MotionEvent.ACTION_CANCEL -> {
                for (i in 0 until controllers.size()) dispatch(controllers.valueAt(i).cancel())
                controllers.clear(); pressed.clear(); stripPointer = -1; preview = null; popup = null
                invalidate()
            }
        }
        return true
    }

    private companion object { const val MIC_WIDTH_DP = 52f; const val MIC_INDEX = -2 }

    private fun stripIndexAt(xDp: Float): Int {
        val n = min(strip.size, 4); if (n == 0) return -1
        return (xDp / (width / d / n)).toInt().coerceIn(0, n - 1)
    }

    private fun dispatch(outs: List<GestureOutput>) {
        if (outs.isEmpty()) return
        val forward = ArrayList<GestureOutput>(2)
        for (o in outs) when (o) {
            is GestureOutput.Preview -> preview = o.key
            is GestureOutput.PopupOpen -> { popup = o; popupSel = o.selected }
            is GestureOutput.PopupMove -> popupSel = o.selected
            is GestureOutput.PopupClose -> popup = null
            else -> forward += o
        }
        if (forward.isNotEmpty()) listener?.onOutputs(forward)
        invalidate()
    }

    // ---- accessibility (TalkBack explores keys as virtual views) ------------------------------------------------

    private fun a11yHelper() = object : ExploreByTouchHelper(this) {
        private val stripBase = 10_000
        private val MIC_ID = 20_000
        override fun getVirtualViewAt(x: Float, y: Float): Int {
            val lay = layout ?: return INVALID_ID
            val xd = x / d; val yd = y / d
            if (yd < lay.stripHeightDp) {
                if (strip.isEmpty()) return if (xd > width / d - MIC_WIDTH_DP) MIC_ID else INVALID_ID
                return stripIndexAt(xd).takeIf { it >= 0 }?.let { stripBase + it } ?: INVALID_ID
            }
            val k = lay.keys.indexOfFirst { it.rect.contains(xd, yd) }
            return if (k >= 0) k else INVALID_ID
        }

        override fun getVisibleVirtualViews(ids: MutableList<Int>) {
            val lay = layout ?: return
            for (i in 0 until min(strip.size, 4)) ids.add(stripBase + i)
            if (strip.isEmpty()) ids.add(MIC_ID)
            for (i in lay.keys.indices) ids.add(i)
        }

        override fun onPopulateNodeForVirtualView(id: Int, node: AccessibilityNodeInfoCompat) {
            val lay = layout
            if (lay == null) { node.contentDescription = ""; node.setBoundsInParent(android.graphics.Rect(0, 0, 1, 1)); return }
            if (id == MIC_ID) {
                node.contentDescription = "Voice typing"
                node.setBoundsInParent(android.graphics.Rect((width - MIC_WIDTH_DP * d).toInt(), 0, width, (lay.stripHeightDp * d).toInt()))
            } else if (id >= stripBase) {
                val item = strip.getOrNull(id - stripBase)
                val n = min(strip.size, 4).coerceAtLeast(1)
                val slot = (width / n.toFloat()).toInt()
                node.contentDescription = item?.let { "Suggestion: ${it.text}" } ?: ""
                node.setBoundsInParent(android.graphics.Rect(slot * (id - stripBase), 0, slot * (id - stripBase + 1), (lay.stripHeightDp * d).toInt()))
            } else {
                val pk = lay.keys[id]
                node.contentDescription = pk.def.a11yLabel
                node.setBoundsInParent(android.graphics.Rect((pk.rect.left * d).toInt(), (pk.rect.top * d).toInt(), (pk.rect.right * d).toInt(), (pk.rect.bottom * d).toInt()))
            }
            node.className = "android.widget.Button"
            node.addAction(AccessibilityNodeInfoCompat.AccessibilityActionCompat.ACTION_CLICK)
        }

        override fun onPerformActionForVirtualView(id: Int, action: Int, args: android.os.Bundle?): Boolean {
            if (action != AccessibilityNodeInfoCompat.ACTION_CLICK) return false
            if (id == MIC_ID) listener?.onOutputs(listOf(GestureOutput.Press(KeyAction.Voice)))
            else if (id >= stripBase) strip.getOrNull(id - stripBase)?.let { listener?.onStripPick(it) }
            else layout?.keys?.getOrNull(id)?.let { listener?.onOutputs(listOf(GestureOutput.Press(it.def.action))) }
            return true
        }
    }.also { a11y = it }

    private lateinit var a11y: ExploreByTouchHelper
    override fun dispatchHoverEvent(event: MotionEvent): Boolean = a11y.dispatchHoverEvent(event) || super.dispatchHoverEvent(event)
}
