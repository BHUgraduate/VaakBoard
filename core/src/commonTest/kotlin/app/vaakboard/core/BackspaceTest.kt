package app.vaakboard.core

import app.vaakboard.core.lexicon.Lexicons
import app.vaakboard.core.unicode.DevanagariValidator
import app.vaakboard.core.unicode.UnicodeText
import kotlin.test.*

/** Backspace is Unicode-aware: it never leaves a half-deleted conjunct, a dangling virama or a bare nukta. */
class BackspaceTest {
    private fun steps(s: String): List<String> {
        val out = ArrayList<String>(); var cur = s
        while (cur.isNotEmpty()) {
            val n = UnicodeText.backspaceLength(cur)
            assertTrue(n in 1..cur.length, "length $n for '$cur'")
            cur = cur.substring(0, cur.length - n); out += cur
        }
        return out
    }

    @Test fun conjunctGoesWithItsVirama() {
        assertEquals(listOf("क", ""), steps("क्ष"))
        assertEquals(listOf("क", ""), steps("क्त"))
    }

    @Test fun shantihDeletesLogically() {
        assertEquals(listOf("शान्ति", "शान्त", "शान", "शा", "श", ""), steps("शान्तिः"))
    }

    @Test fun tripleConjunctUnravelsOneLetterAtATime() {
        assertEquals(listOf("स्त", "स", ""), steps("स्त्र"))
        assertEquals(listOf("उज्ज्व", "उज्ज", "उज", "उ"), steps("उज्ज्वल").take(4))
    }

    @Test fun matraAnusvaraCandrabinduVisargaGoOneAtATime() {
        assertEquals("क", steps("कि").first())
        assertEquals("क", steps("कं").first())
        assertEquals("कु", steps("कुँ").first())
        assertEquals("का", steps("काः").first())
        assertEquals("हा", steps("हाँ").first())
    }

    @Test fun nuktaLetterIsOneUnit() {
        assertEquals(listOf(""), steps("ज़"))
        assertEquals(listOf("ज़ि", "ज़", ""), steps("ज़िं"))
        assertEquals(listOf("क", ""), steps("क्ज़"))
    }

    @Test fun halfFormWithJoinerIsOneUnit() {
        assertEquals(listOf("क", ""), steps("क्\u200Dष"))
        assertEquals(listOf("क", ""), steps("क्\u200Cष"))
    }

    @Test fun danglingViramaIsRemovedAlone() {
        assertEquals("आत्मन", steps("आत्मन्").first())
        assertEquals("क", steps("क्").first())
    }

    @Test fun avagrahaDigitsAndDandaAreSingleUnits() {
        assertEquals("अ", steps("अऽ").first())
        assertEquals("नमस्ते", steps("नमस्ते।").first())
        assertEquals("२", steps("२५").first())
    }

    @Test fun iastAndMixedText() {
        assertEquals("śānt", steps("śānti").first())
        assertEquals("kṛṣṇ", steps("kṛṣṇa").first())
        assertEquals("k", steps("ka\u0323").first())             // decomposed dot-below goes with its base
        assertEquals("मैं ", steps("मैं I").first())
        assertEquals("मैं go", steps("मैं go ").first())
    }

    @Test fun emojiStillWhole() {
        assertEquals("a", steps("a👍🏽").first())
        assertEquals("a", steps("a👩‍👩‍👧").first())
        assertEquals("a", steps("a🇮🇳").first())
        assertEquals("a", steps("a❤️").first())
    }

    @Test fun everyLexiconWordUnravelsIntoValidDevanagariAtEveryStep() {
        val lex = Lexicons.bundled
        var checked = 0
        for (l in listOf(lex.hindi, lex.sanskrit, lex.names)) for (e in l.entries()) {
            val w = e.word
            var cur = w
            while (cur.isNotEmpty()) {
                val n = UnicodeText.backspaceLength(cur)
                assertTrue(n >= 1)
                cur = cur.substring(0, cur.length - n)
                assertTrue(DevanagariValidator.isValid(cur), "'$w' → '$cur' is not valid Devanagari: ${DevanagariValidator.validate(cur)}")
                assertFalse(cur.endsWith('्'), "'$w' → '$cur' left a dangling virama")
            }
            checked++
        }
        assertTrue(checked > 1000)
    }
}
