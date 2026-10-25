package app.vaakboard.core

import app.vaakboard.core.session.EditorGateway

/** A faithful in-memory model of an Android `InputConnection` text field (composing region, selection). */
class FakeEditor(initial: String = "") : EditorGateway {
    private val text = StringBuilder(initial)
    var cursor = initial.length
    private var selEnd = cursor            // selection = [cursor, selEnd) when different
    private var compStart = -1
    private var compEnd = -1
    var enterCount = 0
    /** If set, every call throws — to prove the session never loses text or propagates host failures. */
    var failAfter = Int.MAX_VALUE
    private var calls = 0

    val value: String get() = text.toString()
    val composing: String get() = if (compStart < 0) "" else text.substring(compStart, compEnd)

    private fun tick() { if (++calls > failAfter) throw IllegalStateException("editor died") }

    override fun textBefore(n: Int): String { tick(); return text.substring(maxOf(0, cursor - n), cursor) }
    override fun textAfter(n: Int): String { tick(); return text.substring(selEnd, minOf(text.length, selEnd + n)) }
    override fun selectedText(): String? { tick(); return if (selEnd > cursor) text.substring(cursor, selEnd) else null }

    override fun setComposing(text: String) {
        tick()
        if (compStart >= 0) { this.text.replace(compStart, compEnd, text); cursor = compStart + text.length }
        else { this.text.insert(cursor, text); compStart = cursor; cursor += text.length }
        compEnd = cursor; selEnd = cursor
        if (text.isEmpty()) { compStart = -1; compEnd = -1 }
    }

    override fun commit(text: String) {
        tick()
        if (compStart >= 0) { this.text.replace(compStart, compEnd, text); cursor = compStart + text.length; compStart = -1; compEnd = -1 }
        else if (selEnd > cursor) { this.text.replace(cursor, selEnd, text); cursor += text.length }
        else { this.text.insert(cursor, text); cursor += text.length }
        selEnd = cursor
    }

    override fun finishComposing() { tick(); compStart = -1; compEnd = -1 }

    override fun deleteBefore(n: Int) {
        tick()
        check(compStart < 0) { "deleteBefore while composing is undefined on real editors" }
        val s = maxOf(0, cursor - n); text.delete(s, cursor); cursor = s; selEnd = s
    }

    override fun deleteSelection() { tick(); if (selEnd > cursor) { text.delete(cursor, selEnd); selEnd = cursor } }
    override fun moveCursor(delta: Int) { tick(); cursor = (cursor + delta).coerceIn(0, text.length); selEnd = cursor }
    override fun selectRange(start: Int, end: Int) { tick(); cursor = start; selEnd = end }
    override fun performEnter() { tick(); enterCount++; commit("\n") }
}
