package app.vaakboard.core

import app.vaakboard.core.translit.*
import app.vaakboard.core.unicode.DevanagariValidator
import kotlin.test.*

class RulesTest {
    private val hi = RomanToDevanagari(TranslitStyle.HINDI)
    private val sa = RomanToDevanagari(TranslitStyle.SANSKRIT)

    @Test fun iastSanskrit() {
        val cases = mapOf(
            "saṃskṛtam" to "संस्कृतम्", "śāntiḥ" to "शान्तिः", "jñānam" to "ज्ञानम्", "ātmā" to "आत्मा",
            "dharmaḥ" to "धर्मः", "yogaḥ" to "योगः", "ātman" to "आत्मन्", "śrīmadbhagavadgītā" to "श्रीमद्भगवद्गीता",
            "dharma" to "धर्म", "kṣetre" to "क्षेत्रे", "kuru" to "कुरु", "samavetā" to "समवेता", "yuyutsavaḥ" to "युयुत्सवः",
            "kṛṣṇa" to "कृष्ण", "ṛgveda" to "ऋग्वेद", "oṃ" to "ओं",
        )
        for ((r, d) in cases) assertEquals(d, sa.convertWord(r), r)
    }

    @Test fun everydayHindi() {
        assertEquals("नमस्ते", hi.convertWord("namaste"))
        assertEquals("है", hi.convertWord("hai"))
        assertEquals("नाम", hi.convertWord("naam"))
    }

    @Test fun allOutputsAreValid() {
        for (w in listOf("namaste","dharmaH","kriShNa","aShTa","chhatra","gyaan","sanskrit","hindi","ksha","jnana","svaaha","Dharma","OM")) {
            assertTrue(DevanagariValidator.isValid(hi.convertWord(w)), w)
            assertTrue(DevanagariValidator.isValid(sa.convertWord(w)), w)
        }
    }
}
