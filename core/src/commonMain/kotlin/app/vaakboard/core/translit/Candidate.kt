package app.vaakboard.core.translit

enum class Source { USER_DICTIONARY, LEXICON, RULES, LATIN, COMPLETION, PREDICTION, CORRECTION }

/** One thing the suggestion strip can offer. [score] is comparable only within one list. */
data class Candidate(
    val text: String,
    val source: Source,
    val score: Double,
    val isLatin: Boolean = false,
    /** For completions: the Roman text this candidate answers, so learning can tie them together. */
    val roman: String? = null,
)
