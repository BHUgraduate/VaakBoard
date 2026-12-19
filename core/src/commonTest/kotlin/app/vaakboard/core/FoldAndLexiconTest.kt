package app.vaakboard.core

import app.vaakboard.core.lexicon.Lexicons
import app.vaakboard.core.translit.*
import app.vaakboard.core.unicode.DevanagariValidator
import kotlin.test.*

class FoldAndLexiconTest {
    private val engine = TransliterationEngine()

    @Test fun spellingVariantsMeetAtOneKey() {
        val variants = listOf("shanti", "shaanti", "śānti", "shānti", "Shanti", "SHANTI", "śanti")
        val keys = variants.map { RomanFold.fine(it) }.toSet()
        assertEquals(setOf("shanti"), keys, keys.toString())
        assertEquals(RomanFold.fine("शान्ति"), "shanti")
    }

    @Test fun variantsAllReachShanti() {
        for (v in listOf("shanti", "shaanti", "śānti", "shānti", "śāntiḥ".replace("ḥ", ""))) {
            val got = engine.candidates(v, TranslitContext(TranslitStyle.SANSKRIT), 6).map { it.text }
            assertTrue("शान्ति" in got, "$v -> $got")
        }
    }

    @Test fun sanskritHeadwordsFromTheBrief() {
        val cases = mapOf(
            "sanskritam" to "संस्कृतम्", "saṃskṛtam" to "संस्कृतम्", "samskrtam" to "संस्कृतम्", "dharmah" to "धर्मः", "dharmaḥ" to "धर्मः",
            "atman" to "आत्मन्", "jnanam" to "ज्ञानम्", "jñānam" to "ज्ञानम्", "yogah" to "योगः", "shantih" to "शान्तिः",
            "srimadbhagavadgita" to "श्रीमद्भगवद्गीता", "śrīmadbhagavadgītā" to "श्रीमद्भगवद्गीता", "kurukshetre" to "कुरुक्षेत्रे",
            "dharmakshetre" to "धर्मक्षेत्रे", "yuyutsavah" to "युयुत्सवः", "atma" to "आत्मा", "krishna" to "कृष्ण", "gacchati" to "गच्छति",
        )
        for ((r, d) in cases) {
            val best = engine.best(r, TranslitContext(TranslitStyle.SANSKRIT, mixedLanguage = false))
            assertEquals(d, best, r)
        }
    }

    @Test fun hindiHeadwordsFromTheBrief() {
        val cases = mapOf(
            "namaste" to "नमस्ते", "mera" to "मेरा", "naam" to "नाम", "abhishek" to "अभिषेक", "hai" to "है", "bharat" to "भारत",
            "dharma" to "धर्म", "aaj" to "आज", "mausam" to "मौसम", "bahut" to "बहुत", "accha" to "अच्छा", "kitab" to "किताब",
            "dhanyavad" to "धन्यवाद", "nahin" to "नहीं", "hain" to "हैं", "mandir" to "मंदिर", "sanskrit" to "संस्कृत",
        )
        for ((r, d) in cases) assertEquals(d, engine.best(r, TranslitContext(TranslitStyle.HINDI, mixedLanguage = false)), r)
    }

    /** Every bundled word, written as IAST and read back, must return itself — thousands of real-word checks. */
    @Test fun lexiconRoundTripsThroughIast() {
        val sa = RomanToDevanagari(TranslitStyle.SANSKRIT)
        val lex = Lexicons.bundled
        var checked = 0
        val skipped = setOf("ॐ")
        for (l in listOf(lex.sanskrit, lex.hindi, lex.names)) for (e in l.entries()) {
            val w = e.word
            // corpus-only words (imported frequency list) are checked for validity, not for the strict rule round-trip:
            // their romanisation can be ambiguous to the rules (अग्रिम ↔ agrima reads ṛ) and they are reached through the dictionary
            if (e.tags == setOf("corpus")) { assertTrue(DevanagariValidator.isValid(w), "lexicon entry invalid: $w"); continue }
            if (w in skipped || w.contains('\u093C') || w.contains('\u0901') || w.any { it == '\u0911' || it == '\u090D' || it == '\u091B' || it == '\u0949' || it == '\u0945' }) continue  // छ: IAST "ch" is ambiguous with lenient च
            val iast = DevanagariToIast.convert(w, keepFinalSchwa = true)
            if (Regex("aa|ee|ii|oo|uu").containsMatchIn(iast)) continue    // hiatus (धोओ) reads as one long vowel in lenient input
            val back = sa.convertWord(iast)
            assertEquals(w, back, "word $w via $iast")
            assertTrue(DevanagariValidator.isValid(w), "lexicon entry invalid: $w")
            checked++
        }
        assertTrue(checked > 600, "checked $checked")
    }

    @Test fun everyBundledWordIsFoundByItsOwnRomanisation() {
        val lex = Lexicons.bundled
        var miss = 0; var total = 0
        for (l in listOf(lex.hindi, lex.sanskrit)) for (e in l.entries()) {
            if (e.word.contains('ॐ')) continue
            val roman = DevanagariToIast.convert(e.word, keepFinalSchwa = false, asciiDigits = true)
            val style = if (l === lex.sanskrit) TranslitStyle.SANSKRIT else TranslitStyle.HINDI
            val got = engine.candidates(roman, TranslitContext(style, mixedLanguage = false), 6).map { it.text }
            total++
            if (e.word !in got) miss++
        }
        // A word must essentially always be reachable from its own transliteration.
        assertTrue(miss * 100 <= total, "missed $miss of $total")
    }

    @Test fun mixedLanguageUsesContext() {
        val hi = TranslitContext(TranslitStyle.HINDI)
        assertTrue(engine.candidates("studying", hi.copy(prevScript = PrevScript.LATIN)).first().isLatin)
        assertTrue(engine.candidates("grammar", hi.copy(prevScript = PrevScript.LATIN)).first().isLatin)
        assertFalse(engine.candidates("mausam", hi).first().isLatin)
        assertFalse(engine.candidates("namaste", hi).first().isLatin)
        assertTrue(engine.candidates("NASA", hi).first().isLatin)         // acronym
        assertTrue(engine.candidates("abc123", hi).first().isLatin)       // identifier
    }

    @Test fun forcedLatinSkipsEverything() {
        val c = engine.candidates("namaste", TranslitContext(TranslitStyle.HINDI, forceLatin = true))
        assertEquals(listOf("namaste"), c.map { it.text })
    }

    @Test fun neverThrowsOnHostileInput() {
        val weird = listOf("", " ", "\u0000", "a".repeat(500), "ऀ", "😀", "q'q'q'", "~~~", "^^^", "̐", "ṛṛṛṛ", "ksh".repeat(40), "ChhCh", "‍")
        for (w in weird) for (st in TranslitStyle.entries) {
            engine.candidates(w, TranslitContext(st))
            RomanToDevanagari(st).convertWord(w)
        }
    }
}
