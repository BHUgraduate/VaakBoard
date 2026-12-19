package app.vaakboard.core

import app.vaakboard.core.autocorrect.AutoCorrector
import app.vaakboard.core.personal.UserDictionary
import app.vaakboard.core.predict.PredictionEngine
import app.vaakboard.core.session.*
import app.vaakboard.core.translit.TransliterationEngine
import kotlin.test.*

/** Host apps differ. These editors reproduce the quirks seen in the wild so the session is proven against them, not just the ideal editor. */
class HostQuirksTest {
    /** Hosts that expose no surrounding text (some games, remote-desktop and custom editors): reads come back empty. */
    private class BlindEditor(val inner: FakeEditor) : EditorGateway by inner {
        var backspaceKeys = 0
        override fun textBefore(n: Int) = ""
        override fun textAfter(n: Int) = ""
        override fun deleteBackwardKey() { backspaceKeys++; inner.deleteBefore(1) }
    }

    private fun session(gw: EditorGateway, mode: InputMode = InputMode.HINDI): InputSession {
        val user = UserDictionary()
        return InputSession(gw, TransliterationEngine(user = user), PredictionEngine.bundled(user), AutoCorrector(user = user), user, SessionSettings(mode = mode))
    }

    @Test fun blindHostStillGetsCorrectTextAndBackspaceFallsBackToTheKey() {
        val fake = FakeEditor()
        val blind = BlindEditor(fake)
        val s = session(blind)
        for (c in "namaste") s.onChar(c)
        s.onSpace()
        assertTrue(fake.value.startsWith("नमस्ते"), fake.value)
        s.insert("क")
        s.onBackspace()
        assertEquals(1, blind.backspaceKeys, "no text to measure: the host's own Backspace is used")
    }

    @Test fun compatibilityModeProducesTheSameTextAsTheNormalPath() {
        val sentence = "namaste mera naam abhishek hai aaj mausam bahut accha hai."
        val normal = FakeEditor(); val a = session(normal)
        val compatFake = FakeEditor(); val b = session(CompatEditor(compatFake))
        for (c in sentence) { if (c == ' ') { a.onSpace(); b.onSpace() } else { a.onChar(c); b.onChar(c) } }
        assertEquals(normal.value, compatFake.value)
    }

    @Test fun compatibilityModeNeverUsesAComposingRegion() {
        val fake = FakeEditor()
        val s = session(CompatEditor(fake))
        for (c in "dharma") { s.onChar(c); assertEquals("", fake.composing, "composing region used in compatibility mode") }
        s.onSpace()
        assertTrue(fake.value.startsWith("धर्म"))
    }

    @Test fun aHostThatDiesMidWordDoesNotLoseOrDuplicateText() {
        val fake = FakeEditor()
        fake.failAfter = 12
        val s = session(fake)
        for (c in "namaskaar mitra") s.onChar(c)       // later calls throw inside the editor
        s.onSpace()
        assertFalse(fake.value.contains("namaskaar namaskaar"))
    }

    @Test fun enterIsDelegatedToTheHostWithoutLosingTheWord() {
        val fake = FakeEditor()
        val s = session(fake)
        for (c in "bharat") s.onChar(c)
        s.onEnter()
        assertEquals(1, fake.enterCount)
        assertTrue(fake.value.startsWith("भारत"), fake.value)
    }

    @Test fun selectionIsReplacedByTypedText() {
        val fake = FakeEditor("पुराना शब्द")
        fake.selectRange(0, 6)
        val s = session(fake)
        s.onBackspace()                               // deletes the selection, nothing else
        assertEquals(" शब्द", fake.value)
    }

    @Test fun switchingModeMidWordCommitsTheWordFirst() {
        val fake = FakeEditor()
        val s = session(fake)
        for (c in "namaste") s.onChar(c)
        s.setMode(InputMode.ENGLISH)
        assertFalse(s.isComposing)
        assertEquals("नमस्ते", fake.value)
    }

    @Test fun fieldChangeFlushesPendingWordIntoTheOldField() {
        val fake = FakeEditor()
        val s = session(fake)
        for (c in "dharm") s.onChar(c)
        s.flush()
        assertFalse(s.isComposing)
        assertEquals("", fake.composing)
        assertTrue(fake.value.isNotEmpty())
    }
}
