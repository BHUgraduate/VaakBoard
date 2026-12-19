package app.vaakboard

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.speech.RecognizerIntent
import android.widget.Toast

/**
 * Hands dictation to the system speech recogniser (the keyboard has no microphone permission and never records).
 * Which languages exist is up to the device: [app.vaakboard.core.symbols.VoicePlanner] picks the closest one and the
 * service shows its honest notice (for example when Sanskrit is unavailable and Hindi is used instead).
 */
class VoiceActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) return       // recreated (rotation) while the recogniser is open: its result will still arrive here
        val tag = intent.getStringExtra(EXTRA_LOCALE) ?: "hi-IN"
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, tag)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, tag)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            putExtra(RecognizerIntent.EXTRA_PROMPT, if (tag.startsWith("sa")) "बोलिए · speak" else "Speak now")
        }
        try { startActivityForResult(i, REQ) } catch (_: ActivityNotFoundException) {
            fail("No speech recogniser is installed on this device.")
        } catch (_: SecurityException) {
            fail("The speech recogniser could not be opened.")
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val text = if (resultCode == RESULT_OK) data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull { it.isNotBlank() } else null
        when {
            text != null -> VoiceBridge.deliver(text)
            resultCode == RESULT_OK || resultCode == RecognizerIntent.RESULT_NO_MATCH -> Toast.makeText(this, "Nothing was recognised — please try again.", Toast.LENGTH_SHORT).show()
            resultCode == RecognizerIntent.RESULT_NETWORK_ERROR -> Toast.makeText(this, "The speech service needs a network connection on this device.", Toast.LENGTH_LONG).show()
            resultCode == RecognizerIntent.RESULT_AUDIO_ERROR || resultCode == RecognizerIntent.RESULT_SERVER_ERROR || resultCode == RecognizerIntent.RESULT_CLIENT_ERROR ->
                Toast.makeText(this, "Speech input is not available right now.", Toast.LENGTH_SHORT).show()
        }
        finish()
    }

    private fun fail(message: String) { Toast.makeText(this, message, Toast.LENGTH_LONG).show(); finish() }

    companion object {
        const val REQ = 41
        const val EXTRA_LOCALE = "locale"
    }
}
