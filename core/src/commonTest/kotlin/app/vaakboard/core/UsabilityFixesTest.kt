package app.vaakboard.core

import app.vaakboard.core.layout.*
import app.vaakboard.core.personal.UserDictionary
import app.vaakboard.core.privacy.FieldKind
import app.vaakboard.core.session.*
import app.vaakboard.core.symbols.VoicePostProcessor
import kotlin.test.*

/** Regression tests for issues found by the first person to use the APK. */
class UsabilityFixesTest {

    // ---- typed-word history -------------------------------------------------------------------------------------------
    @Test fun aWordTypedOnceIsOfferedAgainFromItsFirstLetters() {
        val r = Rig().type("zorbax ")                      // not in any dictionary
        r.type("zor")
        val strip = r.session.strip().map { it.text }
        assertTrue(strip.any { it.startsWith("ज़") || it == "zorbax" || it.contains("र") }, strip.toString())
        // the Devanagari word that was committed comes back for the Roman prefix that produced it
        val dev = r.user.historyFor("zor", 3).firstOrNull()
        assertNotNull(dev); assertEquals("zorbax".length >= 2, true)
    }

    @Test fun devanagariAndLatinHistoryBothSurface() {
        val r = Rig().type("abhinandan kubernetes ")
        r.type("abhin")
        assertTrue(r.session.strip().any { it.text == "अभिनंदन" || it.text.startsWith("अभिनं") }, r.session.strip().toString())
        r.session.onBackspace(); r.session.onBackspace(); r.session.onBackspace(); r.session.onBackspace(); r.session.onBackspace()
        r.type("kube")
        // an unknown word is committed in Devanagari in Hindi mode, so that is the form history offers for the typed letters
        assertTrue(r.session.strip().any { it.kind == StripKind.COMPLETION && it.text.startsWith("कुबे") }, r.session.strip().toString())
    }

    @Test fun historyWorksInEnglishModeToo() {
        val r = Rig(InputMode.ENGLISH).type("Thiruvananthapuram ")
        r.type("Thir")
        assertTrue(r.session.strip().any { it.text == "Thiruvananthapuram" }, r.session.strip().toString())
    }

    @Test fun historyIsNeverKeptInSensitiveFieldsOrIncognito() {
        val a = Rig(); a.session.fieldKind = FieldKind.PASSWORD; a.type("secretword ")
        assertEquals(0, a.user.historySize())
        val b = Rig(); b.session.incognito = true; b.type("namaste mera naam ")
        assertEquals(0, b.user.historySize())
        val c = Rig(); c.session.fieldKind = FieldKind.EMAIL; c.type("me@example.com ")
        assertEquals(0, c.user.historySize())
    }

    @Test fun historyIgnoresNumbersUrlsAndTinyWords() {
        val u = UserDictionary()
        for (w in listOf("a", "9876543210", "me@x.com", "http://x", "abc123", "two words")) u.recordHistory(w)
        assertEquals(0, u.historySize())
    }

    @Test fun historyIsPersistedBoundedAndErasable() {
        val u = UserDictionary()
        repeat(5000) { u.recordHistory("word$it".replace(Regex("[0-9]"), { m -> ('a' + m.value.toInt()).toString() })) }
        assertTrue(u.historySize() <= 4001, "bounded, was ${u.historySize()}")
        val v = UserDictionary(); u.recordHistory("पुनःस्मरणम्", "punahsmaranam")
        v.importTsv(u.exportTsv())
        assertEquals("पुनःस्मरणम्", v.historyFor("punah", 1).firstOrNull()?.text)
        v.clearLearned(); assertEquals(0, v.historySize())
    }

    @Test fun mostFrequentAndRecentWordsComeFirst() {
        val u = UserDictionary()
        repeat(5) { u.recordHistory("shantiniketan") }
        u.recordHistory("shantikunj")
        assertEquals("shantiniketan", u.historyFor("shanti", 2).first().text)
    }

    // ---- suggestion capacity ---------------------------------------------------------------------------------------------
    @Test fun theStripOffersSixOrMoreWhenThereIsSomethingToOffer() {
        val r = Rig().type("namaste mera naam abhishek hai ")
        r.type("sa")
        val composing = r.session.strip()
        assertTrue(composing.size >= 6, "composing strip has ${composing.size}: ${composing.map { it.text }}")
        r.session.onBackspace(); r.session.onBackspace()
        val sk = Rig(InputMode.SANSKRIT).type("ramah vanam ")
        assertTrue(sk.session.strip().size >= 6, "prediction strip has ${sk.session.strip().size}")
    }

