package app.vaakboard.core.personal

import app.vaakboard.core.lexicon.Lexicon
import app.vaakboard.core.translit.RomanFold
import app.vaakboard.core.unicode.UnicodeText

/**
 * Everything VaakBoard learns about one person. It never leaves the device: this class has no I/O of its
 * own — the host serialises it with [exportTsv] / [importTsv] into app-private storage.
 *
 * Nothing is learned while [learningEnabled] is false (the host turns it off for password, email, URL and
 * number fields and for incognito-style editors).
 */
class UserDictionary(var learningEnabled: Boolean = true) {

    data class WordStat(var count: Int, var explicit: Boolean, var lastUsed: Long)

    private val words = LinkedHashMap<String, WordStat>()
    private val custom = LinkedHashMap<String, String>()      // folded roman → text ("custom transliteration")
    private val shortcuts = LinkedHashMap<String, String>()   // trigger → expansion (phrase shortcuts)
    private val languageChoice = HashMap<String, Int>()       // folded roman: >0 prefers Latin, <0 prefers Devanagari
    private val neverCorrect = LinkedHashSet<String>()
    private val bigrams = HashMap<String, HashMap<String, Int>>()
    private var clock = 0L
    private var cachedLexicon: Lexicon? = null

    /** A word the person typed, with the Roman letters they typed to get it (so "abhi" can offer "अभिषेक"). */
    data class HistoryEntry(val text: String, var roman: String, var fineRoman: String, var count: Int, var last: Long) {
        internal val lower: String = text.lowercase()
    }
    private val history = LinkedHashMap<String, HistoryEntry>()

    private var rev = 0L
    /** Bumped on every change, so the host can skip writing the file when nothing was learned. */
    val revision: Long get() = rev

    private fun touch() { cachedLexicon = null; rev++ }

    // ---- vocabulary -----------------------------------------------------------------------------------

    fun addWord(word: String) {
        val w = UnicodeText.normalize(word.trim()); if (w.isEmpty()) return
        val st = words.getOrPut(w) { WordStat(0, true, ++clock) }
        st.explicit = true; st.count += 5; st.lastUsed = ++clock; touch()
    }

    fun learnWord(word: String) {
        if (!learningEnabled) return
        val w = UnicodeText.normalize(word.trim()); if (w.length < 2) return
        val st = words.getOrPut(w) { WordStat(0, false, ++clock) }
        st.count++; st.lastUsed = ++clock; touch()
        if (words.size > MAX_WORDS) evictWords()
    }

    private fun evictWords() {
        val drop = words.entries.filter { !it.value.explicit }.sortedBy { it.value.count * 4L + it.value.lastUsed / 8 }.take(words.size / 10 + 1)
        for (d in drop) words.remove(d.key)
    }

    fun removeWord(word: String) {
        val w = UnicodeText.normalize(word)
        words.remove(w); neverCorrect.remove(w); history.remove(w); touch()
    }

    fun contains(word: String) = UnicodeText.normalize(word) in words
    fun allWords(): List<Pair<String, WordStat>> = words.entries.map { it.key to it.value }

    // ---- typed-word history ---------------------------------------------------------------------------------------

    /**
     * Remember a word that was just committed so it is offered again the next time its first letters are typed.
     * Works for Latin and Devanagari words alike. Digits, e-mail/URL-like tokens and one-letter words are never kept.
     */
    fun recordHistory(text: String, roman: String = text) {
        if (!learningEnabled) return
        val t = UnicodeText.normalize(text.trim())
        if (t.length < 2 || t.length > MAX_WORD || t.any { it.isDigit() || it in "@/:\\#" || it.isWhitespace() }) return
        val r = roman.trim().lowercase().ifEmpty { t.lowercase() }
        val e = history.getOrPut(t) { HistoryEntry(t, r, RomanFold.fine(r), 0, 0) }
        e.count++; e.last = ++clock
        if (r != e.roman) { e.roman = r; e.fineRoman = RomanFold.fine(r) }
        if (history.size > MAX_HISTORY) evictHistory()
        rev++
    }

