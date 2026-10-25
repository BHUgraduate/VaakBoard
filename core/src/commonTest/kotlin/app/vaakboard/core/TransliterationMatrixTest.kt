package app.vaakboard.core

import app.vaakboard.core.translit.*
import app.vaakboard.core.unicode.DevanagariValidator
import app.vaakboard.core.unicode.UnicodeText
import kotlin.test.*

/**
 * Systematic coverage with an *independent oracle*: the expected strings are built from separate IAST↔Devanagari
 * tables in this file, not from the engine's own tables.
 */
class TransliterationMatrixTest {
    private val sa = RomanToDevanagari(TranslitStyle.SANSKRIT)
    private val hi = RomanToDevanagari(TranslitStyle.HINDI)

    private val consonants = listOf(
        "k" to "क", "kh" to "ख", "g" to "ग", "gh" to "घ", "ṅ" to "ङ", "c" to "च", "ch" to "छ", "j" to "ज", "jh" to "झ", "ñ" to "ञ",
        "ṭ" to "ट", "ṭh" to "ठ", "ḍ" to "ड", "ḍh" to "ढ", "ṇ" to "ण", "t" to "त", "th" to "थ", "d" to "द", "dh" to "ध", "n" to "न",
        "p" to "प", "ph" to "फ", "b" to "ब", "bh" to "भ", "m" to "म", "y" to "य", "r" to "र", "l" to "ल", "v" to "व",
        "ś" to "श", "ṣ" to "ष", "s" to "स", "h" to "ह",
    )
    private val vowelSigns = listOf(
        "a" to "", "ā" to "ा", "i" to "ि", "ī" to "ी", "u" to "ु", "ū" to "ू", "ṛ" to "ृ", "ṝ" to "ॄ",
        "ḷ" to "ॢ", "ḹ" to "ॣ", "e" to "े", "ai" to "ै", "o" to "ो", "au" to "ौ",
    )

    /** Prefix "ā" forces strict-IAST semantics (e.g. "ch" is छ, never च+ह) and gives an unambiguous left context. */
    @Test fun everyConsonantWithEveryVowel() {
        var n = 0
        for ((cr, cd) in consonants) for ((vr, vd) in vowelSigns) {
            val roman = "ā$cr$vr"
            val expected = "आ$cd$vd"
            val got = sa.convertWord(roman)
            assertEquals(expected, got, roman); n++
            assertTrue(DevanagariValidator.isValid(got), roman)
        }
        assertEquals(33 * 14, n)
    }

    @Test fun everyConsonantPairMakesAConjunct() {
        var n = 0
        for ((c1r, c1d) in consonants) for ((c2r, c2d) in consonants) {
            if (c2r == "h") continue                      // "kh", "gh", … would parse as a different single consonant
            if (c1r == "j" && c2r == "ñ" || c1r == "j" && c2r == "n") continue  // "jn"/"jñ" is deliberately ज्ञ
            val roman = "ā$c1r${c2r}a"
            val expected = "आ$c1d्${c2d}"
            val got = sa.convertWord(roman)
            assertEquals(expected, got, roman); n++
            assertTrue(DevanagariValidator.isValid(got), roman)
        }
        assertTrue(n > 1000, "ran $n pairs")
    }

    @Test fun finalConsonantsTakeViramaInSanskritButNotHindi() {
        for ((cr, cd) in consonants.filter { it.first.length == 1 && it.first !in listOf("h") }) {
            assertEquals("आ$cd्", sa.convertWord("ā$cr"), "sa ā$cr")
        }
        assertEquals("घर", hi.convertWord("ghar"))
        assertEquals("सत्", sa.convertWord("sat"))
        assertEquals("सत", hi.convertWord("sat"))
    }

