package app.vaakboard.core.translit

import app.vaakboard.core.unicode.Dev
import app.vaakboard.core.unicode.UnicodeText

/**
 * The normalisation layer that lets "shanti", "shaanti", "śānti", "shānti" and "śāntiḥ" meet at the same
 * lexicon entry. Folding is lossy by design: it is used only to *find* candidates, never to produce text.
 *
 *  fine   — keeps aspirates, sibilant quality and vowel quality, drops length / diacritics: "shaanti" → "shanti"
 *  coarse — also drops schwa and 'h', so Hindi schwa-deletion and sloppy spelling still match: "snt"
 */
object RomanFold {
    // Order matters: longer / more specific patterns first.
    private val rules: List<Pair<String, String>> = listOf(
        "m̐" to "n", "ṝ" to "ri", "ṛ" to "ri", "ḹ" to "li", "ḷ" to "li",
        "ā" to "a", "ī" to "i", "ū" to "u", "ē" to "e", "ō" to "o", "ŏ" to "o", "ĕ" to "e",
        "ṅ" to "n", "ñ" to "n", "ṇ" to "n", "ṭ" to "t", "ḍ" to "d", "ś" to "sh", "ṣ" to "sh",
        "ṃ" to "n", "ṁ" to "n", "ḥ" to "h", "ḻ" to "l", "ġ" to "g",
        "ksh" to "ksh", "shh" to "sh", "sh" to "sh", "chh" to "c", "ch" to "c",
        "jny" to "jn", "gy" to "jn", "dny" to "jn", "ei" to "e",
        "aa" to "a", "ee" to "i", "ii" to "i", "oo" to "u", "uu" to "u",
        "w" to "v", "z" to "j", "f" to "ph", "q" to "k", "x" to "ks",
    )

    fun fine(input: String): String = collapse(foldRaw(input))

    private fun foldRaw(input: String): String {
        var s = UnicodeText.normalize(input.lowercase())
        if (Dev.containsDevanagari(s)) s = DevanagariToIast.convert(s, keepFinalSchwa = true).lowercase()
        val sb = StringBuilder()
        var i = 0
        outer@ while (i < s.length) {
            for ((from, to) in rules) {
                if (s.startsWith(from, i)) { sb.append(to); i += from.length; continue@outer }
            }
            val c = s[i]
            if (c in 'a'..'z' || c in '0'..'9') sb.append(c)
            i++
        }
        return sb.toString()
    }

    /**
     * How many consonants are doubled in [input]: "uttar" and "उत्तर" → 1, "utar" and "उतरा" → 0. Hindi spelling distinguishes
     * them (उत्तर vs उतरा), so lexicon ranking charges for a mismatch even though the fold treats them alike.
     */
    fun geminates(input: String): Int {
        val f = foldRaw(input)
        var n = 0
        for (k in 1 until f.length) if (f[k] == f[k - 1] && f[k] !in "aeiou") n++
        return n
    }

    /** "Schwa-free" skeleton used for candidate retrieval. */
    fun coarse(fine: String): String {
        val sb = StringBuilder()
        for (c in fine) if (c != 'a' && c != 'h') sb.append(c)
        return sb.toString().ifEmpty { fine }
    }

    private fun collapse(s: CharSequence): String {
        val sb = StringBuilder()
        for (c in s) if (sb.isEmpty() || sb.last() != c || c.isDigit()) sb.append(c)
        return sb.toString()
    }

    /**
     * Weighted Damerau-Levenshtein over folded strings. Schwa ('a') and 'h' are cheap to insert or drop
     * because Hindi writers routinely omit or double them.
     */
    fun distance(a: String, b: String, schwaCost: Double = 0.35): Double {
        if (a == b) return 0.0
        val n = a.length; val m = b.length
        val d = Array(n + 1) { DoubleArray(m + 1) }
        for (i in 1..n) d[i][0] = d[i - 1][0] + indel(a[i - 1], schwaCost)
        for (j in 1..m) d[0][j] = d[0][j - 1] + indel(b[j - 1], schwaCost)
        for (i in 1..n) for (j in 1..m) {
            val sub = if (a[i - 1] == b[j - 1]) 0.0 else substitution(a[i - 1], b[j - 1])
            var best = minOf(d[i - 1][j] + indel(a[i - 1], schwaCost), d[i][j - 1] + indel(b[j - 1], schwaCost), d[i - 1][j - 1] + sub)
            if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) best = minOf(best, d[i - 2][j - 2] + 0.8)
            d[i][j] = best
        }
        return d[n][m]
    }

    private fun indel(c: Char, schwa: Double) = when (c) { 'a' -> schwa; 'h' -> 0.5; else -> 1.0 }
    private fun substitution(x: Char, y: Char): Double {
        val v = "aeiou"
        if ((x == 'a' && y == 'e') || (x == 'e' && y == 'a')) return 0.3      // rehna/rahna, kehna/kahna, mehnat
        return if (x in v && y in v) 0.7 else 1.0
    }
}
