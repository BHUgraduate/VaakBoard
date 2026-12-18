package app.vaakboard.core.translit

import app.vaakboard.core.lexicon.LexMatch
import app.vaakboard.core.lexicon.Lexicons
import app.vaakboard.core.personal.UserDictionary
import app.vaakboard.core.unicode.Dev
import app.vaakboard.core.unicode.UnicodeText

/** Where the previous word came from; drives the Hindi-vs-English decision for the next one. */
enum class PrevScript { NONE, DEVANAGARI, LATIN }

data class TranslitContext(
    val style: TranslitStyle,
    val mixedLanguage: Boolean = true,
    val prevScript: PrevScript = PrevScript.NONE,
    /** Two previous tokens both Latin → strongly assume an English run. */
    val englishRun: Boolean = false,
    /** Fields such as passwords, email and URL always bypass transliteration (handled by the session). */
    val forceLatin: Boolean = false,
)

/**
 * Latin → Devanagari for one typed word, returning ranked candidates.
 *
 * Pipeline (each step is a separate, testable concern):
 *  1. [RomanFold] normalises spelling variants (shanti / shaanti / śānti / shānti → one key).
 *  2. Lexicons (personal, then Hindi/Sanskrit/names) are searched by that key with a tolerance for typos.
 *  3. [RomanToDevanagari] always supplies a deterministic rule-based reading, so unknown words, names and
 *     long compounds still work — nothing depends on the dictionary being complete.
 *  4. Language detection decides whether the word is better left in Latin (mixed Hindi/English typing).
 */