    private val lenient = listOf(
        // style, roman, expected
        Triple(TranslitStyle.HINDI, "bhaarat", "भारत"), Triple(TranslitStyle.HINDI, "kitaab", "किताब"),
        Triple(TranslitStyle.HINDI, "chhatri", "छत्रि"), Triple(TranslitStyle.HINDI, "ghar", "घर"),
        Triple(TranslitStyle.HINDI, "paanii", "पानी"), Triple(TranslitStyle.HINDI, "dost", "दोस्त"),
        Triple(TranslitStyle.HINDI, "gyaan", "ज्ञान"), Triple(TranslitStyle.HINDI, "shikshaa", "शिक्षा"),
        Triple(TranslitStyle.HINDI, "hindii", "हिंदी"), Triple(TranslitStyle.HINDI, "mandir", "मंदिर"),
        Triple(TranslitStyle.HINDI, "kambal", "कंबल"), Triple(TranslitStyle.HINDI, "chaand", "चांद"),
        Triple(TranslitStyle.HINDI, "ek", "एक"), Triple(TranslitStyle.HINDI, "aur", "और"),
        Triple(TranslitStyle.HINDI, "zindagii", "ज़िंदगी"), 
        Triple(TranslitStyle.HINDI, "hai", "है"), Triple(TranslitStyle.HINDI, "kyaa", "क्या"), Triple(TranslitStyle.HINDI, "accha", "अच्छा"),
        Triple(TranslitStyle.HINDI, "bahut", "बहुत"), Triple(TranslitStyle.HINDI, "aap", "आप"), Triple(TranslitStyle.HINDI, "mai", "मै"),
        Triple(TranslitStyle.HINDI, "tum", "तुम"), Triple(TranslitStyle.HINDI, "Namaste", "नमस्ते"), Triple(TranslitStyle.HINDI, "NAMASTE", "नमस्ते"),
        Triple(TranslitStyle.SANSKRIT, "dharma", "धर्म"), Triple(TranslitStyle.SANSKRIT, "karma", "कर्म"),
        Triple(TranslitStyle.SANSKRIT, "shaanti", "शान्ति"), Triple(TranslitStyle.SANSKRIT, "geetaa", "गीता"),
        Triple(TranslitStyle.SANSKRIT, "krta", "कृत"), Triple(TranslitStyle.SANSKRIT, "amrta", "अमृत"),
        Triple(TranslitStyle.SANSKRIT, "prthvii", "पृथ्वी"), Triple(TranslitStyle.SANSKRIT, "namah", "नमः"),
        Triple(TranslitStyle.SANSKRIT, "ramah", "रमः"), Triple(TranslitStyle.SANSKRIT, "raamah", "रामः"),
        Triple(TranslitStyle.SANSKRIT, "gacchati", "गच्छति"), Triple(TranslitStyle.SANSKRIT, "mantra", "मन्त्र"),
        Triple(TranslitStyle.SANSKRIT, "putra", "पुत्र"), Triple(TranslitStyle.SANSKRIT, "anya", "अन्य"),
        Triple(TranslitStyle.SANSKRIT, "hamsa", "हंस"), Triple(TranslitStyle.SANSKRIT, "vamsha", "वंश"),
        Triple(TranslitStyle.SANSKRIT, "jnaanam", "ज्ञानम्"), Triple(TranslitStyle.SANSKRIT, "kshetra", "क्षेत्र"),
        Triple(TranslitStyle.SANSKRIT, "kRRiShNa", "कृष्ण"),
        Triple(TranslitStyle.SANSKRIT, "kaTha", "कठ"), Triple(TranslitStyle.SANSKRIT, "paaNDava", "पाण्डव"),
        Triple(TranslitStyle.SANSKRIT, "Rama", "रम"), Triple(TranslitStyle.SANSKRIT, "OM", "ओम्"),
        Triple(TranslitStyle.SANSKRIT, "suuryaH", "सूर्यः"), Triple(TranslitStyle.SANSKRIT, "aMsha", "अंश"),
    )

    @Test fun lenientEverydaySpellings() {
        for ((style, roman, expected) in lenient) {
            val got = RomanToDevanagari(style).convertWord(roman)
            assertEquals(UnicodeText.normalize(expected), got, "$style $roman")
            assertTrue(DevanagariValidator.isValid(got), "$style $roman -> $got")
        }
    }

    @Test fun iastCapitalsAndMixedMarks() {
        assertEquals("\u090B", sa.convertWord("ṛ"))
        assertEquals("\u0960", sa.convertWord("ṝ"))
        assertEquals("\u0939\u093E\u0901", hi.convertWord("haam\u0310"))
        assertEquals("\u093D", sa.convertWord("'"))
        assertEquals("शिवोऽहम्", sa.convertWord("śivo'ham"))
    }

    @Test fun nuktaLettersAreBaseConsonantPlusNukta() {
        assertEquals("\u091C\u093C", hi.convertWord("z"))
        assertEquals("\u092B\u093C", hi.convertWord("f"))
        assertEquals("\u0915\u093C", hi.convertWord("q"))
        assertEquals("\u092B\u093C\u0932", hi.convertWord("fal"))
        // never the precomposed U+095x compatibility forms
        assertTrue(hi.convertWord("zindagii").none { it in '\u0958'..'\u095F' })
    }

    @Test fun decomposedIastInputIsNormalised() {
        // as many keyboards and pasteboards deliver them: base letter + combining mark
        assertEquals("कृष्ण", sa.convertWord("kr\u0323s\u0323n\u0323a"))
        assertEquals("शान्ति", sa.convertWord("s\u0301a\u0304nti"))
    }

    @Test fun deterministicAndIdempotentOnDevanagari() {
        val e = TransliterationEngine()
        // Devanagari typed into a Roman path is not transliterable: the engine leaves it alone.
        val c = e.candidates("धर्म", TranslitContext(TranslitStyle.SANSKRIT))
        assertEquals("धर्म", c.first().text)
    }
}
