package app.vaakboard.core.translit

import app.vaakboard.core.unicode.Dev
import app.vaakboard.core.unicode.UnicodeText

/** Whole-text conversion for selected text and imports (the typing path uses InputSession instead). */
class TextConverter(private val engine: TransliterationEngine = TransliterationEngine()) {

    private class Tok(val roman: String, val text: String, val latin: Boolean, val nearTie: Boolean, val unambiguousEnglish: Boolean)

    /**
     * Latin → Devanagari, token by token, keeping English where context says it is English. Like the typing path, a
     * word that was ambiguous ("is", "to", "sanskrit") is put back to Latin when the word after it is plainly English.
     */
    fun latinToDevanagari(text: String, style: TranslitStyle, mixed: Boolean = true): String {
        val parts = ArrayList<Any>()          // String (verbatim) or Tok
        var i = 0
        var prev = PrevScript.NONE
        var prevPrev = PrevScript.NONE
        while (i < text.length) {
            val c = text[i]
            if (TransliterationEngine.isRomanWordChar(c) && c !in "'’ʼ~^") {
                var j = i
                while (j < text.length && TransliterationEngine.isRomanWordChar(text[j])) j++
                val word = text.substring(i, j)
                val ctx = TranslitContext(style, mixed, prev, englishRun = prev == PrevScript.LATIN && prevPrev == PrevScript.LATIN)
                val cands = engine.candidates(word, ctx, 6)
                val best = cands.first()
                val nearTie = !best.isLatin && cands.any { it.isLatin && it.score > -1.0 && it.score >= best.score - 0.45 }
                val englishOnly = cands.none { it.source == Source.LEXICON || it.source == Source.USER_DICTIONARY }
                parts += Tok(word, best.text, best.isLatin, nearTie, best.isLatin && englishOnly)
                prevPrev = prev; prev = if (best.isLatin) PrevScript.LATIN else PrevScript.DEVANAGARI
                i = j
            } else {
                val last = parts.lastOrNull()
                if (c == '.' && last is Tok && !last.latin) parts += Dev.DANDA.toString() else parts += c.toString()
                if (!c.isWhitespace()) { prevPrev = PrevScript.NONE; prev = PrevScript.NONE }
                i++
            }
        }
        val out = StringBuilder()
        for ((k, p) in parts.withIndex()) {
            if (p is String) { out.append(p); continue }
            p as Tok
            // look back across a single space: previous word ambiguous + this word unambiguously English → flip it
            if (p.unambiguousEnglish && k >= 2 && parts[k - 1] == " " && out.length >= 1) {
                val before = parts[k - 2]
                if (before is Tok && !before.latin && before.nearTie && out.endsWith(before.text + " ")) {
                    out.setLength(out.length - before.text.length - 1)
                    out.append(before.roman).append(' ')
                }
            }
            out.append(p.text)
        }
        return out.toString()
    }

    fun devanagariToIast(text: String, keepFinalSchwa: Boolean = true): String = DevanagariToIast.convert(text, keepFinalSchwa)

    /** IAST (or any lenient Roman) → Devanagari with Sanskrit rules; Latin that is not Sanskrit is left alone only if [mixed]. */
    fun iastToDevanagari(text: String): String = latinToDevanagari(UnicodeText.normalize(text), TranslitStyle.SANSKRIT, mixed = false)
}
