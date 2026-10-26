package app.vaakboard

import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import app.vaakboard.core.session.EditorGateway
import kotlin.math.abs

/**
 * [EditorGateway] over the host app's [InputConnection]. Every call tolerates a null connection (the field went away
 * mid-gesture): the keyboard must never crash the host or throw in the middle of a keystroke.
 */
class AndroidEditor(
    private val connection: () -> InputConnection?,
    private val editorInfo: () -> EditorInfo?,
) : EditorGateway {

    override fun textBefore(n: Int): String = connection()?.getTextBeforeCursor(n, 0)?.toString().orEmpty()
    override fun textAfter(n: Int): String = connection()?.getTextAfterCursor(n, 0)?.toString().orEmpty()
    override fun selectedText(): String? = connection()?.getSelectedText(0)?.toString()?.takeIf { it.isNotEmpty() }

    override fun setComposing(text: String) { connection()?.setComposingText(text, 1) }
    override fun commit(text: String) { connection()?.commitText(text, 1) }
    override fun finishComposing() { connection()?.finishComposingText() }
    override fun deleteBefore(n: Int) { connection()?.deleteSurroundingText(n, 0) }
    override fun deleteBackwardKey() {
        val ic = connection() ?: return
        ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DEL))
        ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DEL))
    }
    override fun deleteSelection() { connection()?.commitText("", 1) }
    override fun selectRange(start: Int, end: Int) { connection()?.setSelection(start, end) }

    override fun moveCursor(delta: Int) {
        val ic = connection() ?: return
        val key = if (delta < 0) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT
        ic.beginBatchEdit()
        repeat(abs(delta)) {
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, key))
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, key))
        }
        ic.endBatchEdit()
    }

    /** Honour the app's IME action (Search / Send / Go / Next / Done); otherwise insert a newline key press. */
    override fun performEnter() {
        val ic = connection() ?: return
        val info = editorInfo()
        val action = (info?.imeOptions ?: 0) and EditorInfo.IME_MASK_ACTION
        val noAction = (info?.imeOptions ?: 0) and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0
        val multiline = (info?.inputType ?: 0) and android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE != 0
        if (!noAction && !multiline && action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED) {
            ic.performEditorAction(action)
        } else {
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER))
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER))
        }
    }
}
