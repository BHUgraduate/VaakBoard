package app.vaakboard.core.translit

import app.vaakboard.core.unicode.Dev
import app.vaakboard.core.unicode.UnicodeText

/** Whole-text conversion for selected text and imports (the typing path uses InputSession instead). */
class TextConverter(private val engine: TransliterationEngine = TransliterationEngine()) {

    /** Latin → Devanagari, token by token, keeping English where context says it is English. */
    fun latinToDevanagari(text: String, style: TranslitStyle, mixed: Boolean = true): String {
        val out = StringBuilder()
        var i = 0
        var prev = PrevScript.NONE
        var prevPrev = PrevScript.NONE
        while (i < text.length) {
            val c = text[i]
            if (TransliterationEngine.isRomanWordChar(c) && !(c in "'’ʼ~^")) {
                var j = i
                while (j < text.length && TransliterationEngine.isRomanWordChar(text[j])) j++
                val word = text.substring(i, j)
                val ctx = TranslitContext(style, mixed, prev, englishRun = prev == PrevScript.LATIN && prevPrev == PrevScript.LATIN)
                val best = engine.candidates(word, ctx, 1).first()
                out.append(best.text)
                prevPrev = prev; prev = if (best.isLatin) PrevScript.LATIN else PrevScript.DEVANAGARI
                i = j
            } else if (c == '.' && out.isNotEmpty() && Dev.isWordChar(out.last())) { out.append(Dev.DANDA); i++ }
            else { out.append(c); i++ }
        }
        return out.toString()
    }

    fun devanagariToIast(text: String, keepFinalSchwa: Boolean = true): String = DevanagariToIast.convert(text, keepFinalSchwa)

    /** IAST (or any lenient Roman) → Devanagari with Sanskrit rules; Latin that is not Sanskrit is left alone only if [mixed]. */
    fun iastToDevanagari(text: String): String = latinToDevanagari(UnicodeText.normalize(text), TranslitStyle.SANSKRIT, mixed = false)
}
