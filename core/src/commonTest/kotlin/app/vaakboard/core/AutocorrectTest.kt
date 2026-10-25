package app.vaakboard.core

import app.vaakboard.core.autocorrect.*
import app.vaakboard.core.lexicon.Lexicons
import app.vaakboard.core.personal.UserDictionary
import kotlin.test.*

class AutocorrectTest {
    private val ac = AutoCorrector()

    @Test fun fixesAnObviousHindiTypo() {
        val c = ac.correctDevanagari("धन्यवद", sanskritMode = false)
        assertNotNull(c); assertEquals("धन्यवाद", c.replacement)
    }

    @Test fun neverTouchesKnownWords() {
        for (w in listOf("नमस्ते", "संस्कृतम्", "धर्मः", "भारत", "अभिषेक")) assertNull(ac.correctDevanagari(w, false), w)
    }

    @Test fun neverTouchesCompoundsNamesMantrasOrLongWords() {
        for (w in listOf(
            "श्रीमद्भगवद्गीता", "धर्मशास्त्रम्", "धर्मक्षेत्रकुरुक्षेत्र", "तत्त्वमसि", "ब्रह्मास्मि", "ॐभूर्भुवःस्वः",
            "अ॒ग्निमी॑ळे", "सत्यमेवजयते", "कर्मण्येवाधिकारस्ते", "विश्वामित्रवसिष्ठ", "पाणिनीयव्याकरणम्",
        )) assertNull(ac.correctDevanagari(w, true), w)
    }

    @Test fun sanskritModeIsStricterThanHindi() {
        val hindi = ac.correctDevanagari("धन्यवद", false)
        val sanskrit = ac.correctDevanagari("धन्यवद", true)
        assertNotNull(hindi)
        assertTrue(sanskrit == null || sanskrit.confidence <= hindi.confidence)
    }

    @Test fun offAndConservativeLevels() {
        assertNull(AutoCorrector(level = CorrectionLevel.OFF).correctDevanagari("धन्यवद", false))
        assertNull(AutoCorrector(level = CorrectionLevel.CONSERVATIVE).correctDevanagari("धन्यवद", false))
    }

    @Test fun userWordsAndProtectionWin() {
        val u = UserDictionary(); u.addWord("धन्यवद")
        assertNull(AutoCorrector(user = u).correctDevanagari("धन्यवद", false))
        val u2 = UserDictionary(); u2.protectFromCorrection("धन्यवद")
        assertNull(AutoCorrector(user = u2).correctDevanagari("धन्यवद", false))
    }

    @Test fun twoEquallyGoodFixesAreNotGuessed() {
        // मौसन is one edit from both मौसम (weather) and मौसी (aunt): the honest answer is "don't touch it"
        assertNull(ac.correctDevanagari("मौसन", false))
    }

    @Test fun ambiguousFixesAreNotApplied() {
        // two equally good one-edit neighbours → do nothing rather than guess
        val lex = Lexicons.bundled
        val c = AutoCorrector(lex).correctDevanagari("मेरो", false)   // मेरा / मेरी / मेरे are all one edit away
        assertNull(c)
    }

    @Test fun englishTranspositionsAndNames() {
        assertEquals("the", ac.correctEnglish("teh")?.replacement)
        assertEquals("The", ac.correctEnglish("Teh")?.replacement)
        assertNull(ac.correctEnglish("Abhishek"))
        assertNull(ac.correctEnglish("iPhone"))
        assertNull(ac.correctEnglish("sanskrit"))
        assertNull(ac.correctEnglish("xyz123"))
    }

    @Test fun compoundSegmenterFindsRealJoints() {
        val seg = CompoundSegmenter(Lexicons.bundled)
        assertEquals(listOf("धर्म", "क्षेत्रे"), seg.segment("धर्मक्षेत्रे"))
        assertTrue(seg.isPlausibleCompound("श्रीमद्भगवद्गीता"))
        assertFalse(seg.isPlausibleCompound("xyz"))
        assertFalse(seg.isPlausibleCompound("कखगघचछजझ"))
    }
}
