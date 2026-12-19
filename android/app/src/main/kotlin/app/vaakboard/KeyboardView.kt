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
import app.vaakboard.core.layout.Panel
import app.vaakboard.core.layout.PlacedKey
import app.vaakboard.core.session.StripItem
import app.vaakboard.core.session.StripKind
import app.vaakboard.core.theme.Palette
import app.vaakboard.core.theme.Themes
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Draws the suggestion strip and keys from the core's [ComputedLayout] and forwards touches to one
 * [KeyGestureController] per finger. It contains no typing logic.
 *
 * Suggestion strip: scrollable chips (as many as there are), a clipboard button on the left, and on the right a mic
 * (when there is nothing to suggest) or a ⌄ that opens a dropdown listing every suggestion.
 * Plain Canvas drawing: no animations, no allocation of objects per frame beyond a few rectangles.
 */
class KeyboardView(context: Context) : View(context) {

    interface Listener {
        fun onOutputs(outputs: List<GestureOutput>)
        fun onStripPick(item: StripItem)
        fun modeLabels(): List<String>
        /** A finger touched a key: haptics and sound fire now, not when it lifts — the first 50 ms decide how responsive a keyboard feels. */
        fun onKeyDown(key: app.vaakboard.core.layout.KeyDef)
        fun onViewWidth(widthDp: Float)
        /** A language pill in the idle strip was tapped: [index] into [modePills]. */
        fun onModePill(index: Int)
    }

    var listener: Listener? = null
    var palette: Palette = Themes.light
        set(v) { field = v; invalidate() }
    var layout: ComputedLayout? = null
        set(v) { field = v; requestLayout(); invalidate(); a11y.invalidateRoot() }
    var strip: List<StripItem> = emptyList()
        set(v) {
            if (v == field) return                                   // identical strip: nothing to redraw, nothing to announce, no scroll reset
            val sameLead = v.firstOrNull()?.text == field.firstOrNull()?.text
            field = v
            if (!sameLead) { stripScroll = 0f; dropScroll = 0f }
            if (v.size < 2) dropdownOpen = false
            invalidate(); a11y.invalidateRoot()
        }
    var tip: String? = null
    /** Language pills shown in the strip when there is nothing to suggest (संस्कृतम् · हिन्दी · English · IAST · देवनागरी). */
    var modePills: List<String> = emptyList()
        set(v) { if (v != field) { field = v; invalidate(); a11y.invalidateRoot() } }
    var activePill = -1
        set(v) { if (v != field) { field = v; invalidate(); a11y.invalidateRoot() } }
    private val pillsShown get() = strip.isEmpty() && tip == null && modePills.size > 1
    var keyPreview = true
    var shiftMode = 0                       // 0 off, 1 once, 2 lock
    var gestureConfig = GestureConfig()
    var dropdownOpen = false
        set(v) { field = v; dropScroll = 0f; invalidate() }

    private val d = resources.displayMetrics.density
    private val sp = resources.displayMetrics.scaledDensity
    private val controllers = SparseArray<KeyGestureController>()
    private val pressed = SparseArray<PlacedKey>()
    private var preview: PlacedKey? = null
    private var popup: GestureOutput.PopupOpen? = null
    private var popupSel = 0

    // strip / dropdown interaction
    private var panelPointer = -1
    private var panelDownX = 0f
    private var panelDownY = 0f
    private var panelLastX = 0f
    private var panelLastY = 0f
    private var panelScrolled = false
    private var panelTarget = NONE
    private var stripScroll = 0f
    private var dropScroll = 0f
    private val chipRects = ArrayList<RectF>()          // pooled: grown once, reused every frame
    private var chipCount = 0
    private fun nextChipRect(src: RectF): RectF {
        val r = if (chipCount < chipRects.size) chipRects[chipCount] else RectF().also { chipRects.add(it) }
        r.set(src); chipCount++; return r
    }
    private var stripContent = 0f
    private var dropContent = 0f

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val small = Paint(Paint.ANTI_ALIAS_FLAG)
    private val icon = Paint(Paint.ANTI_ALIAS_FLAG)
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

