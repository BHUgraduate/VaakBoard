package app.vaakboard.core

import app.vaakboard.core.autocorrect.AutoCorrector
import app.vaakboard.core.lexicon.Lexicons
import app.vaakboard.core.session.InputMode
import kotlin.test.*

/** A rare Sanskrit word is not a typo; neither is a name, a mantra or a scholarly term. */
class ConservativeCorrectionTest {
    private val corrector = AutoCorrector()

    @Test fun noKnownWordIsEverCorrected() {
        val lex = Lexicons.bundled
        var n = 0
        for (l in listOf(lex.hindi, lex.sanskrit, lex.names)) for (e in l.entries()) {
            for (sanskrit in listOf(false, true)) {
                assertNull(corrector.correctDevanagari(e.word, sanskrit), "${e.word} (sanskritMode=$sanskrit)")
            }
            n++
        }
        assertTrue(n > 10000)
    }

    @Test fun unseenSanskritFormsAreLeftAlone() {
        val rare = listOf(
            "अनुष्टुप्छन्दसा", "सच्चिदानन्दस्वरूपः", "धर्मक्षेत्रकुरुक्षेत्रयोः", "पुरुषोत्तमाय", "भगवद्गीतायाम्", "सर्वभूतहिते", "रामायणमहाकाव्यम्",
            "ऋग्वेदसंहितायाम्", "उपनिषत्सु", "कर्तव्यपरायणः", "अधिकरणार्थम्", "तत्त्वमसि", "ब्रह्मसूत्रभाष्यम्", "प्रत्यभिज्ञाहृदयम्", "विवेकचूडामणिः",
        )
        for (w in rare) for (sanskrit in listOf(false, true)) assertNull(corrector.correctDevanagari(w, sanskrit), w)
    }

    @Test fun mantrasAndVedicTextAreNeverTouched() {
        for (w in listOf("ॐ", "भूर्भुवः", "स्वः", "तत्सवितुर्वरेण्यं", "भर्गो", "देवस्य", "धीमहि", "धियो", "यो", "नः", "प्रचोदयात्")) {
            assertNull(corrector.correctDevanagari(w, true), w)
        }
    }

    @Test fun englishNamesAndAcronymsAreNotCorrected() {
        for (w in listOf("Abhishek", "NASA", "WhatsApp", "iPhone", "Sanskrit", "Varanasi")) assertNull(corrector.correctEnglish(w), w)
    }

    @Test fun anEnglishAutocorrectIsRevertibleAndNeverRepeated() {
        val r = Rig(InputMode.ENGLISH)
        r.session.autoCapitalize = false
        r.type("teh ")
        assertEquals("the ", r.text)
        r.session.onBackspace()
        assertEquals("teh ", r.text)                    // the original is back, exactly as typed
        repeat(4) { r.session.onBackspace() }; r.type("teh ")
        assertEquals("teh ", r.text)                    // the person said no: it is protected from now on
    }
}
