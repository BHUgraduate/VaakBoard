package app.vaakboard.core.symbols

import app.vaakboard.core.lexicon.Lexicons
import app.vaakboard.core.personal.UserDictionary
import app.vaakboard.core.session.InputMode
import app.vaakboard.core.translit.DevanagariToIast
import app.vaakboard.core.translit.RomanFold
import app.vaakboard.core.unicode.Dev
import app.vaakboard.core.unicode.UnicodeText

/**
 * Cleans up what the platform recogniser returned. Mainstream recognisers have no Sanskrit model, so Sanskrit dictation
 * arrives as Hindi: words are spelled the Hindi way (संस्कृत्तम, धर्मा, गच्छती). Where a recognised word is unknown to every
 * dictionary but sounds like a known Sanskrit word (small distance on the folded key) it is replaced by that word.
 * This is a repair, not recognition: it cannot invent words the lexicon does not contain, and it leaves anything it
 * is unsure about exactly as heard.
 */
class VoicePostProcessor(private val lexicons: Lexicons = Lexicons.bundled, private val user: UserDictionary? = null) {

    fun process(raw: String, mode: InputMode): String {
        val cleaned = UnicodeText.normalize(raw).replace(Regex("\\s+"), " ").trim()
        val fixed = if (mode == InputMode.SANSKRIT || mode == InputMode.IAST) cleaned.split(' ').joinToString(" ") { snap(it) } else cleaned
        return if (mode == InputMode.IAST) DevanagariToIast.convert(fixed, keepFinalSchwa = true) else fixed
    }

    private fun snap(word: String): String {
        val core = word.trim { !Dev.isDevanagari(it) }
        if (core.length < 3 || core.any { !Dev.isDevanagari(it) }) return word
        if (lexicons.sanskrit.contains(core) || lexicons.names.contains(core) || user?.contains(core) == true) return word
        val best = lexicons.sanskrit.lookupRoman(RomanFold.fine(core), maxDistance = 0.7, limit = 3, stripFinalSchwa = false, schwaCost = 0.2)
            .filter { it.entry.word.length >= 3 && "cmp" !in it.entry.tags }
            .minByOrNull { it.distance - 0.001 * it.entry.freq / 1000.0 } ?: return word
        // A known *Hindi* word is not "wrong Sanskrit": keep it.
        if (lexicons.hindi.contains(core)) return word
        return word.replace(core, best.entry.word)
    }
}
