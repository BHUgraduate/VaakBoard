package app.vaakboard.core

import app.vaakboard.core.autocorrect.AutoCorrector
import app.vaakboard.core.personal.UserDictionary
import app.vaakboard.core.predict.PredictionEngine
import app.vaakboard.core.session.*
import app.vaakboard.core.translit.TransliterationEngine
import kotlin.test.*

/** Counts how often the session reads the host text — each read is an IPC round trip on Android. */
private class CountingEditor(private val inner: FakeEditor) : EditorGateway by inner {
    var reads = 0
    override fun textBefore(n: Int): String { reads++; return inner.textBefore(n) }
}

class CompositionRobustnessTest {
    private fun rig(editor: FakeEditor = FakeEditor(), wrap: ((FakeEditor) -> EditorGateway)? = null): Pair<InputSession, EditorGateway> {
        val user = UserDictionary()
        val gw = wrap?.invoke(editor) ?: editor
        return InputSession(gw, TransliterationEngine(user = user), PredictionEngine.bundled(user), AutoCorrector(user = user), user, SessionSettings()) to gw
    }

    @Test fun typingAWordReadsHostTextAtMostOncePerWord() {
        val fake = FakeEditor("आज ")
        val (s, gw) = rig(fake) { CountingEditor(it) }
        gw as CountingEditor
        for (c in "namaskaar") { s.onChar(c); s.strip() }
        assertTrue(gw.reads <= 2, "reads while composing one word: ${gw.reads}")
        assertEquals("नमस्कार", fake.composing)
    }

    @Test fun composingTextIsEditedInPlaceNotRetyped() {
        val fake = FakeEditor("पहले ")
        val (s, _) = rig(fake)
        val seen = ArrayList<String>()
        for (c in "namaste") { s.onChar(c); seen += fake.composing; assertTrue(fake.value.startsWith("पहले "), fake.value) }
        assertEquals("नमस्ते", seen.last())
        assertEquals("पहले नमस्ते", fake.value)                 // one composing region, never a duplicated word
        s.onSpace()
        assertEquals("पहले नमस्ते ", fake.value)
    }

    @Test fun hostThatNeverReportsAComposingRegionDoesNotCutTheWord() {
        val fake = FakeEditor()
        val (s, _) = rig(fake)
        for (c in "nam") { s.onChar(c); s.onHostSelectionUpdate(fake.cursor, fake.cursor, -1, -1) }
        assertTrue(s.isComposing, "silence about the composing region is not evidence of a cursor move")
        for (c in "aste") s.onChar(c)
        s.onSpace()
        assertEquals("नमस्ते ", fake.value)
    }

    @Test fun tappingElsewhereEndsTheCompositionEvenWhenHostIsSilent() {
        val fake = FakeEditor("abc def ")
        val (s, _) = rig(fake)
        for (c in "nam") s.onChar(c)
        fake.moveCursor(-4)                                       // the person taps earlier in the text
        s.onHostSelectionUpdate(fake.cursor, fake.cursor, -1, -1)
        assertFalse(s.isComposing)
        assertEquals("", fake.composing)
    }

    @Test fun hostReportedRegionMustEndAtTheCursor() {
        val fake = FakeEditor()
        val (s, _) = rig(fake)
        for (c in "nam") s.onChar(c)
        val end = fake.cursor
        s.onHostSelectionUpdate(end, end, 0, end)
        assertTrue(s.isComposing)
        s.onHostSelectionUpdate(1, 1, 0, end)
        assertFalse(s.isComposing)
    }

    @Test fun aSelectedRangeEndsTheComposition() {
        val fake = FakeEditor()
        val (s, _) = rig(fake)
        for (c in "nam") s.onChar(c)
        s.onHostSelectionUpdate(0, 2, -1, -1)
        assertFalse(s.isComposing)
    }

    @Test fun selectionUpdatesWithoutCompositionAreIgnored() {
        val fake = FakeEditor("hello")
        val (s, _) = rig(fake)
        s.onHostSelectionUpdate(0, 0, -1, -1)
        assertEquals("hello", fake.value)
        assertFalse(s.isComposing)
    }

    @Test fun backspaceNeverTouchesHostTextWhileRomanBufferHasLetters() {
        val fake = FakeEditor("कल ")
        val (s, _) = rig(fake)
        for (c in "kitab") s.onChar(c)
        s.onBackspace(); s.onBackspace()
        assertTrue(fake.value.startsWith("कल "), fake.value)      // what was committed before the word is untouched
        assertTrue(s.isComposing)
        assertEquals(s.composingText, fake.composing)
        s.onSpace()
        assertFalse(s.isComposing)
        assertEquals("", fake.composing)
    }

    @Test fun deletingConjunctsAfterCommitIsLogical() {
        val fake = FakeEditor()
        val (s, _) = rig(fake)
        s.insert("शान्तिः")
        s.onBackspace(); assertEquals("शान्ति", fake.value)
        s.onBackspace(); assertEquals("शान्त", fake.value)
        s.onBackspace(); assertEquals("शान", fake.value)
        s.insert("क्ष"); s.onBackspace()
        assertEquals("शानक", fake.value)
    }
}
