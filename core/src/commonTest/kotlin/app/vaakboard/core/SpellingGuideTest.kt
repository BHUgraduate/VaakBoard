package app.vaakboard.core

import app.vaakboard.core.translit.RomanToDevanagari
import app.vaakboard.core.translit.SpellingGuide
import app.vaakboard.core.translit.TranslitStyle
import kotlin.test.Test
import kotlin.test.assertEquals

/** The guide in the companion app teaches only spellings the engine really accepts (it once showed "Ta → त"). */
class SpellingGuideTest {
    @Test fun everyGuideEntryProducesItsLetter() {
        val r = RomanToDevanagari(TranslitStyle.SANSKRIT)
        for (e in SpellingGuide.entries) assertEquals(e.expected, r.convertWord(e.typed), e.label)
    }
}
