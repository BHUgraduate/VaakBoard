package app.vaakboard.core.symbols

import app.vaakboard.core.session.InputMode

/**
 * Decides which recogniser language to request for the current mode, and what to tell the user.
 * VaakBoard never ships speech recognition: it hands off to the platform's. So the plan is honest about what the
 * platform can do — in particular, mainstream recognisers do not offer Sanskrit.
 */
data class VoicePlan(val localeTag: String, val notice: String?, val convertToIast: Boolean = false)

object VoicePlanner {
    fun plan(mode: InputMode, supported: Set<String>): VoicePlan {
        return when (mode) {
            InputMode.ENGLISH -> VoicePlan(pick(supported, "en-IN", "en-US", "en-GB") ?: "en-US", null)
            InputMode.HINDI -> VoicePlan(pick(supported, "hi-IN", "hi") ?: "hi-IN",
                "Hindi and mixed Hindi–English dictation works best when you speak clearly; English words may come out in Devanagari.")
            InputMode.SANSKRIT ->
                if (supported.any { it.equals("sa-IN", true) || it.equals("sa", true) }) VoicePlan("sa-IN", null)
                else VoicePlan(pick(supported, "hi-IN", "hi") ?: "hi-IN",
                    "Your device's speech recogniser doesn't support Sanskrit. Dictating in Hindi instead — please check Sanskrit words, sandhi and endings.")
            InputMode.IAST -> {
                val base = plan(InputMode.SANSKRIT, supported)
                VoicePlan(base.localeTag, base.notice, convertToIast = true)
            }
            InputMode.DEVANAGARI -> plan(InputMode.HINDI, supported)
        }
    }

    private fun pick(supported: Set<String>, vararg preferred: String): String? =
        preferred.firstOrNull { p -> supported.any { it.equals(p, true) } } ?: preferred.firstOrNull { supported.isEmpty() }
}
