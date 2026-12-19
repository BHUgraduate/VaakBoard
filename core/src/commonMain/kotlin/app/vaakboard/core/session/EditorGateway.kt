package app.vaakboard.core.session

/**
 * The only way the core touches the host app's text field. The Android shell implements it over
 * `InputConnection`; tests implement it over a plain string (see FakeEditor in the test sources).
 *
 * Contract: at most one composing region exists. [setComposing] replaces it (empty text removes it),
 * [commit] replaces it with final text and leaves the cursor after, [finishComposing] keeps its text as is.
 */
interface EditorGateway {
    fun textBefore(n: Int): String
    fun textAfter(n: Int): String
    fun selectedText(): String?
    fun setComposing(text: String)
    fun commit(text: String)
    fun finishComposing()
    fun deleteBefore(n: Int)
    /** Backspace as a key press, for hosts that do not expose surrounding text (the host then deletes by its own rules). */
    fun deleteBackwardKey() = deleteBefore(1)
    fun deleteSelection()
    fun moveCursor(delta: Int)
    fun selectRange(start: Int, end: Int)
    fun performEnter()
}
