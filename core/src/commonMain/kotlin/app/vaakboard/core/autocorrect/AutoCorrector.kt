package app.vaakboard.core.autocorrect

import app.vaakboard.core.lexicon.Lexicon
import app.vaakboard.core.lexicon.Lexicons
import app.vaakboard.core.personal.UserDictionary
import app.vaakboard.core.unicode.Dev

enum class CorrectionLevel(val threshold: Double) { OFF(2.0), CONSERVATIVE(0.93), NORMAL(0.80) }

data class Correction(val original: String, val replacement: String, val confidence: Double)

/**
 * Autocorrection that errs on the side of doing nothing.
 *
 * A word is never touched when it is: in any dictionary, in the personal dictionary or protected by the user,
 * a plausible Sanskrit compound, a proper name, carries Vedic marks / avagraha / digits / Latin, is long
 * (Sanskrit words routinely are), or sits in Sanskrit mode with a Sanskrit-looking ending. Only then is a
 * *unique*, clearly more frequent word one edit away offered — and every correction is revertible by the
 * session (Backspace right after it restores the original, and teaches [UserDictionary] to leave it alone).
 */
class AutoCorrector(
    private val lexicons: Lexicons = Lexicons.bundled,
    private val user: UserDictionary? = null,
    var level: CorrectionLevel = CorrectionLevel.NORMAL,
) {
    private val segmenter by lazy { CompoundSegmenter(lexicons) }

    fun correctDevanagari(word: String, sanskritMode: Boolean): Correction? {
        if (level == CorrectionLevel.OFF || word.length < 4) return null
        if (isProtected(word, sanskritMode)) return null

        val pools = if (sanskritMode) listOf(lexicons.sanskrit, lexicons.hindi) else listOf(lexicons.hindi, lexicons.sanskrit)
        var best: Pair<String, Double>? = null
        var second = 0.0
        for (lex in pools) {
            for (e in lex.completionsNear(word)) {
                val weight = lex.weight(e)
                if (weight < 0.45) continue
                val conf = 0.62 + 0.3 * weight - (if (sanskritMode) 0.05 else 0.0)
                if (best == null || conf > best.second) { second = best?.second ?: 0.0; best = e.word to conf }
                else if (e.word != best.first && conf > second) second = conf
            }
        }
        val b = best ?: return null
        // ambiguity (two near-equal fixes) → do nothing
        if (second > 0 && b.second - second < 0.05) return null
        return if (b.second >= level.threshold) Correction(word, b.first, b.second) else null
    }

    /** Latin words in English mode: transposition / single-letter typos of common words. */
    fun correctEnglish(word: String): Correction? {
        if (level == CorrectionLevel.OFF || word.length < 3) return null
        val w = word.lowercase()
        if (w in lexicons.english || user?.contains(word) == true || user?.isProtected(word) == true) return null
        if (word.any { it.isDigit() } || word.drop(1).any { it.isUpperCase() }) return null
        val cands = (w.length - 1..w.length + 1).flatMap { lexicons.english.withLength(it) }.filter { oneEdit(w, it.word) }
        val best = cands.maxByOrNull { it.freq } ?: return null
        if (cands.size > 1 && cands.count { it.freq * 3 > best.freq } > 1) return null
        val fixed = if (word[0].isUpperCase()) best.word.replaceFirstChar { it.uppercase() } else best.word
        return Correction(word, fixed, 0.85).takeIf { 0.85 >= level.threshold }
    }

    fun isProtected(word: String, sanskritMode: Boolean): Boolean {
        if (lexicons.isKnownDevanagari(word)) return true
        if (user != null && (user.contains(word) || user.isProtected(word))) return true
        if (word.any { Dev.isVedicMark(it) || it == Dev.AVAGRAHA || Dev.isDigit(it) || !(Dev.isDevanagari(it) || it == Dev.ZWJ || it == Dev.ZWNJ) }) return true
        if (segmenter.isPlausibleCompound(word)) return true
        if (isSandhiVariantOfKnownWord(word)) return true
        if (word.length > 12) return true                       // long words are overwhelmingly compounds/names
        if (sanskritMode && SANSKRIT_ENDINGS.any { word.endsWith(it) }) return word.length > 6
        return false
    }

    /**
     * Sanskrit words change their last sound next to the following word (धियः → धियो, तत् → तद्, तम् → तं). Such a form is a
     * different spelling of a word we know, not a typo of some neighbour, so it is protected.
     */
    private fun isSandhiVariantOfKnownWord(word: String): Boolean {
        for ((surface, pausa) in FINAL_SANDHI) {
            if (!word.endsWith(surface)) continue
            if (lexicons.isKnownDevanagari(word.dropLast(surface.length) + pausa)) return true
        }
        return false
    }

    private fun oneEdit(a: String, b: String) = codePointEditDistanceIsOne(a, b)

    companion object {
        /** (form before a voiced sound or vowel, form in isolation) for word-final sounds. */
        private val FINAL_SANDHI = listOf("ो" to "ः", "ोऽ" to "ः", "र्" to "ः", "ं" to "म्", "द्" to "त्", "ग्" to "क्", "ड्" to "ट्", "ब्" to "प्", "ज्" to "क्", "श्" to "ः", "स्" to "ः")
        private val SANSKRIT_ENDINGS = listOf("ः", "म्", "ेन", "स्य", "ाय", "ात्", "ति", "न्ति", "ाः")
    }
}

/** Devanagari neighbours at edit distance 1 (substitution/insertion/deletion/transposition over code points). */
internal fun Lexicon.completionsNear(word: String): List<app.vaakboard.core.lexicon.LexEntry> {
    val out = ArrayList<app.vaakboard.core.lexicon.LexEntry>()
    for (e in entries()) {
        if (kotlin.math.abs(e.word.length - word.length) > 1) continue
        if (codePointEditDistanceIsOne(word, e.word)) out += e
    }
    return out
}

internal fun codePointEditDistanceIsOne(a: String, b: String): Boolean {
    if (a == b) return false
    if (a.length == b.length) {
        val d = a.indices.filter { a[it] != b[it] }
        if (d.size == 1) return true
        return d.size == 2 && d[1] == d[0] + 1 && a[d[0]] == b[d[1]] && a[d[1]] == b[d[0]]
    }
    val (s, l) = if (a.length < b.length) a to b else b to a
    var i = 0
    while (i < s.length && s[i] == l[i]) i++
    return s.substring(i) == l.substring(i + 1)
}
