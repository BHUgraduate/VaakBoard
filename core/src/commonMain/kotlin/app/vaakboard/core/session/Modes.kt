package app.vaakboard.core.session

import app.vaakboard.core.autocorrect.CorrectionLevel

enum class InputMode(val label: String, val nativeLabel: String) {
    ENGLISH("English", "English"),
    HINDI("Hindi", "हिन्दी"),
    SANSKRIT("Sanskrit", "संस्कृतम्"),
    IAST("IAST", "IAST"),
    DEVANAGARI("Devanagari", "देवनागरी");

    val transliterates: Boolean get() = this == HINDI || this == SANSKRIT || this == IAST
}

enum class LivePreview { BEST, RULES, LATIN }

data class SessionSettings(
    var mode: InputMode = InputMode.HINDI,
    var autocorrect: CorrectionLevel = CorrectionLevel.NORMAL,
    var predictions: Boolean = true,
    var mixedLanguage: Boolean = true,
    /** "." → ।  and  ". " after a Devanagari word → "। " ; "|" → । ; "||" → ॥ . */
    var smartDanda: Boolean = true,
    var devanagariDigits: Boolean = false,
    var autoSpaceAfterPick: Boolean = true,
    var livePreview: LivePreview = LivePreview.BEST,
)

enum class StripKind { CANDIDATE, COMPLETION, LATIN, PREDICTION }

/** One slot in the suggestion strip. The first item while composing is what Space will commit. */
data class StripItem(val text: String, val kind: StripKind, val isDefault: Boolean = false)
