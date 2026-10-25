package app.vaakboard.core.session

/**
 * Compatibility mode for host apps whose composing-region support is broken (flickering, lost cursor, duplicated text —
 * seen in some WebView editors and custom text engines). It never uses a composing region: the text shown so far is
 * erased with deleteBefore and rewritten with commit. Slower and not undo-friendly, but works everywhere a plain
 * `commitText` works. Wrap the platform editor: `InputSession(CompatEditor(androidEditor), …)`.
 */
class CompatEditor(private val inner: EditorGateway) : EditorGateway by inner {
    private var shown = ""

    override fun setComposing(text: String) {
        if (shown.isNotEmpty()) inner.deleteBefore(shown.length)
        if (text.isNotEmpty()) inner.commit(text)
        shown = text
    }

    override fun commit(text: String) {
        if (shown.isNotEmpty()) inner.deleteBefore(shown.length)
        shown = ""
        inner.commit(text)
    }

    override fun finishComposing() { shown = "" }

    override fun textBefore(n: Int): String = inner.textBefore(n)
}
