package app.vaakboard.core.gesture

/** Shift: tap → one capital; double-tap → caps lock; tap again → off. Auto-releases after one character. */
class ShiftState(private val doubleTapMs: Long = 350) {
    enum class Mode { OFF, ONCE, LOCK }
    var mode = Mode.OFF
        private set
    private var lastTap = Long.MIN_VALUE / 2

    val isUpper get() = mode != Mode.OFF

    fun tap(nowMs: Long) {
        mode = when {
            mode == Mode.LOCK -> Mode.OFF
            mode == Mode.ONCE && nowMs - lastTap <= doubleTapMs -> Mode.LOCK
            mode == Mode.ONCE -> Mode.OFF
            else -> Mode.ONCE
        }
        lastTap = nowMs
    }

    fun charTyped() { if (mode == Mode.ONCE) mode = Mode.OFF }
    fun forceOnce() { if (mode == Mode.OFF) mode = Mode.ONCE }        // e.g. start of sentence
    fun reset() { mode = Mode.OFF }
}
