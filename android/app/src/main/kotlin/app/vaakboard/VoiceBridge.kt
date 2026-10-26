package app.vaakboard

import android.os.Handler
import android.os.Looper

/**
 * Hands a dictation result from [VoiceActivity] to the keyboard service (same process, so no broadcast needed).
 *
 * The recogniser screen takes focus away from the app being typed into, so at the moment the text arrives the keyboard
 * often has no live input connection. The result is therefore *held* until the editor is back, then inserted.
 */
object VoiceBridge {
    @Volatile var pending: String? = null
    @Volatile private var pendingAt = 0L
    private const val MAX_HOLD_MS = 2 * 60_000L
    @Volatile var onResult: (() -> Unit)? = null
    private val main = Handler(Looper.getMainLooper())

    fun deliver(text: String) {
        pending = text; pendingAt = android.os.SystemClock.elapsedRealtime()
        main.postDelayed({ onResult?.invoke() }, 350)
    }

    /** Dictation that has waited more than two minutes for an editor is dropped: spoken text must not linger in memory. */
    fun take(): String? {
        val text = pending
        pending = null
        return text?.takeIf { android.os.SystemClock.elapsedRealtime() - pendingAt <= MAX_HOLD_MS }
    }
}