    private lateinit var a11y: ExploreByTouchHelper

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
        ViewCompat.setAccessibilityDelegate(this, a11yHelper())
    }

    // ---- measuring & drawing ---------------------------------------------------------------------------------------

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val w = MeasureSpec.getSize(widthSpec)
        setMeasuredDimension(w, ((layout?.heightDp ?: 200f) * d).toInt())
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w != oldw && w > 0) listener?.onViewWidth(w / d)
    }

    override fun onDraw(canvas: Canvas) {
        val lay = layout ?: return
        val p = palette
        canvas.drawColor(p.background)
        if (dropdownOpen) { drawDropdown(canvas, lay, p) } else {
            for (pk in lay.keys) drawKey(canvas, pk, lay, p)
            popup?.let { drawPopup(canvas, it, p) }
            if (keyPreview) preview?.let { drawPreview(canvas, it, p) }
        }
        drawStrip(canvas, lay, p)
    }

    private fun drawKey(canvas: Canvas, pk: PlacedKey, lay: ComputedLayout, p: Palette) {
        val k = pk.def
        val isPressed = (0 until pressed.size()).any { pressed.valueAt(it) === pk }
        rect.set(pk.rect.left * d, pk.rect.top * d, pk.rect.right * d, pk.rect.bottom * d)
        val corner = min(rect.width(), rect.height()) * 0.22f
        fill.color = p.divider                                           // 1.5 dp lower edge: tactile depth, no gradient
        canvas.drawRoundRect(rect.left, rect.top + 1.5f * d, rect.right, rect.bottom + 1.5f * d, corner, corner, fill)
        fill.color = when {
            k.style == KeyStyle.PRIMARY_ACTION -> if (isPressed) p.keyPressed else p.accent
            isPressed -> p.keyPressed
            k.style == KeyStyle.FUNCTION -> p.functionKey
            else -> p.key
        }
        canvas.drawRoundRect(rect, corner, corner, fill)

        val ink = if (k.style == KeyStyle.PRIMARY_ACTION && !isPressed) p.onAccent else p.label
        val iconId = when {
            k.id == "bksp" -> "backspace"
            k.id == "shift" -> "shift"
            k.id == "enter" && k.label == "↵" -> "enter"
            k.id == "emoji" -> "emoji"
            else -> null
        }
        if (iconId != null) {
            icon.color = ink
            Icons.draw(canvas, iconId, rect.centerX(), rect.centerY(), min(rect.height(), rect.width()) * 0.25f, icon, active = shiftMode != 0)
            if (iconId == "shift" && shiftMode == 2) { fill.color = ink; canvas.drawRect(rect.centerX() - rect.width() * 0.18f, rect.bottom - rect.height() * 0.2f, rect.centerX() + rect.width() * 0.18f, rect.bottom - rect.height() * 0.2f + 2f * d, fill) }
            return
        }
        val rowPx = rect.height()
        val isLetter = k.style == KeyStyle.LETTER
        text.typeface = if (k.style == KeyStyle.PRIMARY_ACTION) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        text.color = if (k.style == KeyStyle.SPACE) p.secondaryLabel else ink
        text.textSize = when {
            k.style == KeyStyle.SPACE -> rowPx * 0.27f
            isLetter && k.label.length == 1 -> rowPx * 0.50f
            isLetter -> rowPx * 0.40f
            k.label.length > 2 -> rowPx * 0.28f
            else -> rowPx * 0.38f
        }
        drawFitted(canvas, k.label, rect.centerX(), rect.centerY() + text.textSize * 0.36f, rect.width() * 0.88f, text)
        small.textSize = rowPx * 0.22f; small.color = p.secondaryLabel
        k.hint?.let { small.textAlign = Paint.Align.RIGHT; canvas.drawText(it, rect.right - 5f * d, rect.top + small.textSize + 3f * d, small) }
        k.subHint?.let { small.textAlign = Paint.Align.LEFT; small.alpha = 190; canvas.drawText(it, rect.left + 5f * d, rect.top + small.textSize + 3f * d, small); small.alpha = 255 }
    }

    // ---- strip --------------------------------------------------------------------------------------------------------

    private val btnW get() = 46f * d

    private fun drawStrip(canvas: Canvas, lay: ComputedLayout, p: Palette) {
        val h = lay.stripHeightDp * d
        fill.color = p.stripBackground
        canvas.drawRect(0f, 0f, width.toFloat(), h, fill)
        fill.color = p.divider; canvas.drawRect(0f, h - d, width.toFloat(), h, fill)

        // left: clipboard
        icon.color = p.secondaryLabel
        Icons.draw(canvas, "clipboard", btnW / 2f, h / 2f, h * 0.2f, icon)
        // right: mic when idle, dropdown toggle when there are suggestions
        val items = strip
        if (items.isEmpty()) Icons.draw(canvas, "mic", width - btnW / 2f, h / 2f, h * 0.22f, icon.also { it.color = p.label })
        else if (items.size > 1) { icon.color = p.secondaryLabel; Icons.draw(canvas, if (dropdownOpen) "chevron_up" else "chevron_down", width - btnW / 2f, h / 2f, h * 0.17f, icon) }

        val regionL = btnW; val regionR = width - btnW
        if (pillsShown) { drawPills(canvas, h, regionL, regionR, p); return }
        if (items.isEmpty()) {
            tip?.let { text.color = p.secondaryLabel; text.typeface = Typeface.DEFAULT; text.textSize = min(h * 0.34f, 15f * sp); drawFitted(canvas, it, width / 2f, h / 2f + text.textSize * 0.35f, regionR - regionL - 8f * d, text) }
            chipCount = 0; return
        }
        if (dropdownOpen) return                                          // chips are shown in the dropdown instead
        canvas.save(); canvas.clipRect(regionL, 0f, regionR, h)
        chipCount = 0
        text.textSize = min(h * 0.37f, 17f * sp)
        val chipH = h - 12f * d
        var x = regionL + 4f * d - stripScroll
        for ((i, it) in items.withIndex()) {
            text.typeface = if (it.isDefault) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            val label = ellipsize(it.text, 190f * d, text)
            val w = max(46f * d, text.measureText(label) + 26f * d)
            rect.set(x, 6f * d, x + w, 6f * d + chipH)
            nextChipRect(rect)
            drawChip(canvas, rect, label, it, p)
            x += w + 6f * d
        }
        stripContent = x + stripScroll - regionL
        canvas.restore()
        // soft edge hint that more suggestions are off-screen
        if (stripContent > regionR - regionL + stripScroll + 1f) { fill.color = p.stripBackground; fill.alpha = 200; canvas.drawRect(regionR - 14f * d, 0f, regionR, h - d, fill); fill.alpha = 255 }
    }

    /** The language pills: the active mode filled terracotta, the others outlined, all evenly spread across the strip. */
    private fun drawPills(canvas: Canvas, h: Float, regionL: Float, regionR: Float, p: Palette) {
        chipCount = 0
        val gap = 6f * d
        val pillH = h - 14f * d
        val w = (regionR - regionL - gap * (modePills.size + 1)) / modePills.size
        text.textSize = min(h * 0.33f, 15f * sp)
        for ((i, label) in modePills.withIndex()) {
            val x = regionL + gap + i * (w + gap)
            rect.set(x, 7f * d, x + w, 7f * d + pillH)
            nextChipRect(rect)
            val active = i == activePill
            val r = pillH / 2f
            if (active) { fill.color = p.accent; canvas.drawRoundRect(rect, r, r, fill) }
            else {
                fill.color = p.key; canvas.drawRoundRect(rect, r, r, fill)
                fill.style = Paint.Style.STROKE; fill.strokeWidth = 1f * d; fill.color = p.divider
                canvas.drawRoundRect(rect, r, r, fill); fill.style = Paint.Style.FILL
            }
            text.color = if (active) p.onAccent else p.label
            text.typeface = if (active) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            drawFitted(canvas, label, rect.centerX(), rect.centerY() + text.textSize * 0.35f, w - 8f * d, text)
        }
    }

    private fun drawChip(canvas: Canvas, r: RectF, label: String, item: StripItem, p: Palette) {
        val corner = r.height() / 2f
        fill.color = if (item.isDefault) p.accent else p.key
        if (item.isDefault) fill.alpha = 46
        canvas.drawRoundRect(r, corner, corner, fill); fill.alpha = 255
        if (!item.isDefault) { fill.color = p.divider; canvas.drawRoundRect(r.left, r.bottom - 1.2f * d, r.right, r.bottom + 0.3f * d, corner, corner, fill) }
        text.color = when {
            item.isDefault -> p.label
            item.kind == StripKind.COMPLETION || item.kind == StripKind.PREDICTION -> p.label
            else -> p.label
        }
        text.typeface = if (item.isDefault) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        canvas.drawText(label, r.centerX(), r.centerY() + text.textSize * 0.35f, text)
    }

    private fun drawDropdown(canvas: Canvas, lay: ComputedLayout, p: Palette) {
        val top = lay.stripHeightDp * d
        fill.color = p.background; canvas.drawRect(0f, top, width.toFloat(), height.toFloat(), fill)
        canvas.save(); canvas.clipRect(0f, top, width.toFloat(), height.toFloat())
        chipCount = 0
        text.textSize = min(lay.stripHeightDp * d * 0.37f, 17f * sp)
        val chipH = lay.stripHeightDp * d - 12f * d
        var x = 10f * d; var y = top + 10f * d - dropScroll
        for (it in strip) {
            text.typeface = if (it.isDefault) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            val label = ellipsize(it.text, width - 40f * d, text)
            val w = max(52f * d, text.measureText(label) + 28f * d)
            if (x + w > width - 10f * d) { x = 10f * d; y += chipH + 8f * d }
            rect.set(x, y, x + w, y + chipH)
            nextChipRect(rect)
            drawChip(canvas, rect, label, it, p)
            x += w + 8f * d
        }
        dropContent = y + chipH + dropScroll - top + 10f * d
        canvas.restore()
    }

    // ---- remaining drawing ----------------------------------------------------------------------------------------------

    private fun drawPreview(canvas: Canvas, pk: PlacedKey, p: Palette) {
        if (pk.def.action !is KeyAction.Text) return
        val w = pk.rect.width * d * 1.4f
        val h = pk.rect.height * d * 1.3f
        val cx = pk.rect.centerX * d
        val left = (cx - w / 2).coerceIn(0f, width - w)
        val top = max(0f, pk.rect.top * d - h - 4f * d)
        rect.set(left, top, left + w, top + h)
        fill.color = p.divider; canvas.drawRoundRect(rect.left, rect.top + 2f * d, rect.right, rect.bottom + 2f * d, 12f * d, 12f * d, fill)
        fill.color = p.key; canvas.drawRoundRect(rect, 12f * d, 12f * d, fill)
        text.color = p.label; text.textSize = h * 0.55f; text.typeface = Typeface.DEFAULT
        canvas.drawText(pk.def.label, rect.centerX(), rect.centerY() + text.textSize * 0.35f, text)
    }

    private fun drawPopup(canvas: Canvas, pop: GestureOutput.PopupOpen, p: Palette) {
        val a = pop.anchor
        rect.set(a.left * d, a.top * d, a.right * d, a.bottom * d)
        fill.color = p.divider; canvas.drawRoundRect(rect.left, rect.top + 2f * d, rect.right, rect.bottom + 2f * d, 12f * d, 12f * d, fill)
        fill.color = p.key; canvas.drawRoundRect(rect, 12f * d, 12f * d, fill)
        val iw = pop.itemWidthDp * d
        text.textSize = (a.height * d) * 0.5f; text.typeface = Typeface.DEFAULT
        for ((i, item) in pop.items.withIndex()) {
            val sel = i == popupSel
            if (sel) { fill.color = p.accent; canvas.drawRoundRect(rect.left + i * iw + 3f * d, rect.top + 3f * d, rect.left + (i + 1) * iw - 3f * d, rect.bottom - 3f * d, 9f * d, 9f * d, fill) }
            text.color = if (sel) p.onAccent else p.label
            drawFitted(canvas, item, rect.left + i * iw + iw / 2, rect.centerY() + text.textSize * 0.35f, iw - 4f * d, text)
        }
    }

    /** Text that fits [maxWidth] at the paint's current size, cut with an ellipsis. Never changes the paint. */
    private fun ellipsize(s: String, maxWidth: Float, paint: Paint): String {
        if (paint.measureText(s) <= maxWidth) return s
        var n = s.length
        val dots = paint.measureText("…")
        while (n > 1 && paint.measureText(s, 0, n) + dots > maxWidth) n--
        return s.take(n) + "…"
    }

    /** Draws [s] centred, shrinking it up to 30 % to fit [maxWidth] (then ellipsizing), and restores the paint's size afterwards. */
    private fun drawFitted(canvas: Canvas, s: String, cx: Float, baseline: Float, maxWidth: Float, paint: Paint) {
        val original = paint.textSize
        while (paint.textSize > original * 0.7f && paint.measureText(s) > maxWidth) paint.textSize *= 0.93f
        canvas.drawText(ellipsize(s, maxWidth, paint), cx, baseline - (original - paint.textSize) * 0.36f, paint)
        paint.textSize = original
    }

    // ---- touch ---------------------------------------------------------------------------------------------------------------

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val lay = layout ?: return false
        val stripH = lay.stripHeightDp * d
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val i = e.actionIndex; val id = e.getPointerId(i)
                val x = e.getX(i); val y = e.getY(i)
                if (y < stripH || dropdownOpen) {
                    panelPointer = id; panelDownX = x; panelDownY = y; panelLastX = x; panelLastY = y; panelScrolled = false
                    panelTarget = targetAt(x, y, stripH); return true
                }
                parent?.requestDisallowInterceptTouchEvent(true)
                val c = KeyGestureController({ layout!! }, { listener?.modeLabels().orEmpty() }, gestureConfig)
                controllers.put(id, c)
                val xd = x / d; val yd = y / d
                LayoutEngine.hitTest(lay, xd, yd)?.let { pressed.put(id, it); listener?.onKeyDown(it.def) }
                dispatch(c.down(xd, yd, e.eventTime))
                removeCallbacks(ticker); post(ticker)
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> {
                for (i in 0 until e.pointerCount) {
                    val id = e.getPointerId(i)
                    if (id == panelPointer) { panelMove(e.getX(i), e.getY(i), stripH); continue }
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
                if (id == panelPointer) {
                    if (!panelScrolled && panelTarget != NONE && targetAt(e.getX(i), e.getY(i), stripH) == panelTarget) activate(panelTarget)
                    panelPointer = -1; panelTarget = NONE
                } else {
                    val x = e.getX(i) / d; val y = e.getY(i) / d
                    controllers.get(id)?.let { dispatch(it.up(x, y, e.eventTime)) }
                    controllers.remove(id); pressed.remove(id)
                }
                invalidate()
            }
            MotionEvent.ACTION_CANCEL -> {
                for (i in 0 until controllers.size()) dispatch(controllers.valueAt(i).cancel())
                controllers.clear(); pressed.clear(); panelPointer = -1; preview = null; popup = null
                invalidate()
            }
        }
        return true
    }

    private fun panelMove(x: Float, y: Float, stripH: Float) {
        if (!panelScrolled && (abs(x - panelDownX) > 10f * d || abs(y - panelDownY) > 10f * d)) panelScrolled = true
        if (!panelScrolled) return
        if (dropdownOpen && panelDownY >= stripH) {
            dropScroll = (dropScroll - (y - panelLastY)).coerceIn(0f, max(0f, dropContent - (height - stripH)))
        } else if (!dropdownOpen) {
            val region = width - 2 * btnW
            stripScroll = (stripScroll - (x - panelLastX)).coerceIn(0f, max(0f, stripContent - region))
        }
        panelLastX = x; panelLastY = y; invalidate()
    }

    /** Which strip/dropdown element is under (x, y): a chip index, LEFT_BTN, RIGHT_BTN, or NONE. */
    private fun targetAt(x: Float, y: Float, stripH: Float): Int {
        if (y < stripH) {
            if (x < btnW) return LEFT_BTN
            if (x > width - btnW) return RIGHT_BTN
            if (dropdownOpen) return NONE
        }
        val n = if (pillsShown) minOf(chipCount, modePills.size) else minOf(chipCount, strip.size)
        for (i in 0 until n) if (chipRects[i].contains(x, y)) return i
        return NONE
    }

    private fun activate(target: Int) {
        when (target) {
            LEFT_BTN -> listener?.onOutputs(listOf(GestureOutput.Press(KeyAction.GoPanel(Panel.CLIPBOARD))))
            RIGHT_BTN -> if (strip.isEmpty()) listener?.onOutputs(listOf(GestureOutput.Press(KeyAction.Voice))) else if (strip.size > 1) dropdownOpen = !dropdownOpen
            else -> if (pillsShown) listener?.onModePill(target) else strip.getOrNull(target)?.let { dropdownOpen = false; listener?.onStripPick(it) }
        }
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

    // ---- accessibility (TalkBack explores keys as virtual views) ------------------------------------------------------------

    private fun a11yHelper() = object : ExploreByTouchHelper(this) {
        private val chipBase = 10_000
        private val rightId = 20_000
        private val leftId = 20_001

        override fun getVirtualViewAt(x: Float, y: Float): Int {
            val lay = layout ?: return INVALID_ID
            val sh = lay.stripHeightDp * d
            if (y < sh) {
                return when (val t = targetAt(x, y, sh)) {
                    LEFT_BTN -> leftId; RIGHT_BTN -> rightId; NONE -> INVALID_ID; else -> chipBase + t
                }
            }
            if (dropdownOpen) return targetAt(x, y, sh).takeIf { it >= 0 }?.let { chipBase + it } ?: INVALID_ID
            val k = lay.keys.indexOfFirst { it.rect.contains(x / d, y / d) }
            return if (k >= 0) k else INVALID_ID
        }

        override fun getVisibleVirtualViews(ids: MutableList<Int>) {
            val lay = layout ?: return
            ids.add(leftId); ids.add(rightId)
            for (i in 0 until minOf(chipCount, if (pillsShown) modePills.size else strip.size)) ids.add(chipBase + i)
            if (!dropdownOpen) for (i in lay.keys.indices) ids.add(i)
        }

        override fun onPopulateNodeForVirtualView(id: Int, node: AccessibilityNodeInfoCompat) {
            val lay = layout
            if (lay == null) { node.contentDescription = ""; node.setBoundsInParent(android.graphics.Rect(0, 0, 1, 1)); return }
            val sh = (lay.stripHeightDp * d).toInt()
            when {
                id == leftId -> { node.contentDescription = "Clipboard"; node.setBoundsInParent(android.graphics.Rect(0, 0, btnW.toInt(), sh)) }
                id == rightId -> {
                    node.contentDescription = if (strip.isEmpty()) "Voice typing" else if (dropdownOpen) "Hide all suggestions" else "Show all suggestions"
                    node.setBoundsInParent(android.graphics.Rect((width - btnW).toInt(), 0, width, sh))
                }
                id >= chipBase -> {
                    val i = id - chipBase
                    node.contentDescription = if (pillsShown) modePills.getOrNull(i)?.let { "Language: $it" + if (i == activePill) ", selected" else "" } ?: ""
                        else strip.getOrNull(i)?.let { if (it.kind == StripKind.SANDHI) "Join with sandhi: ${it.text}" else "Suggestion: ${it.text}" } ?: ""
                    val r = if (i < chipCount) chipRects[i] else null
                    if (r != null) node.setBoundsInParent(android.graphics.Rect(r.left.toInt(), r.top.toInt(), r.right.toInt(), r.bottom.toInt()))
                    else node.setBoundsInParent(android.graphics.Rect(0, 0, 1, 1))
                }
                else -> {
                    val pk = lay.keys[id]
                    node.contentDescription = pk.def.a11yLabel
                    node.setBoundsInParent(android.graphics.Rect((pk.rect.left * d).toInt(), (pk.rect.top * d).toInt(), (pk.rect.right * d).toInt(), (pk.rect.bottom * d).toInt()))
                }
            }
            node.className = "android.widget.Button"
            node.addAction(AccessibilityNodeInfoCompat.AccessibilityActionCompat.ACTION_CLICK)
        }

        override fun onPerformActionForVirtualView(id: Int, action: Int, args: android.os.Bundle?): Boolean {
            if (action != AccessibilityNodeInfoCompat.ACTION_CLICK) return false
            when {
                id == leftId -> activate(LEFT_BTN)
                id == rightId -> activate(RIGHT_BTN)
                id >= chipBase -> activate(id - chipBase)
                else -> layout?.keys?.getOrNull(id)?.let { listener?.onOutputs(listOf(GestureOutput.Press(it.def.action))) }
            }
            return true
        }
    }.also { a11y = it }

    override fun onDetachedFromWindow() {
        removeCallbacks(ticker)
        controllers.clear(); pressed.clear(); panelPointer = -1; preview = null; popup = null
        super.onDetachedFromWindow()
    }

    override fun dispatchHoverEvent(event: MotionEvent): Boolean = a11y.dispatchHoverEvent(event) || super.dispatchHoverEvent(event)

    private companion object {
        const val NONE = -1
        const val LEFT_BTN = -10
        const val RIGHT_BTN = -11
    }
}
