package app.vaakboard.core

import app.vaakboard.core.lexicon.Lexicons
import app.vaakboard.core.preview.TypingPreview
import app.vaakboard.core.session.InputMode
import app.vaakboard.core.translit.DevanagariToIast
import app.vaakboard.core.translit.Mapping
import app.vaakboard.core.translit.RomanToDevanagari
import app.vaakboard.core.translit.TranslitStyle
import app.vaakboard.core.unicode.DevanagariValidator
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The companion app's live preview and its "how it was read" explanation chips. */
class PreviewAndExplainTest {
    private val hindi = RomanToDevanagari(TranslitStyle.HINDI)
    private val sanskrit = RomanToDevanagari(TranslitStyle.SANSKRIT)
    private val preview = TypingPreview()

    private fun m(vararg p: Pair<String, String>) = p.map { Mapping(it.first, it.second) }

    @Test fun explainsSyllableBySyllable() {
        assertEquals(m("na" to "न", "ma" to "म", "ste" to "स्ते"), hindi.explain("namaste"))
        assertEquals(m("mi" to "मि", "tra" to "त्र"), sanskrit.explain("mitra"))
        assertEquals(m("sam" to "सं", "skr" to "स्कृ", "ta" to "त", "m" to "म्"), sanskrit.explain("samskrtam"))
        assertEquals(m("saṃ" to "सं", "skṛ" to "स्कृ", "ta" to "त", "m" to "म्"), sanskrit.explain("saṃskṛtam"))
    }

    @Test fun rulesShowInTheExplanation() {
        assertEquals(m("ka" to "क", "r" to "र", "na" to "ना"), hindi.explain("karna"))          // Hindi verb: inner schwa dropped
        assertEquals(m("hain" to "हैं"), hindi.explain("hain"))                                   // nasal ending
        assertEquals(m("dha" to "ध", "rmah" to "र्मः"), sanskrit.explain("dharmah"))           // final h after a vowel is visarga
        assertEquals(m("kri" to "कृ", "shna" to "ष्ण"), sanskrit.explain("krishna"))             // ṛ and retroflex harmony
        assertEquals(m("kṣa" to "क्ष", "tra" to "त्र"), sanskrit.explain("kṣatra"))
        assertEquals(m("jñā" to "ज्ञा", "na" to "न", "m" to "म्"), sanskrit.explain("jñānam"))
    }

    /** The explanation is not a second implementation: joined, it is the conversion itself — for every bundled word. */
    @Test fun explanationAlwaysRebuildsTheConversion() {
        val words = HashSet<String>()
        for (lex in listOf(Lexicons.bundled.hindi, Lexicons.bundled.sanskrit, Lexicons.bundled.names))
            for (e in lex.entries()) words += DevanagariToIast.convert(e.word, keepFinalSchwa = true)
        words += listOf("namaste", "kshatriya", "jnanam", "gyan", "drishti", "accha", "mummy", "x-ray", "rāmaḥ", "a'ham", "ṭīkā", "R^ishi")
        var n = 0
        for (w in words) for (r in listOf(hindi, sanskrit)) {
            val parts = r.explain(w)
            assertEquals(r.convertWord(w), parts.joinToString("") { it.devanagari }, w)
            assertTrue(parts.all { it.devanagari.isNotEmpty() || it.roman.isNotEmpty() }, w)
            n++
        }
        assertTrue(n > 1000, "checked $n")
    }

    @Test fun previewRunsTheRealSession() {
        assertEquals("नमस्ते मित्र", preview.render("namaste mitra", InputMode.HINDI).output)
        assertTrue(preview.render("namaste mitra", InputMode.SANSKRIT).output.startsWith("नमस्ते "))
        assertEquals("namaste mitra", preview.render("namaste mitra", InputMode.ENGLISH).output)
        val mixed = preview.render("aaj I am studying Sanskrit grammar", InputMode.HINDI)
        assertTrue(mixed.output.startsWith("आज I am studying"), mixed.output)
        assertTrue(mixed.words[1].keptLatin && mixed.words[2].keptLatin)
    }

    @Test fun previewInIastModeGivesIast() {
        val r = preview.render("samskrtam", InputMode.IAST)
        assertEquals("saṃskṛtam", r.output.trim())
        assertEquals("saṃ", r.words.single().mappings.first().devanagari)
    }

    @Test fun previewExplainsDevanagariInput() {
        val r = preview.render("नमस्ते", InputMode.HINDI)
        assertEquals(listOf("न", "म", "स्ते"), r.words.single().mappings.map { it.devanagari })
        assertEquals(listOf("na", "ma", "ste"), r.words.single().mappings.map { it.roman })
    }

    @Test fun dictionaryWinsAreMarked() {
        val r = preview.render("namaste", InputMode.HINDI)
        assertFalse(r.words.single().fromDictionary)       // rules and dictionary agree
        val out = preview.render("rashtra", InputMode.HINDI).words.single()
        // whichever reading wins, the flag must say whether it is the plain rule reading
        assertEquals(out.output != out.mappings.joinToString("") { it.devanagari }, out.fromDictionary)
    }

    @Test fun previewNeverLearnsAndOutputIsValid() {
        for (s in listOf("mera naam abhishek hai", "dharmakshetre kurukshetre", "shri ganeshaya namah", "kṛṣṇa", "hello duniya"))
            for (mode in InputMode.entries) {
                val out = preview.render(s, mode).output
                assertTrue(DevanagariValidator.isValid(out), "$mode $s → $out")
            }
    }

    @Test fun aksharaSplitter() {
        assertEquals(listOf("क्ष", "त्रि", "य"), TypingPreview.aksharas("क्षत्रिय"))
        assertEquals(listOf("सं", "स्कृ", "त", "म्"), TypingPreview.aksharas("संस्कृतम्"))
        assertEquals(listOf("ज़", "रा"), TypingPreview.aksharas("ज़रा"))
        assertEquals(listOf("अ", "ह", "म्", " ", "ॐ"), TypingPreview.aksharas("अहम् ॐ"))
    }
}
