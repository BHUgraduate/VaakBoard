package app.vaakboard.core

import app.vaakboard.core.translit.*
import app.vaakboard.core.unicode.DevanagariValidator
import kotlin.test.*

/**
 * Every transliteration defect found in the audit lives here with the exact input that exposed it,
 * so it cannot silently return.
 */
class RegressionTranslitTest {
    private val hi = RomanToDevanagari(TranslitStyle.HINDI)
    private val sa = RomanToDevanagari(TranslitStyle.SANSKRIT)
    private val engine = TransliterationEngine()
    private fun best(w: String, style: TranslitStyle) = engine.best(w, TranslitContext(style))

    private fun check(rules: RomanToDevanagari, cases: Map<String, String>) {
        for ((roman, expected) in cases) {
            val got = rules.convertWord(roman)
            assertEquals(expected, got, roman)
            assertTrue(DevanagariValidator.isValid(got), "$roman → $got")
        }
    }

    @Test fun retroflexHarmonyAfterSibilant() {
        check(sa, mapOf(
            "drishti" to "दृष्टि", "srishti" to "सृष्टि", "vishnu" to "विष्णु", "krishna" to "कृष्ण", "ashtami" to "अष्टमि",
            "kasht" to "कष्ट्", "nishtha" to "निष्ठ", "pratishtha" to "प्रतिष्ठ", "shreshtha" to "श्रेष्ठ", "rashtra" to "रष्ट्र",
        ))
        check(hi, mapOf("vishnu" to "विष्णु", "krishna" to "कृष्ण", "kasht" to "कष्ट", "nishtha" to "निष्ठ", "pratishtha" to "प्रतिष्ठ"))
    }

    @Test fun prashnaKeepsPalatalSibilant() {
        check(hi, mapOf("prashna" to "प्रश्न"))
        check(sa, mapOf("prashna" to "प्रश्न", "shaanti" to "शान्ति"))
        assertEquals("शांति", best("shanti", TranslitStyle.HINDI))     // sh + vowel is never turned retroflex
    }

    @Test fun explicitSibilantsAreTrusted() {
        check(sa, mapOf("śt" to "श्त्", "ṣṭ" to "ष्ट्", "śāntiḥ" to "शान्तिः"))
    }

    @Test fun vocalicRFromPlainRi() {
        check(sa, mapOf("drishti" to "दृष्टि", "prakriti" to "प्रकृति", "amrit" to "अमृत्", "smriti" to "स्मृति", "vrikshaH" to "वृक्षः"))
        check(hi, mapOf("prakriti" to "प्रकृति", "kripa" to "कृपा", "amrit" to "अमृत", "drishti" to "दृष्टि"))
    }

    @Test fun triPriShriAndRiyStayRI() {
        check(hi, mapOf("trishul" to "त्रिशुल", "priya" to "प्रिया", "kriya" to "क्रिया"))
        assertEquals("श्री", best("shri", TranslitStyle.HINDI))
    }

    @Test fun ritualAndBritishNeverProduceInvalidDevanagari() {
        for (w in listOf("british", "ritual", "grid", "drive", "friend", "trip", "print")) {
            assertTrue(DevanagariValidator.isValid(hi.convertWord(w)), w)
            assertTrue(DevanagariValidator.isValid(sa.convertWord(w)), w)
        }
    }

    @Test fun explicitIastBeatsDictionaryNeighbours() {
        for (style in TranslitStyle.entries) {
            assertEquals("टीका", best("ṭīkā", style), "ṭīkā")
            assertEquals("पञ्च", best("pañca", style), "pañca")
            assertEquals("ऌ", best("ḷ", style), "ḷ")
            assertEquals("शान्तिः", best("śāntiḥ", style), "śāntiḥ")
            assertEquals("संस्कृतम्", best("saṃskṛtam", style), "saṃskṛtam")
        }
    }

    @Test fun doubledConsonantsAreNotFoldedAway() {
        assertEquals("उत्तर", hi.convertWord("uttar"))
        assertEquals("उत्तर", best("uttar", TranslitStyle.HINDI))
        assertEquals("उतरा", best("utar", TranslitStyle.HINDI))
        assertEquals("बच्चा", best("bachcha", TranslitStyle.HINDI))
    }

    @Test fun finalYAfterConsonantIsLongI() {
        assertTrue(hi.convertWord("mummy").endsWith("ी"))
        assertEquals("भय", hi.convertWord("bhay"))             // after a vowel it stays य
    }

    @Test fun rareLatinWordsDoNotBeatTheNativeReading() {
        // "uttar" is in the English list only as part of "Uttar Pradesh"; as a typed word in Hindi mode it is उत्तर
        assertFalse(engine.candidates("uttar", TranslitContext(TranslitStyle.HINDI), 1).first().isLatin)
    }
}

class HinglishRegressionTest {
    private val engine = TransliterationEngine()
    private fun hi(w: String) = engine.best(w, TranslitContext(TranslitStyle.HINDI))

    @Test fun finalNasalAndFinalHAreForgiven() {
        val cases = mapOf("mai" to "मैं", "main" to "मैं", "nahi" to "नहीं", "nahin" to "नहीं", "toh" to "तो", "hoon" to "हूँ", "hun" to "हूँ",
            "haan" to "हाँ", "hain" to "हैं", "mein" to "में", "kyun" to "क्यूँ")
        for ((r, d) in cases) assertEquals(d, hi(r), r)
    }
}
