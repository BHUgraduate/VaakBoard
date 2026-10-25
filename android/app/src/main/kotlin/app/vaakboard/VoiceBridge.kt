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
    @Volatile var onResult: (() -> Unit)? = null
    private val main = Handler(Looper.getMainLooper())

    fun deliver(text: String) {
        pending = text
        main.postDelayed({ onResult?.invoke() }, 350)
    }

    fun take(): String? = pending.also { pending = null }
}