class TransliterationEngine(
    private val lexicons: Lexicons = Lexicons.bundled,
    private val user: UserDictionary? = null,
) {
    private val hindiRules = RomanToDevanagari(TranslitStyle.HINDI)
    private val hindiLiteral = RomanToDevanagari(TranslitStyle.HINDI, hindiHeuristics = false)
    private val sanskritRules = RomanToDevanagari(TranslitStyle.SANSKRIT)

    fun rule(roman: String, style: TranslitStyle): String =
        (if (style == TranslitStyle.HINDI) hindiRules else sanskritRules).convertWord(roman)

    fun candidates(roman: String, ctx: TranslitContext, limit: Int = 6): List<Candidate> {
        if (roman.isEmpty()) return emptyList()
        if (ctx.forceLatin || !isTransliterable(roman)) return listOf(Candidate(roman, Source.LATIN, 10.0, isLatin = true))

        val out = LinkedHashMap<String, Candidate>()
        fun add(c: Candidate) { val prev = out[c.text]; if (prev == null || prev.score < c.score) out[c.text] = c }

        val fine = RomanFold.fine(roman)
        val typedGem = RomanFold.geminates(roman)
        val ruleText = rule(roman, ctx.style)
        // Explicit IAST (ā ṭ ś ṃ …) is a precise transcription: the dictionary may only confirm it, never overrule it
        // (ṭīkā is टीका, not ठीक; pañca is पञ्च, not पाँच). Either style's reading confirms it — IAST puts no inherent
        // vowel on a final consonant, so संस्कृतम् (with halant) is as faithful to "saṃskṛtam" as the bare Hindi form.
        val explicitIast = roman.any { it in IAST_LETTERS }
        val iastReadings = if (explicitIast) setOf(rule(roman, TranslitStyle.HINDI), rule(roman, TranslitStyle.SANSKRIT)) else emptySet()
        fun fromLexicon(m: LexMatch, bonus: Double, source: Source, weight: Double): Candidate {
            var c = scored(m, bonus, source, weight)
            c = c.copy(score = c.score - GEMINATE_COST * kotlin.math.abs(typedGem - m.entry.gem))
            if (explicitIast && c.text !in iastReadings) c = c.copy(score = c.score - IAST_MISMATCH_COST)
            return c
        }
        val stripSchwa = ctx.style == TranslitStyle.HINDI
        // Hindi writers drop inner schwas all the time (karna ~ karana), Sanskrit writers do not.
        val schwaCost = if (ctx.style == TranslitStyle.HINDI) 0.15 else 0.35

        // 1. the person's own custom transliterations and vocabulary
        user?.customFor(roman)?.let { add(Candidate(it, Source.USER_DICTIONARY, 9.0)) }
        user?.let { u ->
            val lex = u.asLexicon()
            for (m in lex.lookupRoman(fine, maxDistanceFor(fine), 4, stripSchwa, schwaCost))
                add(fromLexicon(m, 0.4, Source.USER_DICTIONARY, lex.weight(m.entry)))
        }

        // 2. bundled dictionaries. Hindi and names are stored with their written (Sanskritised) schwa, but are
        //    *spoken and typed* without a final one, so their comparison always ignores it.
        val sanskritFirst = ctx.style == TranslitStyle.SANSKRIT
        val pools = listOf(
            Triple(if (sanskritFirst) lexicons.sanskrit else lexicons.hindi, 0.15, if (sanskritFirst) stripSchwa else true),
            Triple(if (sanskritFirst) lexicons.hindi else lexicons.sanskrit, 0.0, if (sanskritFirst) true else stripSchwa),
            Triple(lexicons.names, -0.05, true),   // proper nouns rank below common words at equal distance
        )
        // A word known only from the subtitle corpus (tag "corpus" alone) is weak evidence against an English reading: corpora
        // are full of English written in Devanagari (ई for "I", मीटिंग for "meeting"). Curated words keep their full weight.
        val englishWeight = if (ctx.mixedLanguage) lexicons.english.get(roman.lowercase())?.let { lexicons.english.weight(it) } ?: 0.0 else 0.0
        for ((lex, bonus, strip) in pools)
            for (m in lex.lookupRoman(fine, maxDistanceFor(fine), 6, strip, schwaCost)) {
                var c = fromLexicon(m, bonus, Source.LEXICON, lex.weight(m.entry))
                if (englishWeight > 0.0 && m.entry.tags == CORPUS_ONLY) c = c.copy(score = c.score - CORPUS_ENGLISH_COST * englishWeight)
                add(c)
            }

        // 3. deterministic rules (always available)
        val agreeing = out[ruleText]
        if (agreeing != null && agreeing.source == Source.LEXICON) {
            // the dictionary and the spelling rules independently read the word the same way: strong evidence
            out[ruleText] = agreeing.copy(score = agreeing.score + AGREEMENT_BONUS)
        } else add(Candidate(ruleText, Source.RULES, RULE_SCORE))
        // Alternatives: the literal reading (no Hinglish heuristics) and the other style's reading.
        if (ctx.style == TranslitStyle.HINDI) {
            val literal = hindiLiteral.convertWord(roman)
            if (literal != ruleText) add(Candidate(literal, Source.RULES, RULE_SCORE - 0.15))
            // Hinglish final "i" is as often ी as ि (dosti, masti) — offer the long one.
            if (roman.endsWith("i", ignoreCase = true) && !roman.endsWith("ii", ignoreCase = true)) {
                val long = hindiRules.convertWord(roman + "i")
                if (long != ruleText) add(Candidate(long, Source.RULES, RULE_SCORE - 0.1))
            }
        }
        val alt = rule(roman, if (ctx.style == TranslitStyle.HINDI) TranslitStyle.SANSKRIT else TranslitStyle.HINDI)
        if (alt != ruleText) add(Candidate(alt, Source.RULES, RULE_SCORE - 0.3))

        // 4. mixed-language: keep Latin where it is more likely English
        if (ctx.mixedLanguage) add(latinCandidate(roman, ctx, out.values.maxOfOrNull { it.score } ?: RULE_SCORE))

        val ranked = out.values.sortedByDescending { it.score }
        val top = ranked.first().score
        // Drop dictionary near-misses that are far behind the leader; rules and Latin always stay available.
        return ranked.filter { it.source != Source.LEXICON || it.score >= top - PRUNE_GAP }.take(limit)
    }

    /** Best single choice — what Space commits. */
    fun best(roman: String, ctx: TranslitContext): String = candidates(roman, ctx, 1).first().text

    private fun scored(m: LexMatch, bonus: Double, source: Source, weight: Double) =
        Candidate(m.entry.word, source, 0.45 * weight - 1.2 * m.distance + bonus + 0.05)

    private fun maxDistanceFor(fine: String) = if (fine.length <= 3) 0.3 else if (fine.length <= 5) 0.95 else 1.45

    private fun latinCandidate(roman: String, ctx: TranslitContext, topDevScore: Double): Candidate {
        val lower = roman.lowercase()
        val pref = user?.languagePreference(lower) ?: 0
        // While the Indic dictionaries are still loading (keyboard just started), English evidence alone must not outvote the
        // spelling rules — otherwise "te" would stay Latin in Sanskrit mode for the first seconds. Rules decide until then.
        val eng = if (lexicons.nonBlocking && !lexicons.ready) null else lexicons.english.get(lower)
        var s = Double.NEGATIVE_INFINITY
        if (eng != null) {
            val w = lexicons.english.weight(eng)
            // Rare words at the tail of the list (Wikipedia-derived: "uttar", "pradesh") are mostly Indian words in Latin
            // spelling, not English the writer meant: their evidence is weak, common English words keep their full weight.
            s = -0.1 + 0.8 * w
            // Context counts in proportion to how English the word really is: "to" follows English readily, "ja" does not.
            when {
                ctx.englishRun -> s += 0.55 * w
                ctx.prevScript == PrevScript.LATIN -> s += 0.35 * w
                ctx.prevScript == PrevScript.DEVANAGARI -> s -= 0.15
                // No context yet: loan words such as "sanskrit"/"hindi" should lean to the native script.
                ctx.prevScript == PrevScript.NONE -> s -= if (ctx.style == TranslitStyle.SANSKRIT) 0.3 else 0.1
            }
        } else if (isAcronymOrIdentifier(roman)) {
            s = 5.0
        }
        if (isAcronymOrIdentifier(roman)) s = maxOf(s, 5.0)      // NASA, abc123: Latin even when a Devanagari word matches
        if (pref > 0) s = maxOf(s, topDevScore + 0.3 * pref)
        if (pref < 0 && s > Double.NEGATIVE_INFINITY) s -= 0.5 * -pref
        // A word with no English reading stays available as a manual choice, ranked last.
        if (s == Double.NEGATIVE_INFINITY) s = -3.0
        return Candidate(roman, Source.LATIN, s, isLatin = true)
    }

    companion object {
        const val RULE_SCORE = -0.08
        private val CORPUS_ONLY = setOf("corpus")
        private const val CORPUS_ENGLISH_COST = 0.9
        private const val PRUNE_GAP = 0.8
        private const val AGREEMENT_BONUS = 0.12
        private const val GEMINATE_COST = 0.9
        private const val IAST_MISMATCH_COST = 1.2
        private const val IAST_LETTERS = "āīūṛṝḷḹṅñṭḍṇśṣṃṁḥ"

        /** Letters, combining marks, and the few punctuation characters ITRANS/IAST put inside words. */
        fun isRomanWordChar(c: Char): Boolean =
            c in 'a'..'z' || c in 'A'..'Z' || c.code in 0xC0..0x24F || c.code in 0x1E00..0x1EFF ||
                c.code in 0x300..0x36F || c == '\'' || c == '’' || c == 'ʼ' || c == '~' || c == '^'

        private fun isAcronymOrIdentifier(s: String): Boolean {
            val letters = s.filter { it.isLetter() }
            if (letters.length >= 2 && letters.all { it.isUpperCase() }) return true      // "NASA", "OK"
            if (s.drop(1).any { it.isUpperCase() } && s.any { it.isLowerCase() } && s.none { it in "TDNSMH" }) return true // camelCase
            return s.any { it.isDigit() }
        }

        fun isTransliterable(s: String) = s.isNotEmpty() && s.none { it.isDigit() || it == '@' || it == '/' || it == ':' } &&
            s.none { Dev.isDevanagari(it) }
    }
}
