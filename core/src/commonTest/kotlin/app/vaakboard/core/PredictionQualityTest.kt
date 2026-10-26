package app.vaakboard.core

import app.vaakboard.core.session.InputMode
import kotlin.test.*

/** Context decides what is suggested: agreement, idioms and corpus continuations, not a fixed list of popular words. */
class PredictionQualityTest {
    private fun next(mode: InputMode, text: String) = Rig(mode).also { it.session.insert(text) }.session.strip(12).map { it.text }

    @Test fun sanskritVerbsAgreeWithThePronounSubject() {
        assertTrue(next(InputMode.SANSKRIT, "अहं ").take(4).any { it.endsWith("मि") })
        assertTrue(next(InputMode.SANSKRIT, "त्वम् ").take(6).all { it.endsWith("सि") })
        assertTrue(next(InputMode.SANSKRIT, "ते ").take(5).count { it.endsWith("न्ति") } >= 2)
    }

    @Test fun versesContinueWordByWord() {
        assertEquals("कुरुक्षेत्रे", next(InputMode.SANSKRIT, "धर्मक्षेत्रे ").first())
        assertEquals("जयते", next(InputMode.SANSKRIT, "सत्यमेव ").first())
    }

    @Test fun differentContextsGiveDifferentSuggestions() {
        val afterRama = next(InputMode.SANSKRIT, "रामः ")
        val afterAham = next(InputMode.SANSKRIT, "अहं ")
        val afterGen = next(InputMode.SANSKRIT, "रामस्य ")
        assertNotEquals(afterRama.take(4), afterAham.take(4))
        assertNotEquals(afterRama.take(4), afterGen.take(4))
    }

    @Test fun hindiContinuesWithAuxiliariesAfterPronouns() {
        assertTrue("हूँ" in next(InputMode.HINDI, "मैं ").take(6))
        assertTrue(next(InputMode.HINDI, "क्या आप ").take(4).any { it == "कैसे" || it == "मेरी" || it == "हिंदी" })
    }

    @Test fun noGenericPopularWordsWhenNothingIsKnownAboutTheContext() {
        // a word the corpus never saw followed by nothing: the strip stays quiet rather than listing the same words every time
        assertTrue(next(InputMode.HINDI, "राम ").size <= 3)
    }

    @Test fun stripIsStableForTheSameInput() {
        val a = next(InputMode.SANSKRIT, "रामः ")
        val b = next(InputMode.SANSKRIT, "रामः ")
        assertEquals(a, b)
    }
}