    /** Previously typed words whose text or typed Roman letters start with [typed], best (frequent + recent) first. */
    fun historyFor(typed: String, limit: Int = 6): List<HistoryEntry> {
        val t = typed.trim().lowercase()
        if (t.isEmpty()) return emptyList()
        val f = RomanFold.fine(t)
        return history.values.asSequence()
            .filter { it.lower.startsWith(t) || it.roman.startsWith(t) || (f.length >= 2 && it.fineRoman.startsWith(f)) }
            .sortedByDescending { it.count * 3L + it.last / 4 }
            .take(limit).toList()
    }

    fun historySize() = history.size
    fun forgetHistory(text: String) { history.remove(UnicodeText.normalize(text)); rev++ }

    private fun evictHistory() {
        val drop = history.values.sortedBy { it.count * 3L + it.last / 4 }.take(history.size / 10 + 1)
        for (d in drop) history.remove(d.text)
    }

    // ---- custom transliterations & shortcuts ------------------------------------------------------------

    fun addCustomTransliteration(roman: String, output: String) {
        val k = RomanFold.fine(roman); if (k.isEmpty()) return
        custom[k] = UnicodeText.normalize(output); addWord(output); touch()
    }
    fun customFor(roman: String): String? = custom[RomanFold.fine(roman)]
    fun removeCustomTransliteration(roman: String) { custom.remove(RomanFold.fine(roman)); rev++ }
    /** Folded Roman key → output, for the dictionary screen. */
    fun allCustomTransliterations(): Map<String, String> = custom

    fun addShortcut(trigger: String, expansion: String) { shortcuts[trigger.lowercase()] = expansion; rev++ }
    fun removeShortcut(trigger: String) { shortcuts.remove(trigger.lowercase()); rev++ }
    fun shortcutFor(trigger: String): String? = shortcuts[trigger.lowercase()]
    fun allShortcuts(): Map<String, String> = shortcuts

    // ---- language preference (mixed typing) -------------------------------------------------------------

    fun recordLanguageChoice(roman: String, chosenLatin: Boolean) {
        if (!learningEnabled) return
        val k = roman.lowercase()
        languageChoice[k] = ((languageChoice[k] ?: 0) + if (chosenLatin) 1 else -1).coerceIn(-4, 4)
        rev++
    }
    /** >0 Latin, <0 Devanagari, 0 unknown. */
    fun languagePreference(roman: String): Int = languageChoice[roman.lowercase()] ?: 0

    // ---- autocorrect protection ---------------------------------------------------------------------------

    fun protectFromCorrection(word: String) { neverCorrect += UnicodeText.normalize(word); rev++ }
    fun isProtected(word: String) = UnicodeText.normalize(word) in neverCorrect

    // ---- personal next-word statistics --------------------------------------------------------------------

    fun learnPair(prev: String, next: String) {
        if (!learningEnabled) return
        val m = bigrams.getOrPut(UnicodeText.normalize(prev)) { HashMap() }
        val n = UnicodeText.normalize(next)
        m[n] = (m[n] ?: 0) + 1
        rev++
        if (++pairsSinceTrim >= TRIM_EVERY) { pairsSinceTrim = 0; trimBigrams() }
    }
    private var pairsSinceTrim = 0

    /** Personal statistics are bounded: when the table outgrows its budget, the rarest continuations go first. */
    private fun trimBigrams() {
        var total = 0; for (m in bigrams.values) total += m.size
        if (total <= MAX_PAIRS) return
        for (m in bigrams.values) m.entries.removeAll { it.value <= 1 }
        bigrams.entries.removeAll { it.value.isEmpty() }
    }
    fun nextWords(prev: String): Map<String, Int> = bigrams[UnicodeText.normalize(prev)] ?: emptyMap()

    // ---- as a lexicon for the engines ---------------------------------------------------------------------

