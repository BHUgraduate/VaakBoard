package app.vaakboard.core.gesture

import app.vaakboard.core.layout.*
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

data class GestureConfig(
    val longPressMs: Long = 360,
    val repeatDelayMs: Long = 400,
    val repeatIntervalMs: Long = 55,
    /** After this many single-character repeats, Backspace starts deleting whole words. */
    val repeatsBeforeWordDelete: Int = 14,
    val tapSlopDp: Float = 10f,
    val cursorStartDp: Float = 12f,
    val cursorStepDp: Float = 13f,
    val deleteWordSwipeDp: Float = 48f,
    val modeSwipeDp: Float = 40f,
    val popupItemWidthDp: Float = 40f,
)

/** What the view should do. The controller never touches the editor; the shell maps these onto InputSession. */
sealed interface GestureOutput {
    /** Magnifier bubble over [key]; null hides it. */
    data class Preview(val key: PlacedKey?) : GestureOutput
    data class PopupOpen(val items: List<String>, val selected: Int, val anchor: Rect, val itemWidthDp: Float) : GestureOutput
    data class PopupMove(val selected: Int) : GestureOutput
    data object PopupClose : GestureOutput
    data class Press(val action: KeyAction) : GestureOutput
    data class CursorMove(val delta: Int) : GestureOutput
    data object DeleteWord : GestureOutput
    /** +1 / -1: swipe on the language key. */
    data class ModeStep(val direction: Int) : GestureOutput
    /** Index chosen from the long-press language menu. */
    data class ModeChosen(val index: Int) : GestureOutput
}

/**
 * One finger's journey over the keyboard. Create one per pointer id so two-thumb typing never interferes.
 * Time is injected: the shell calls [tick] from its timer (use [nextWakeupMs] to schedule it), tests use a fake clock.
 */
