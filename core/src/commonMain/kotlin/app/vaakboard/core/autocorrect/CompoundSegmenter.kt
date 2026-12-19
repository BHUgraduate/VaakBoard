package app.vaakboard.core.autocorrect

import app.vaakboard.core.lexicon.Lexicons
import app.vaakboard.core.unicode.Dev

/**
 * Decides whether a long Devanagari word is a plausible compound of known words (श्रीमद्भगवद्गीता →
 * श्रीमत् + भगवत् + गीता). Used to *protect* such words from autocorrection and to credit them in ranking —
 * it does not claim to be a sandhi splitter. Handles the common final-consonant voicing seen at joints
 * (त्↔द्, क्↔ग्, प्↔ब्, ट्↔ड्) and stem endings (ः, म्, ं); vowel sandhi is not undone.
 */
class CompoundSegmenter(private val lexicons: Lexicons) {

    fun isPlausibleCompound(word: String): Boolean = segment(word) != null

    /** Returns the parts if the whole word can be covered by ≥2 known members, otherwise null. */
    fun segment(word: String): List<String>? {
        if (word.length < 4 || word.length > 60) return null
        val memo = HashMap<Int, List<String>?>()
        fun go(start: Int): List<String>? {
            if (start == word.length) return emptyList()
            if (memo.containsKey(start)) return memo[start]
            var result: List<String>? = null
            // prefer longer first members
            for (end in word.length downTo start + 2) {
                if (!isBoundary(word, end)) continue
                val part = word.substring(start, end)
                if (!known(part, last = end == word.length)) continue
                val rest = go(end)
                if (rest != null) { result = listOf(part) + rest; break }
            }
            memo[start] = result
            return result
        }
        // The whole word being in the dictionary does not make it a compound: force a real split at the first joint.
        for (end in word.length - 1 downTo 2) {
            if (!isBoundary(word, end) || !known(word.substring(0, end), last = false)) continue
            go(end)?.let { return listOf(word.substring(0, end)) + it }
        }
        return null
    }

    private fun isBoundary(w: String, i: Int): Boolean {
        if (i >= w.length) return true
        val next = w[i]
        val prev = w[i - 1]
        // A joint may sit inside a conjunct: श्रीमद्|भगवद्… fuses the final द् with the next initial. A lone C+् is not a word.
        return Dev.isConsonant(next) || Dev.isIndependentVowel(next)
    }

    private fun known(part: String, last: Boolean): Boolean {
        for (v in variants(part)) {
            // Members come from curated vocabulary only: corpus-only words (tag "corpus" alone) include many short fragments
            // that would "explain" typos as compounds (धन्यवद = धन्य + वद) and so protect them from correction.
            for (l in listOf(lexicons.sanskrit, lexicons.hindi, lexicons.names)) {
                val e = l.get(v) ?: continue
                if (e.tags != CORPUS_ONLY) return true
            }
        }
        return false
    }

    private fun variants(p: String): List<String> {
        val out = ArrayList<String>(10)
        out += p
        out += p + Dev.VISARGA; out += p + "म्"; out += p + Dev.ANUSVARA; out += p + "ा"
        if (p.endsWith(Dev.VIRAMA) && p.length >= 2) {
            val base = p.dropLast(2)
            val swap = when (p[p.length - 2]) {
                'द' -> "त"; 'त' -> "द"; 'ग' -> "क"; 'क' -> "ग"; 'ब' -> "प"; 'प' -> "ब"; 'ड' -> "ट"; 'ट' -> "ड"; 'म' -> "न"
                else -> null
            }
            if (swap != null) out += base + swap + Dev.VIRAMA
        }
        if (p.endsWith("ं")) out += p.dropLast(1) + "म्"
        if (p.endsWith("न्")) out += p.dropLast(2) + "म्"
        return out
    }

    private companion object { val CORPUS_ONLY = setOf("corpus") }
}
