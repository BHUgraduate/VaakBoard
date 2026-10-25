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

    private fun touch() { cachedLexicon = null }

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
    }

    fun removeWord(word: String) {
        val w = UnicodeText.normalize(word)
        words.remove(w); neverCorrect.remove(w); touch()
    }

    fun contains(word: String) = UnicodeText.normalize(word) in words
    fun allWords(): List<Pair<String, WordStat>> = words.entries.map { it.key to it.value }

    // ---- custom transliterations & shortcuts ------------------------------------------------------------

    fun addCustomTransliteration(roman: String, output: String) {
        val k = RomanFold.fine(roman); if (k.isEmpty()) return
        custom[k] = UnicodeText.normalize(output); addWord(output); touch()
    }
    fun customFor(roman: String): String? = custom[RomanFold.fine(roman)]
    fun removeCustomTransliteration(roman: String) { custom.remove(RomanFold.fine(roman)) }

    fun addShortcut(trigger: String, expansion: String) { shortcuts[trigger.lowercase()] = expansion }
    fun removeShortcut(trigger: String) { shortcuts.remove(trigger.lowercase()) }
    fun shortcutFor(trigger: String): String? = shortcuts[trigger.lowercase()]
    fun allShortcuts(): Map<String, String> = shortcuts

    // ---- language preference (mixed typing) -------------------------------------------------------------

    fun recordLanguageChoice(roman: String, chosenLatin: Boolean) {
        if (!learningEnabled) return
        val k = roman.lowercase()
        languageChoice[k] = ((languageChoice[k] ?: 0) + if (chosenLatin) 1 else -1).coerceIn(-4, 4)
    }
    /** >0 Latin, <0 Devanagari, 0 unknown. */
    fun languagePreference(roman: String): Int = languageChoice[roman.lowercase()] ?: 0

    // ---- autocorrect protection ---------------------------------------------------------------------------

    fun protectFromCorrection(word: String) { neverCorrect += UnicodeText.normalize(word) }
    fun isProtected(word: String) = UnicodeText.normalize(word) in neverCorrect

    // ---- personal next-word statistics --------------------------------------------------------------------

    fun learnPair(prev: String, next: String) {
        if (!learningEnabled) return
        val m = bigrams.getOrPut(UnicodeText.normalize(prev)) { HashMap() }
        val n = UnicodeText.normalize(next)
        m[n] = (m[n] ?: 0) + 1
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
        bigrams.clear(); languageChoice.clear(); touch()
    }
    fun clearAll() {
        words.clear(); custom.clear(); shortcuts.clear(); languageChoice.clear(); neverCorrect.clear(); bigrams.clear(); touch()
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
                    "B" -> { bigrams.getOrPut(UnicodeText.normalize(p[1])) { HashMap() }[UnicodeText.normalize(p[2])] = p[3].toInt(); ok++ }
                }
            } catch (_: Exception) { /* skip malformed line */ }
        }
        touch()
        return ok
    }

    private fun esc(s: String) = s.replace('\t', ' ').replace('\n', ' ')
}
