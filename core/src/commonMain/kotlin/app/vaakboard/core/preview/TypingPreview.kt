package app.vaakboard.core.preview

import app.vaakboard.core.autocorrect.AutoCorrector
import app.vaakboard.core.personal.UserDictionary
import app.vaakboard.core.predict.PredictionEngine
import app.vaakboard.core.session.BufferEditor
import app.vaakboard.core.session.InputMode
import app.vaakboard.core.session.InputSession
import app.vaakboard.core.session.SessionSettings
import app.vaakboard.core.translit.DevanagariToIast
import app.vaakboard.core.translit.Mapping
import app.vaakboard.core.translit.RomanToDevanagari
import app.vaakboard.core.translit.TransliterationEngine
import app.vaakboard.core.translit.TranslitStyle
import app.vaakboard.core.unicode.Dev

/** How one typed word was turned into output, for the "how it was read" chips. */
data class WordExplanation(
    /** The word as typed. */
    val input: String,
    /** What the keyboard actually produced for it (dictionary, rules or Latin). */
    val output: String,
    /** The rule reading, syllable by syllable. Empty for English / Latin words. */
    val mappings: List<Mapping>,
    /** True when the produced word differs from the plain rule reading — a dictionary or learned word won. */
    val fromDictionary: Boolean,
    /** True when the word was kept in Latin (English inside Hindi, or English mode). */
    val keptLatin: Boolean,
)

data class PreviewResult(val output: String, val words: List<WordExplanation>)

/**
 * The live preview of the companion app: replays typed text through a real [InputSession] (same engine, dictionaries, mixed-language
 * logic and mode behaviour as the keyboard) on an in-memory field, and explains each word with [RomanToDevanagari.explain].
 *
 * It never learns: the session runs with learning off on a throw-away personal dictionary, so experimenting in the preview cannot
 * change what the keyboard suggests. Nothing here keeps the text after [render] returns.
 */
class TypingPreview(
    private val engine: TransliterationEngine = TransliterationEngine(),
    private val predictor: PredictionEngine = PredictionEngine.bundled(),
) {
    private val hindiRules = RomanToDevanagari(TranslitStyle.HINDI)
    private val sanskritRules = RomanToDevanagari(TranslitStyle.SANSKRIT)

    fun render(input: String, mode: InputMode): PreviewResult {
        if (input.isEmpty()) return PreviewResult("", emptyList())
        // Devanagari mode is the InScript layout: its keys *are* Devanagari letters, so Roman text typed on another keyboard has no
        // meaning there. The preview shows Devanagari as written and explains how it reads.
        if (mode == InputMode.DEVANAGARI) return PreviewResult(input, explain(input, input, mode))
        val editor = BufferEditor()
        val session = InputSession(editor, engine, predictor, AutoCorrector(), UserDictionary(), SessionSettings(mode = mode, predictions = false))
        session.learnFromTyping = false
        session.autoCapitalize = false
        for (c in input) when (c) {
            ' ' -> session.onSpace()
            '\n' -> session.onEnter()
            else -> session.onChar(c)
        }
        session.flush()
        val output = editor.text
        return PreviewResult(output, explain(input, output, mode))
    }

    /** Pairs typed words with produced words (both split on whitespace) and explains each pair. */
    private fun explain(input: String, output: String, mode: InputMode): List<WordExplanation> {
        val ins = input.split(SPACE).filter { it.isNotEmpty() }
        val outs = output.split(SPACE).filter { it.isNotEmpty() }
        val paired = ins.size == outs.size
        return ins.mapIndexed { i, word ->
            val produced = if (paired) outs[i] else ""
            explainWord(word, produced, mode)
        }
    }

    private fun explainWord(word: String, produced: String, mode: InputMode): WordExplanation {
        // Devanagari typed directly: explain it the other way round, syllable → IAST.
        if (Dev.containsDevanagari(word))
            return WordExplanation(word, word, aksharas(word).map { Mapping(DevanagariToIast.convert(it, keepFinalSchwa = true), it) }, false, false)
        if (mode == InputMode.DEVANAGARI) return WordExplanation(word, word, emptyList(), false, true)
        val core = word.trimEnd { !it.isLetter() && it != '\'' }
        val keptLatin = mode == InputMode.ENGLISH || (produced.isNotEmpty() && !Dev.containsDevanagari(produced) && mode != InputMode.IAST)
        if (keptLatin || core.isEmpty()) return WordExplanation(word, produced, emptyList(), false, true)
        val rules = if (mode == InputMode.HINDI) hindiRules else sanskritRules
        var maps = rules.explain(core)
        val ruleText = maps.joinToString("") { it.devanagari }
        if (mode == InputMode.IAST) maps = maps.map { Mapping(it.roman, DevanagariToIast.convert(it.devanagari, keepFinalSchwa = true)) }
        val producedCore = produced.trimEnd { !it.isLetter() && !Dev.isWordChar(it) }
        val compareTo = if (mode == InputMode.IAST) DevanagariToIast.convert(ruleText, keepFinalSchwa = true) else ruleText
        return WordExplanation(word, produced, maps, producedCore.isNotEmpty() && producedCore != compareTo, false)
    }

    companion object {
        private val SPACE = Regex("\\s+")

        /** Splits Devanagari into written syllables: consonants joined by virama, then vowel sign and marks. Other text is per character. */
        fun aksharas(s: String): List<String> {
            val out = ArrayList<String>()
            var i = 0
            while (i < s.length) {
                val start = i
                val c = s[i]
                if (Dev.isConsonant(c)) {
                    i++
                    while (i < s.length) {
                        val n = s[i]
                        if (n == Dev.NUKTA) { i++; continue }
                        if (n == Dev.VIRAMA) {
                            i++
                            if (i < s.length && (s[i] == Dev.ZWJ || s[i] == Dev.ZWNJ)) i++
                            if (i < s.length && Dev.isConsonant(s[i])) { i++; continue }
                            break
                        }
                        break
                    }
                    if (i < s.length && Dev.isMatra(s[i])) i++
                } else i++
                while (i < s.length && (Dev.isSign(s[i]) || Dev.isVedicMark(s[i]))) i++
                out += s.substring(start, i)
            }
            return out
        }
    }
}
