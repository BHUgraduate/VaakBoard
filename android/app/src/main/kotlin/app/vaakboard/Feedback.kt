package app.vaakboard

import android.content.Context
import android.media.AudioManager
import android.view.HapticFeedbackConstants
import android.view.View
import app.vaakboard.core.layout.KeyAction
import app.vaakboard.core.settings.HapticStrength
import app.vaakboard.core.settings.KeyboardSettings

/** Haptics and key sounds. Subtle by default; follows the system "touch feedback" settings. */
class Feedback(private val view: View) {
    private val audio = view.context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    var settings: KeyboardSettings = KeyboardSettings()

    fun key(action: KeyAction?) {
        when (settings.haptics) {
            HapticStrength.OFF -> {}
            HapticStrength.LIGHT -> view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            HapticStrength.MEDIUM -> view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            HapticStrength.STRONG -> view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        }
        if (settings.keySound) {
            val fx = when (action) {
                is KeyAction.Space -> AudioManager.FX_KEYPRESS_SPACEBAR
                is KeyAction.Backspace -> AudioManager.FX_KEYPRESS_DELETE
                is KeyAction.Enter -> AudioManager.FX_KEYPRESS_RETURN
                else -> AudioManager.FX_KEYPRESS_STANDARD
            }
            audio.playSoundEffect(fx, settings.soundVolume)
        }
    }

    fun longPress() { if (settings.haptics != HapticStrength.OFF) view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS) }
}