    /** Learned and explicit words, weighted above bundled words so a person's own vocabulary wins. */
    fun asLexicon(): Lexicon {
        cachedLexicon?.let { return it }
        val lex = Lexicon("user", words.filter { (_, s) -> s.explicit || s.count >= 2 }.map { (w, s) ->
            Lexicon.entry(w, 40 + s.count * 20 + if (s.explicit) 200 else 0, setOf("user"))
        })
        cachedLexicon = lex
        return lex
    }

    // ---- privacy controls ---------------------------------------------------------------------------------

    fun clearLearned() {
        words.entries.removeAll { !it.value.explicit }
        bigrams.clear(); languageChoice.clear(); history.clear(); touch()
    }
    fun clearAll() {
        words.clear(); custom.clear(); shortcuts.clear(); languageChoice.clear(); neverCorrect.clear(); bigrams.clear(); history.clear(); touch()
    }

    // ---- import / export (plain TSV; the user can read and edit it) ------------------------------------------

    fun exportTsv(includeLearned: Boolean = true): String {
        val sb = StringBuilder("# VaakBoard personal dictionary v1\n")
        for ((w, s) in words) if (includeLearned || s.explicit) sb.append("W\t${esc(w)}\t${s.count}\t${if (s.explicit) 1 else 0}\n")
        for ((k, v) in custom) sb.append("C\t${esc(k)}\t${esc(v)}\n")
        for ((k, v) in shortcuts) sb.append("S\t${esc(k)}\t${esc(v)}\n")
        for (p in neverCorrect) sb.append("P\t${esc(p)}\n")
        if (includeLearned) {
            for ((k, v) in languageChoice) sb.append("L\t${esc(k)}\t$v\n")
            for ((a, m) in bigrams) for ((b, c) in m) sb.append("B\t${esc(a)}\t${esc(b)}\t$c\n")
            for (h in history.values) sb.append("H\t${esc(h.text)}\t${esc(h.roman)}\t${h.count}\t${h.last}\n")
        }
        return sb.toString()
    }

    /** Returns the number of lines that were understood. Unknown or malformed lines are skipped, never fatal. */
    fun importTsv(text: String): Int {
        var ok = 0
        for (line in text.lineSequence()) {
            if (line.isBlank() || line.startsWith("#")) continue
            val p = line.split('\t')
            try {
                when (p[0]) {
                    "W" -> { words[UnicodeText.normalize(p[1])] = WordStat(p[2].toInt(), p[3] == "1", ++clock); ok++ }
                    "C" -> { custom[p[1]] = UnicodeText.normalize(p[2]); ok++ }
                    "S" -> { shortcuts[p[1]] = p[2]; ok++ }
                    "P" -> { neverCorrect += UnicodeText.normalize(p[1]); ok++ }
                    "L" -> { languageChoice[p[1]] = p[2].toInt().coerceIn(-4, 4); ok++ }
                    "H" -> {
                        val t = UnicodeText.normalize(p[1])
                        history[t] = HistoryEntry(t, p[2], RomanFold.fine(p[2]), p[3].toInt(), p[4].toLong()); clock = maxOf(clock, p[4].toLong()); ok++
                    }
                    "B" -> { bigrams.getOrPut(UnicodeText.normalize(p[1])) { HashMap() }[UnicodeText.normalize(p[2])] = p[3].toInt(); ok++ }
                }
            } catch (_: Exception) { /* skip malformed line */ }
        }
        // An imported file obeys the same budgets as learning does, however large it is.
        var guard = 0
        while (words.size > MAX_WORDS && words.values.any { !it.explicit } && guard++ < 50) evictWords()
        while (history.size > MAX_HISTORY && guard++ < 100) evictHistory()
        trimBigrams()
        touch()
        return ok
    }

    private companion object {
        const val MAX_HISTORY = 4000; const val MAX_WORD = 40; const val MAX_WORDS = 20000; const val MAX_PAIRS = 30000; const val TRIM_EVERY = 500
    }

    private fun esc(s: String) = s.replace('\t', ' ').replace('\n', ' ')
}