class KeyGestureController(
    private val layout: () -> ComputedLayout,
    private val modeLabels: () -> List<String> = { emptyList() },
    private val config: GestureConfig = GestureConfig(),
) {
    private enum class S { IDLE, PRESSED, POPUP, MODE_MENU, CURSOR, REPEATING, SWIPED }

    private var state = S.IDLE
    private var key: PlacedKey? = null
    private var downX = 0f
    private var downT = 0L
    private var lastX = 0f
    private var popupLeft = 0f
    private var popupItemW = 40f
    private var popupItems: List<String> = emptyList()
    private var popupSel = 0
    private var repeats = 0
    private var nextRepeatAt = 0L

    val isActive get() = state != S.IDLE

    fun down(x: Float, y: Float, t: Long): List<GestureOutput> {
        cancelSilently()
        val k = LayoutEngine.hitTest(layout(), x, y) ?: return emptyList()
        key = k; downX = x; lastX = x; downT = t; state = S.PRESSED
        return if (showsPreview(k)) listOf(GestureOutput.Preview(k)) else emptyList()
    }

    fun move(x: Float, y: Float, t: Long): List<GestureOutput> {
        val k = key ?: return emptyList()
        val out = ArrayList<GestureOutput>()
        when (state) {
            S.PRESSED -> {
                val dx = x - downX
                when {
                    k.def.action is KeyAction.Space && abs(dx) > config.cursorStartDp -> {
                        state = S.CURSOR; lastX = downX
                        while (abs(x - lastX) >= config.cursorStepDp) {
                            val dir = if (x > lastX) 1 else -1
                            out += GestureOutput.CursorMove(dir); lastX += dir * config.cursorStepDp
                        }
                    }
                    k.def.action is KeyAction.Backspace && dx < -config.deleteWordSwipeDp -> {
                        state = S.SWIPED; downX = x; out += GestureOutput.DeleteWord
                    }
                    k.def.action is KeyAction.ModeSwitch && abs(dx) > config.modeSwipeDp -> {
                        state = S.SWIPED; out += GestureOutput.ModeStep(if (dx > 0) 1 else -1)
                    }
                    showsPreview(k) && !k.rect.contains(x, y) -> {
                        // sliding off the key to correct a mistouch: follow the finger to the key it ends on
                        val nk = LayoutEngine.hitTest(layout(), x, y)
                        if (nk != null && nk !== k) { key = nk; downT = t; out += GestureOutput.Preview(if (showsPreview(nk)) nk else null) }
                    }
                }
            }
            S.CURSOR -> {
                while (abs(x - lastX) >= config.cursorStepDp) {
                    val dir = if (x > lastX) 1 else -1
                    out += GestureOutput.CursorMove(dir); lastX += dir * config.cursorStepDp
                }
            }
            S.SWIPED -> if (k.def.action is KeyAction.Backspace && x - downX < -config.deleteWordSwipeDp) {
                out += GestureOutput.DeleteWord; downX = x            // keep sliding left → keep deleting words
            }
            S.POPUP, S.MODE_MENU -> {
                val sel = ((x - popupLeft) / popupItemW).let { floor(it).toInt() }.coerceIn(0, popupItems.size - 1)
                if (sel != popupSel) { popupSel = sel; out += GestureOutput.PopupMove(sel) }
            }
            else -> {}
        }
        return out
    }

    fun up(x: Float, y: Float, t: Long): List<GestureOutput> {
        val k = key
        val out = ArrayList<GestureOutput>()
        if (k != null) when (state) {
            S.PRESSED -> {
                out += GestureOutput.Press(k.def.action)
                if (showsPreview(k)) out += GestureOutput.Preview(null)
            }
            S.POPUP -> {
                out += GestureOutput.Press(KeyAction.Text(popupItems[popupSel])); out += GestureOutput.PopupClose
            }
            S.MODE_MENU -> { out += GestureOutput.ModeChosen(popupSel); out += GestureOutput.PopupClose }
            else -> {}
        }
        reset()
        return out
    }

    fun cancel(): List<GestureOutput> {
        val out = ArrayList<GestureOutput>()
        if (state == S.POPUP || state == S.MODE_MENU) out += GestureOutput.PopupClose
        if (key?.let(::showsPreview) == true) out += GestureOutput.Preview(null)
        reset()
        return out
    }

    /** Time-driven transitions: long-press and key repeat. */
    fun tick(t: Long): List<GestureOutput> {
        val k = key ?: return emptyList()
        val out = ArrayList<GestureOutput>()
        when (state) {
            S.PRESSED -> {
                if (t - downT >= config.longPressMs) {
                    when {
                        k.def.action is KeyAction.Backspace -> {
                            if (t - downT >= config.repeatDelayMs) { state = S.REPEATING; nextRepeatAt = t; out += repeatBackspace(t) }
                        }
                        k.def.action is KeyAction.ModeSwitch -> openModeMenu(k, out)
                        k.def.longPress.isNotEmpty() -> openPopup(k, k.def.longPress, out, mode = false)
                    }
                }
            }
            S.REPEATING -> if (t >= nextRepeatAt) out += repeatBackspace(t)
            else -> {}
        }
        return out
    }

    /** When the shell should next call [tick] (absolute ms), or null if nothing is pending. */
    fun nextWakeupMs(): Long? {
        val k = key ?: return null
        return when (state) {
            S.PRESSED -> downT + (if (k.def.action is KeyAction.Backspace) config.repeatDelayMs else config.longPressMs)
            S.REPEATING -> nextRepeatAt
            else -> null
        }
    }

    // ---- internals -----------------------------------------------------------------------------------------------

    private fun repeatBackspace(t: Long): List<GestureOutput> {
        repeats++
        nextRepeatAt = t + (if (repeats > config.repeatsBeforeWordDelete) config.repeatIntervalMs * 3 else config.repeatIntervalMs)
        return listOf(if (repeats > config.repeatsBeforeWordDelete) GestureOutput.DeleteWord else GestureOutput.Press(KeyAction.Backspace))
    }

    private fun openPopup(k: PlacedKey, items: List<String>, out: MutableList<GestureOutput>, mode: Boolean) {
        val lay = layout()
        // Every alternate must fit inside the window: narrow windows shrink the items (down to a 30 dp touch width) before anything is cut.
        val itemW = min(config.popupItemWidthDp, max(MIN_POPUP_ITEM, (lay.widthDp - 8f) / items.size))
        val visible = if (items.size * itemW > lay.widthDp) items.take(max(1, ((lay.widthDp - 8f) / itemW).toInt())) else items
        val w = visible.size * itemW
        popupItemW = itemW
        popupLeft = (k.rect.centerX - w / 2).coerceIn(0f, max(0f, lay.widthDp - w))
        popupItems = visible; popupSel = 0
        state = if (mode) S.MODE_MENU else S.POPUP
        out += GestureOutput.Preview(null)
        val top = max(0f, k.rect.top - lay.rowHeightDp)
        out += GestureOutput.PopupOpen(visible, 0, Rect(popupLeft, top, popupLeft + w, top + lay.rowHeightDp), itemW)
    }

    private fun openModeMenu(k: PlacedKey, out: MutableList<GestureOutput>) {
        val labels = modeLabels()
        if (labels.size >= 2) openPopup(k, labels, out, mode = true)
    }

    private fun showsPreview(k: PlacedKey) = k.def.style == KeyStyle.LETTER && k.def.action is KeyAction.Text

    private companion object { const val MIN_POPUP_ITEM = 30f }

    private fun cancelSilently() = reset()
    private fun reset() { state = S.IDLE; key = null; repeats = 0; popupItems = emptyList() }
}
