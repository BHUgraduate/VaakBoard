package app.vaakboard.core.session

/**
 * A plain in-memory text field with a composing region and a cursor at the end. It lets the real [InputSession] run where there is
 * no host app — the companion app's live preview types into one, so what the preview shows is exactly what the keyboard would do.
 */
class BufferEditor : EditorGateway {
    private val sb = StringBuilder()
    private var compStart = -1

    /** Everything in the field, including the word still being composed. */
    val text: String get() = sb.toString()
    /** The word being composed (shown underlined by a real host), or "". */
    val composing: String get() = if (compStart < 0) "" else sb.substring(compStart)

    fun clear() { sb.setLength(0); compStart = -1 }

    override fun textBefore(n: Int): String = sb.substring(maxOf(0, sb.length - n))
    override fun textAfter(n: Int): String = ""
    override fun selectedText(): String? = null

    override fun setComposing(text: String) {
        if (compStart >= 0) sb.setLength(compStart) else compStart = sb.length
        sb.append(text)
        if (text.isEmpty()) compStart = -1
    }

    override fun commit(text: String) {
        if (compStart >= 0) { sb.setLength(compStart); compStart = -1 }
        sb.append(text)
    }

    override fun finishComposing() { compStart = -1 }
    override fun deleteBefore(n: Int) { finishComposing(); sb.setLength(maxOf(0, sb.length - n)) }
    override fun deleteSelection() {}
    override fun moveCursor(delta: Int) {}
    override fun selectRange(start: Int, end: Int) {}
    override fun performEnter() = commit("\n")
}
