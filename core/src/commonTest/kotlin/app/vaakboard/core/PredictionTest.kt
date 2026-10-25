package app.vaakboard.core

import app.vaakboard.core.personal.UserDictionary
import app.vaakboard.core.predict.*
import kotlin.test.*

class PredictionTest {
    private val engine = PredictionEngine.bundled()
    private fun next(lang: PredictLang, vararg prev: String, prefix: String = "", n: Int = 6) =
        engine.predict(PredictionContext(prev.toList(), prefix, lang), n).map { it.text }

    @Test fun sanskritSubjectThenObjectThenVerb() {
        val afterSubject = next(PredictLang.SANSKRIT, "रामः", n = 8)
        assertTrue(afterSubject.any { it in setOf("वनं", "वनम्", "फलं", "गृहं", "पुस्तकं", "जलं") }, afterSubject.toString())
        val afterObject = next(PredictLang.SANSKRIT, "रामः", "वनं", n = 5)
        assertEquals("गच्छति", afterObject.first(), afterObject.toString())
        assertTrue(afterObject.any { it.endsWith("ति") }, afterObject.toString())
    }

    @Test fun gitaPhraseContinues() {
        assertEquals("कुरुक्षेत्रे", next(PredictLang.SANSKRIT, "धर्मक्षेत्रे").first())
        assertEquals("समवेता", next(PredictLang.SANSKRIT, "धर्मक्षेत्रे", "कुरुक्षेत्रे").first())
        assertEquals("युयुत्सवः", next(PredictLang.SANSKRIT, "कुरुक्षेत्रे", "समवेता").first())
        assertEquals("मा", next(PredictLang.SANSKRIT, "कर्मण्येवाधिकारस्ते").first())
    }

    @Test fun hindiNextWord() {
        assertEquals("नाम", next(PredictLang.HINDI, "मेरा").first())
        assertTrue("मौसम" in next(PredictLang.HINDI, "आज"))
        assertEquals("अच्छा", next(PredictLang.HINDI, "आज", "मौसम", "बहुत").first())
        assertTrue("कैसे" in next(PredictLang.HINDI, "आप").take(3))
    }

    @Test fun prefixCompletionAndRamExample() {
        assertTrue("नमस्ते" in next(PredictLang.HINDI, prefix = "नम"))
        val ram = next(PredictLang.SANSKRIT, prefix = "राम")
        assertTrue(ram.any { it.startsWith("राम") }, ram.toString())
    }

    @Test fun compoundSuggestionsForSanskritStems() {
        val c = next(PredictLang.SANSKRIT, prefix = "धर्म", n = 12)
        assertTrue(c.any { it.startsWith("धर्म") && it.length > 4 }, c.toString())
    }

    @Test fun morphologyClassifiesCommonEndings() {
        assertEquals(GClass.NOM, Morphology.classify("बालकः").maxByOrNull { it.value }!!.key)
        assertEquals(GClass.ACC, Morphology.classify("पुस्तकम्").maxByOrNull { it.value }!!.key)
        assertEquals(GClass.VERB, Morphology.classify("पठति").maxByOrNull { it.value }!!.key)
        assertEquals(GClass.GEN, Morphology.classify("बालस्य").maxByOrNull { it.value }!!.key)
        assertEquals(GClass.INS, Morphology.classify("हस्तेन").maxByOrNull { it.value }!!.key)
        assertEquals(GClass.LOC, Morphology.classify("ग्रामे").maxByOrNull { it.value }!!.key)
        // "रामः" ends in -माः but must not be mistaken for a first-person verb ending
        assertEquals(GClass.NOM, Morphology.classify("रामः").maxByOrNull { it.value }!!.key)
    }

    @Test fun userVocabularyAndPairsRankFirst() {
        val u = UserDictionary()
        u.addWord("अभिषेकः")
        repeat(3) { u.learnPair("मम", "अभिषेकः") }
        val e = PredictionEngine.bundled(u)
        assertEquals("अभिषेकः", e.predict(PredictionContext(listOf("मम"), "", PredictLang.SANSKRIT), 3).first().text)
        assertTrue(e.predict(PredictionContext(emptyList(), "अभि", PredictLang.HINDI), 3).any { it.text == "अभिषेकः" })
    }

    @Test fun aFailingSourceCannotBreakPrediction() {
        val boom = object : CandidateSource { override val id = "boom"; override fun suggest(ctx: PredictionContext, limit: Int): List<Hit> = error("x") }
        val e = PredictionEngine(listOf(boom, NgramSource(NgramModel("मेरा नाम है"), NgramModel(""))))
        assertEquals("नाम", e.predict(PredictionContext(listOf("मेरा"), "", PredictLang.HINDI), 3).first().text)
    }

    @Test fun contextExtraction() {
        val c = ContextExtractor.fromTextBefore("आज मौसम बहुत अ")
        assertEquals(listOf("आज", "मौसम", "बहुत"), c.previousWords)
        assertEquals("अ", c.prefix)
        val d = ContextExtractor.fromTextBefore("कल जाऊंगा। आज ")
        assertEquals(listOf("आज"), d.previousWords)       // sentence boundary at the danda
        assertEquals("", d.prefix)
    }

    @Test fun ngramModelBasics() {
        val m = NgramModel("a b c\na b d\na b c")
        assertEquals("c", m.next(listOf("a", "b")).first().first)
        assertEquals("b", m.next(listOf("a")).first().first)
        assertTrue(m.next(emptyList()).any { it.first == "a" })
    }
}
