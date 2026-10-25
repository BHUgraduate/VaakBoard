package app.vaakboard.core

import app.vaakboard.core.session.EditorGateway

/** A faithful in-memory model of an Android `InputConnection` text field (composing region, selection). Common-code only. */
class FakeEditor(initial: String = "") : EditorGateway {
    private var text = initial
    var cursor = initial.length
    private var selEnd = cursor            // selection = [cursor, selEnd) when different
    private var compStart = -1
    private var compEnd = -1
    var enterCount = 0
    /** If set, every call throws — to prove the session never loses text or propagates host failures. */
    var failAfter = Int.MAX_VALUE
    private var calls = 0

    val value: String get() = text
    val composing: String get() = if (compStart < 0) "" else text.substring(compStart, compEnd)

    private fun tick() { if (++calls > failAfter) throw IllegalStateException("editor died") }
    private fun replace(start: Int, end: Int, with: String) { text = text.substring(0, start) + with + text.substring(end) }

    override fun textBefore(n: Int): String { tick(); return text.substring(maxOf(0, cursor - n), cursor) }
    override fun textAfter(n: Int): String { tick(); return text.substring(selEnd, minOf(text.length, selEnd + n)) }
    override fun selectedText(): String? { tick(); return if (selEnd > cursor) text.substring(cursor, selEnd) else null }

    override fun setComposing(text: String) {
        tick()
        if (compStart >= 0) { replace(compStart, compEnd, text); cursor = compStart + text.length }
        else { replace(cursor, cursor, text); compStart = cursor; cursor += text.length }
        compEnd = cursor; selEnd = cursor
        if (text.isEmpty()) { compStart = -1; compEnd = -1 }
    }

    override fun commit(text: String) {
        tick()
        if (compStart >= 0) { replace(compStart, compEnd, text); cursor = compStart + text.length; compStart = -1; compEnd = -1 }
        else if (selEnd > cursor) { replace(cursor, selEnd, text); cursor += text.length }
        else { replace(cursor, cursor, text); cursor += text.length }
        selEnd = cursor
    }

    override fun finishComposing() { tick(); compStart = -1; compEnd = -1 }

    override fun deleteBefore(n: Int) {
        tick()
        check(compStart < 0) { "deleteBefore while composing is undefined on real editors" }
        val s = maxOf(0, cursor - n); replace(s, cursor, ""); cursor = s; selEnd = s
    }

    override fun deleteSelection() { tick(); if (selEnd > cursor) { replace(cursor, selEnd, ""); selEnd = cursor } }
    override fun moveCursor(delta: Int) { tick(); cursor = (cursor + delta).coerceIn(0, text.length); selEnd = cursor }
    override fun selectRange(start: Int, end: Int) { tick(); cursor = start; selEnd = end }
    override fun performEnter() { tick(); enterCount++; commit("\n") }
}
