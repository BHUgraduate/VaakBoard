package app.vaakboard

import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection
import app.vaakboard.core.unicode.UnicodeText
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

    /**
     * Moves the cursor by [delta] positions. DPAD key events are the most faithful (the host moves by its own notion of a
     * character), so they come first. Some hosts ignore them; then the cursor is placed explicitly, one whole akshara or
     * emoji at a time, so it can never land inside a conjunct or between a base letter and its vowel sign.
     */
    override fun moveCursor(delta: Int) {
        val ic = connection() ?: return
        val key = if (delta < 0) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT
        var handled = true
        ic.beginBatchEdit()
        try {
            repeat(abs(delta)) {
                val down = ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, key))
                val up = ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, key))
                if (!down || !up) handled = false
            }
        } finally { ic.endBatchEdit() }
        if (!handled) moveBySelection(ic, delta)
    }

    private fun moveBySelection(ic: InputConnection, delta: Int) {
        // Only the absolute selection is needed, so ask for the smallest text window the host will give.
        val extracted = ic.getExtractedText(ExtractedTextRequest().apply { hintMaxChars = 1; hintMaxLines = 1 }, 0) ?: return
        var pos = extracted.startOffset + if (delta < 0) extracted.selectionStart else extracted.selectionEnd
        repeat(abs(delta)) {
            val n = if (delta < 0) UnicodeText.backspaceLength(ic.getTextBeforeCursor(16, 0) ?: "")
                    else UnicodeText.forwardLength(ic.getTextAfterCursor(16, 0) ?: "")
            if (n == 0) return
            pos += if (delta < 0) -n else n
            ic.setSelection(pos, pos)                         // the next unit is measured from the new cursor
        }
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
