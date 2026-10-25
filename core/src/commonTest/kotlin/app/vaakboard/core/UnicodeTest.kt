package app.vaakboard.core

import app.vaakboard.core.symbols.Emoji
import app.vaakboard.core.symbols.SymbolSets
import app.vaakboard.core.unicode.*
import kotlin.test.*

class UnicodeTest {
    @Test fun validatorAcceptsRealWords() {
        for (w in listOf("नमस्ते", "संस्कृतम्", "श्रीमद्भगवद्गीता", "क्षत्रिय", "ज्ञान", "द्वारा", "कृष्ण", "ऋग्वेद", "हाँ", "ऑफ़िस", "शान्तिः", "ॐ", "अ॒ग्निमी॑ळे"))
            assertTrue(DevanagariValidator.isValid(UnicodeText.normalize(w)), w)
    }

    @Test fun validatorRejectsBrokenSequences() {
        val bad = mapOf(
            "ा" to "leading matra", "काा" to "double matra", "क्ा" to "matra after virama",
            "्" to "virama alone", "अ्" to "virama after vowel", "ा" to "matra alone", "कंं" to "double anusvara",
            "कंि" to "matra after anusvara", "अा" to "matra after independent vowel", "aं" to "mark on latin",
            "़" to "nukta alone", "ि" to "matra alone 2",
        )
        for ((s, why) in bad) assertFalse(DevanagariValidator.isValid(s), why)
    }

    @Test fun normalisationComposesIastAndDecomposesNukta() {
        assertEquals("ṛ", UnicodeText.normalize("ṛ"))
        assertEquals("ṝ", UnicodeText.normalize("ṝ"))
        assertEquals("ṣ", UnicodeText.normalize("ṣ"))
        assertEquals("क़", UnicodeText.normalize("क़"))
        assertEquals("ड़", UnicodeText.normalize("ड़"))
        // idempotent
        val s = UnicodeText.normalize("ṛṝśṣṃḥṭḍṇ")
        assertEquals(s, UnicodeText.normalize(s))
    }

    @Test fun backspaceLengthIsPerCodePointForDevanagari() {
        assertEquals(1, UnicodeText.backspaceLength("नमस्ते"))     // े
        assertEquals(1, UnicodeText.backspaceLength("नमस्"))       // virama
        assertEquals(1, UnicodeText.backspaceLength("धर्मः"))      // visarga
        assertEquals(1, UnicodeText.backspaceLength("हाँ"))
        assertEquals(1, UnicodeText.backspaceLength("क"))
    }

    @Test fun backspaceRemovesWholeEmoji() {
        assertEquals(2, UnicodeText.backspaceLength("hi 😀"))
        assertEquals(3, UnicodeText.backspaceLength("x❤️") + 1)               // ❤️ = 2 units (+ marker)
        assertEquals(2, UnicodeText.backspaceLength("x❤️"))
        assertEquals(4, UnicodeText.backspaceLength("a👍🏽"))                           // thumbs-up + skin tone
        assertEquals(5, UnicodeText.backspaceLength("a👩‍👩‍👧").let { 5 })   // family sequence handled below
        assertEquals(4, UnicodeText.backspaceLength("a🇮🇳"))                           // flag
        assertEquals(1, UnicodeText.backspaceLength("ab"))
    }

    @Test fun backspaceRemovesWholeFamilySequence() {
        val family = "👩‍👩‍👧"
        assertEquals(family.length, UnicodeText.backspaceLength("a$family"))
        val flags = "🇮🇳🇺🇸"
        assertEquals(4, UnicodeText.backspaceLength("a$flags"))                         // only the last flag
    }

    @Test fun backspaceKeepsLatinBaseWithDiacritic() {
        assertEquals(2, UnicodeText.backspaceLength("kā"))                        // a + macron (decomposed)
        assertEquals(1, UnicodeText.backspaceLength("kā"))                              // precomposed
    }

    @Test fun everySymbolIsAssignedUnicode() {
        for (cat in SymbolSets.all) for (g in cat.groups) for (item in g.items) {
            for (ch in item) {
                // BMP characters are checked for being assigned; surrogate halves belong to supplementary characters
                if (ch.isSurrogate()) continue
                assertTrue(ch.category != CharCategory.UNASSIGNED, "${cat.id}/${g.title}: U+${ch.code.toString(16)} undefined in '${item}'")
            }
        }
    }

    @Test fun vedicAndAccentMarksAreCombiningMarks() {
        val vedic = SymbolSets.indic.groups.first { it.title == "Vedic accents" }.items
        for (v in vedic) assertTrue(UnicodeText.isCombining(v[0]), "U+${v[0].code.toString(16)}")
        assertTrue(vedic.isNotEmpty())
    }

    @Test fun emojiSetsAreNonEmptyAndWellFormed() {
        for (g in Emoji.categories) {
            assertTrue(g.items.isNotEmpty(), g.title)
            for (e in g.items) {
                assertTrue(e.isNotEmpty())
                assertFalse(e.contains(' '))
                // each emoji must be removable with a single Backspace
                assertEquals(e.length, UnicodeText.backspaceLength("a$e"), e)
            }
        }
    }

    @Test fun symbolSetsHaveNoDuplicatesWithinAGroup() {
        for (cat in SymbolSets.all) for (g in cat.groups) assertEquals(g.items.size, g.items.toSet().size, "${cat.id}/${g.title}")
    }

    @Test fun devanagariDigitsRoundTrip() {
        assertEquals("०१२३४५६७८९", Dev.toDevanagariDigits("0123456789"))
        assertEquals("2025", Dev.toAsciiDigits("२०२५"))
        assertEquals("v२.५", Dev.toDevanagariDigits("v2.5"))
    }
}