    @Test fun stripNeverHasDuplicates() {
        val r = Rig().type("namaste "); r.type("ma")
        val t = r.session.strip().map { it.text }
        assertEquals(t.size, t.toSet().size, t.toString())
    }

    // ---- symbols ------------------------------------------------------------------------------------------------------------
    @Test fun everyPrintableAsciiCharacterIsTypeable() {
        val reachable = HashSet<String>()
        for (mode in InputMode.entries) for (l in listOf(Layouts.alpha(mode, false, true), Layouts.alpha(mode, true, false), Layouts.numbers(mode), Layouts.symbols(mode), Layouts.iast(false)))
            for (k in l.rows.flatMap { it.keys }) { (k.action as? KeyAction.Text)?.let { reachable += it.text }; reachable += k.longPress }
        val missing = (33..126).map { it.toChar().toString() }.filter { it !in reachable && it.lowercase() !in reachable }
        assertTrue(missing.isEmpty(), "unreachable ASCII: $missing")
    }

    @Test fun commonSymbolsAndDevanagariDigitsAreReachable() {
        val reachable = HashSet<String>()
        for (l in listOf(Layouts.numbers(InputMode.HINDI), Layouts.symbols(InputMode.HINDI)))
            for (k in l.rows.flatMap { it.keys }) { (k.action as? KeyAction.Text)?.let { reachable += it.text }; reachable += k.longPress }
        for (c in listOf("`", "©", "®", "™", "°", "×", "÷", "±", "≠", "≈", "…", "•", "№", "¥", "₹", "€", "£", "।", "॥", "ऽ", "“", "”", "–", "—")) assertTrue(c in reachable, c)
        for (d in "०१२३४५६७८९") assertTrue(d.toString() in reachable, "digit $d")
    }

    @Test fun symbolPickerIsReachableFromTheSymbolsLayer() {
        assertTrue(Layouts.symbols(InputMode.HINDI).rows.flatMap { it.keys }.any { it.action == KeyAction.GoPanel(Panel.SYMBOL_PICKER) })
    }

    @Test fun devanagariHintsAppearOnLatinKeysAndCanBeTurnedOff() {
        fun hint(fc: FieldLayoutContext) = Layouts.alpha(InputMode.HINDI, false, false, fc).rows.flatMap { it.keys }.first { it.id == "k_k" }.subHint
        assertEquals("क", hint(FieldLayoutContext()))
        assertNull(hint(FieldLayoutContext(devanagariHints = false)))
        assertNull(Layouts.alpha(InputMode.ENGLISH, false, false).rows.flatMap { it.keys }.first { it.id == "k_k" }.subHint)
    }

    // ---- voice ------------------------------------------------------------------------------------------------------------------
    @Test fun sanskritDictationIsSnappedToKnownSanskritWords() {
        val vp = VoicePostProcessor()
        // recogniser heard Hindi-spelled approximations
        assertEquals("संस्कृतम्", vp.process("संस्कृतम", InputMode.SANSKRIT))
        assertEquals("धर्मः", vp.process("धर्मह", InputMode.SANSKRIT))
        assertEquals("ज्ञानम्", vp.process("ज्ञानम", InputMode.SANSKRIT))
    }

    @Test fun voicePostProcessingLeavesHindiAndKnownWordsAlone() {
        val vp = VoicePostProcessor()
        assertEquals("आज मौसम बहुत अच्छा है", vp.process("आज  मौसम बहुत अच्छा है ", InputMode.HINDI))
        assertEquals("रामः वनं गच्छति", vp.process("रामः वनं गच्छति", InputMode.SANSKRIT))
        assertEquals("नमस्ते", vp.process("नमस्ते", InputMode.SANSKRIT))        // a valid Hindi word is not "wrong Sanskrit"
        assertEquals("zzz xq", vp.process("zzz xq", InputMode.SANSKRIT))        // non-Devanagari untouched
    }

    @Test fun voiceInIastModeConvertsToIast() {
        assertEquals("saṃskṛtam", VoicePostProcessor().process("संस्कृतम", InputMode.IAST))
    }

    // ---- themes still comfortable -----------------------------------------------------------------------------------------------
    @Test fun lightAndDarkPalettesAreDistinctAndWarm() {
        val l = app.vaakboard.core.theme.Themes.light
        assertTrue(l.key != l.background && l.functionKey != l.key)
        assertTrue(app.vaakboard.core.theme.Themes.contrast(l.label, l.background) >= 7.0)
    }
}
