package app.vaakboard.core

import app.vaakboard.core.grammar.Sandhi
import app.vaakboard.core.unicode.DevanagariValidator
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Standard textbook examples of external sandhi (each pair is a classical illustration of its rule). */
class SandhiTest {
    private val cases = listOf(
        // vowel sandhi
        Triple("विद्या", "आलय", "विद्यालय"),          // dīrgha ā + ā
        Triple("हिम", "आलय", "हिमालय"),               // dīrgha a + ā
        Triple("गिरि", "ईश", "गिरीश"),                 // dīrgha i + ī
        Triple("भानु", "उदय", "भानूदय"),               // dīrgha u + u
        Triple("राम", "ईश्वर", "रामेश्वर"),            // guṇa a + ī
        Triple("सूर्य", "उदय", "सूर्योदय"),            // guṇa a + u
        Triple("महा", "ऋषि", "महर्षि"),                // guṇa ā + ṛ
        Triple("सदा", "एव", "सदैव"),                   // vṛddhi ā + e
        Triple("महा", "औषध", "महौषध"),                 // vṛddhi ā + au
        Triple("इति", "आदि", "इत्यादि"),               // yaṇ i + ā
        Triple("सु", "आगतम्", "स्वागतम्"),             // yaṇ u + ā
        Triple("पितृ", "आज्ञा", "पित्राज्ञा"),          // yaṇ ṛ + ā
        Triple("वने", "अस्मिन्", "वनेऽस्मिन्"),         // pūrvarūpa e + a
        Triple("नै", "अकः", "नायकः"),                  // ayādi ai + a
        Triple("पौ", "अकः", "पावकः"),                  // ayādi au + a
        // visarga sandhi
        Triple("नमः", "ते", "नमस्ते"),
        Triple("रामः", "च", "रामश्च"),
        Triple("मनः", "रथ", "मनोरथ"),
        Triple("रामः", "अत्र", "रामोऽत्र"),
        Triple("हरिः", "अयम्", "हरिरयम्"),
        Triple("गुरुः", "देवः", "गुरुर्देवः"),
        // consonant sandhi
        Triple("सत्", "आनन्द", "सदानन्द"),
        Triple("जगत्", "ईशः", "जगदीशः"),
        Triple("जगत्", "नाथ", "जगन्नाथ"),
        Triple("तत्", "च", "तच्च"),
        Triple("वाक्", "ईश", "वागीश"),
        Triple("सम्", "कल्प", "संकल्प"),
        Triple("किम्", "अपि", "किमपि"),
    )

    @Test fun textbookExamples() {
        for ((a, b, joined) in cases) {
            val got = Sandhi.join(a, b)
            assertEquals(joined, got, "$a + $b")
            assertTrue(DevanagariValidator.isValid(got!!), "valid Devanagari: $got")
        }
    }

    @Test fun refusesWhatItDoesNotKnow() {
        assertNull(Sandhi.join("रामः", "इति"))     // aḥ + i: the visarga drops and the words stay apart
        assertNull(Sandhi.join("namah", "te"))     // not Devanagari
        assertNull(Sandhi.join("राम", "कृष्ण"))      // a + consonant: nothing changes, nothing to offer
        assertNull(Sandhi.join("", "अपि"))
    }
}

class SandhiTypingTest {
    @Test fun sanskritModeOffersTheJoinedFormAndPickingItReplacesBothWords() {
        val rig = Rig(app.vaakboard.core.session.InputMode.SANSKRIT)
        rig.type("namah te")                                                // नमः committed, ते being composed
        val strip = rig.session.strip(12)
        val joined = strip.firstOrNull { it.kind == app.vaakboard.core.session.StripKind.SANDHI }
        assertEquals("नमस्ते", joined?.text, strip.toString())
        rig.session.pick(joined!!)
        assertEquals("नमस्ते ", rig.text)
    }

    @Test fun vowelSandhiWhileTyping() {
        val rig = Rig(app.vaakboard.core.session.InputMode.SANSKRIT)
        rig.type("rama ishvara")
        assertTrue(rig.session.strip(12).any { it.kind == app.vaakboard.core.session.StripKind.SANDHI && it.text == "रामेश्वर" },
            rig.session.strip(12).toString())
    }

    @Test fun notOfferedInHindiMode() {
        val rig = Rig(app.vaakboard.core.session.InputMode.HINDI)
        rig.type("namah te")
        assertTrue(rig.session.strip(12).none { it.kind == app.vaakboard.core.session.StripKind.SANDHI })
    }
}
