package app.vaakboard.core.unicode

/** Structural checks that catch invalid Devanagari sequences before they reach a host app. */
object DevanagariValidator {
    data class Issue(val index: Int, val message: String)

    fun validate(text: String): List<Issue> {
        val issues = ArrayList<Issue>()
        var prev: Char? = null
        var prevPrev: Char? = null
        for ((i, c) in text.withIndex()) {
            if (Dev.isDevanagari(c) || c == Dev.ZWJ || c == Dev.ZWNJ) {
                val p = prev
                val dependent = Dev.isMatra(c) || c == Dev.VIRAMA || c == Dev.NUKTA || Dev.isSign(c)
                val pIsBase = p != null && (Dev.isConsonant(p) || Dev.isIndependentVowel(p) ||
                    p == Dev.NUKTA || Dev.isMatra(p) || Dev.isSign(p) || p == Dev.VIRAMA || Dev.isVedicMark(p) ||
                    p == Dev.AVAGRAHA)
                if (dependent && (p == null || !Dev.isDevanagari(p))) issues += Issue(i, "dependent sign without a base")
                if (Dev.isMatra(c) && p != null) {
                    if (Dev.isMatra(p) && !(p == Dev.NUKTA)) issues += Issue(i, "two vowel signs in a row")
                    if (p == Dev.VIRAMA) issues += Issue(i, "vowel sign after virama")
                    if (Dev.isIndependentVowel(p)) issues += Issue(i, "vowel sign after independent vowel")
                    if (Dev.isSign(p)) issues += Issue(i, "vowel sign after anusvara/visarga")
                }
                if (c == Dev.VIRAMA && p != null) {
                    if (Dev.isMatra(p) || Dev.isSign(p) || Dev.isIndependentVowel(p) || p == Dev.VIRAMA)
                        issues += Issue(i, "virama must follow a consonant")
                }
                if (c == Dev.NUKTA && !(p != null && Dev.isConsonant(p))) issues += Issue(i, "nukta must follow a consonant")
                if ((c == Dev.ANUSVARA || c == Dev.VISARGA || c == Dev.CANDRABINDU) && p != null && Dev.isSign(p))
                    issues += Issue(i, "two nasal/visarga signs in a row")
                if (c == Dev.ZWJ && p != Dev.VIRAMA) issues += Issue(i, "ZWJ is only meaningful after virama")
                if (c == Dev.ZWNJ && p != Dev.VIRAMA) issues += Issue(i, "ZWNJ is only meaningful after virama")
                if (!pIsBase && p != null && dependent && Dev.isDevanagari(p)) issues += Issue(i, "dependent sign after non-letter")
            }
            prevPrev = prev
            prev = c
        }
        return issues
    }

    fun isValid(text: String) = validate(text).isEmpty()
}
