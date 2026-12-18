package app.vaakboard.core

import app.vaakboard.core.privacy.FieldKind
import app.vaakboard.core.session.InputMode
import app.vaakboard.core.settings.KeyboardSettings
import app.vaakboard.core.ui.KeyVM
import app.vaakboard.core.ui.KeyboardController
import app.vaakboard.core.ui.KeyboardHost
import app.vaakboard.core.ui.KeyboardFactory
import kotlin.test.*

/** Drives the whole stack the way a finger does: touch rectangles → gestures → session → text field. */
class KeyboardControllerTest {
    private class H : KeyboardHost {
        var redraws = 0; var feedbacks = 0; var nextKb = 0; var dismissed = 0
        override fun redraw() { redraws++ }
        override fun advanceToNextKeyboard() { nextKb++ }
        override fun feedback() { feedbacks++ }
        override fun dismiss() { dismissed++ }
    }

    private class Rigged(w: Float = 820f, h: Float = 1180f, compat: Boolean = true, globe: Boolean = true, mode: InputMode = InputMode.HINDI) {
        val editor = FakeEditor()
        val host = H()
        val c = KeyboardController(editor, host, KeyboardSettings(defaultMode = mode), compatibleEditor = compat, showGlobe = globe)
        var t = 1000L
        init { c.setViewport(w, h, false); c.setField(FieldKind.TEXT.ordinal, 0, false) }
        fun key(id: String): KeyVM = c.keys.firstOrNull { it.id == id } ?: error("no key $id in ${c.keys.map { it.id }}")
        fun tap(id: String) { val k = key(id); val x = k.x + k.w / 2; val y = k.y + k.h / 2; c.pointerDown(1, x, y, t); t += 60; c.pointerUp(1, x, y, t); t += 60 }
        fun type(s: String) { for (ch in s) if (ch == ' ') tap("space") else tap("k_$ch") }
        fun hold(id: String, ms: Long = 500) { val k = key(id); val x = k.x + k.w / 2; val y = k.y + k.h / 2; c.pointerDown(1, x, y, t); t += ms; c.tick(t); }
        fun release(id: String, dx: Float = 0f) { val k = key(id); val x = k.x + k.w / 2 + dx; val y = k.y + k.h / 2; t += 40; c.pointerUp(1, x, y, t); t += 60 }
        val text get() = editor.value
    }

    @Test fun tappingKeysTypesDevanagariOnAnIpadSizedScreen() {
        val r = Rigged(); r.type("namaste mera naam abhishek hai ")
        assertEquals("नमस्ते मेरा नाम अभिषेक है ", r.text)
        assertTrue(r.host.feedbacks > 20, "a feedback tick per press")
    }

    @Test fun compatibleEditorNeverUsesComposingOnTheFakeProxy() {
        val r = Rigged(); r.type("namas")
        assertEquals("", r.editor.composing)          // CompatEditor: text is rewritten, never marked
        assertTrue(r.text.isNotEmpty())
    }

    @Test fun globeKeyIsPresentAndAsksTheHostForTheNextKeyboard() {
        val r = Rigged(); r.tap("globe")
        assertEquals(1, r.host.nextKb)
        assertFalse(Rigged(globe = false).c.keys.any { it.id == "globe" })
    }

    @Test fun shiftThenLetterTypesCapitalInEnglishAndReleases() {
        val r = Rigged(mode = InputMode.ENGLISH); r.tap("shift"); assertEquals(1, r.c.shiftMode)
        r.tap("k_a")
        assertEquals(0, r.c.shiftMode)
        assertTrue(r.text.startsWith("A"), r.text)
    }

    @Test fun doubleTapShiftLocksCapsLock() {
        val r = Rigged(mode = InputMode.ENGLISH)
        val k = r.key("shift"); val x = k.x + k.w / 2; val y = k.y + k.h / 2
        r.c.pointerDown(1, x, y, 5000); r.c.pointerUp(1, x, y, 5050)
        r.c.pointerDown(1, x, y, 5150); r.c.pointerUp(1, x, y, 5200)
        assertEquals(2, r.c.shiftMode)
    }

    @Test fun longPressOpensIastPopupAndReleaseTypesIt() {
        val r = Rigged(mode = InputMode.SANSKRIT)
        r.hold("k_a"); assertNotNull(r.c.popup); assertTrue(r.c.popup!!.items.contains("ā"))
        r.release("k_a"); assertNull(r.c.popup)
        r.tap("space")
        assertEquals("आ ", r.text)
    }

    @Test fun layerAndPanelNavigation() {
        val r = Rigged()
        r.tap("layer"); assertTrue(r.c.keys.any { it.id == "t_1" })           // numbers
        r.tap("layer"); assertTrue(r.c.keys.any { it.id == "k_q" })           // back to letters
        r.tap("emoji"); assertEquals("emoji", r.c.panel); assertTrue(r.c.panelPages().isNotEmpty())
        r.c.panelInsert("🙏"); assertEquals("🙏", r.text)
        assertEquals("🕘", r.c.panelPages().first().title)                     // recents appear
        r.c.closePanel(); assertEquals("none", r.c.panel)
    }

    @Test fun symbolPickerHasVedicMarksAndIastAndIsReachable() {
        val r = Rigged(); r.tap("layer"); r.tap("sym"); r.tap("picker")
        assertEquals("symbols", r.c.panel)
        val titles = r.c.panelPages().map { it.title }
        assertTrue(titles.any { it.contains("Indic") } && titles.any { it.contains("IAST") }, titles.toString())
    }

    @Test fun languageKeySwitchesModesAndRelabelsTheSpaceBar() {
        val r = Rigged(); val before = r.c.modeLabel
        r.tap("mode"); assertTrue(r.c.modeLabel != before)
        // the key cycles in InputMode.displayOrder (संस्कृतम् · हिन्दी · English · IAST · देवनागरी), the same order as the pills
        val order = InputMode.displayOrder
        assertEquals(order[(order.indexOf(InputMode.HINDI) + 1) % order.size], r.c.session.settings.mode)
    }

    @Test fun suggestionsAreReadableAndPickable() {
        val r = Rigged(); r.type("namas")
        assertTrue(r.c.strip.size >= 2, r.c.strip.map { it.text }.toString())
        val i = r.c.strip.indexOfFirst { it.text == "नमस्ते" }
        assertTrue(i >= 0, r.c.strip.map { it.text }.toString())
        r.c.pickSuggestion(i)
        assertTrue(r.text.startsWith("नमस्ते"), r.text)
    }

    @Test fun passwordFieldTypesPlainLatin() {
        val r = Rigged(); r.c.setField(FieldKind.PASSWORD.ordinal, 0, false)
        r.type("namaste"); assertEquals("namaste", r.text)
        assertTrue(r.c.strip.isEmpty())
    }

    @Test fun layoutFollowsTheViewportForEveryIpadSize() {
        for ((w, h) in listOf(744f to 1133f, 1133f to 744f, 820f to 1180f, 1180f to 820f, 1024f to 1366f, 1366f to 1024f, 375f to 667f)) {
            val r = Rigged(w, h)
            assertTrue(r.c.keys.isNotEmpty() && r.c.heightPt > 100f, "$w x $h")
            assertTrue(r.c.keys.all { it.x >= 0f && it.x + it.w <= w + 0.5f }, "$w x $h keys inside")
            assertTrue(r.c.heightPt <= h * (if (w > h) 0.75f else 0.5f), "$w x $h height ${r.c.heightPt}")
        }
    }

    @Test fun backspaceKeyRepeatsWhileHeld() {
        val r = Rigged(); r.type("namaste ")
        val before = r.text.length
        r.hold("bksp", 900)
        var t = r.t; repeat(20) { t += 60; r.c.tick(t) }
        r.t = t; r.release("bksp")
        assertTrue(r.text.length < before - 2, "held backspace deleted: ${r.text}")
    }

    @Test fun spaceBarSlideMovesTheCursor() {
        val r = Rigged(); r.type("namaste ")
        val k = r.key("space"); val x = k.x + k.w / 2; val y = k.y + k.h / 2
        r.c.pointerDown(1, x, y, r.t); r.c.pointerMove(1, x - 80f, y, r.t + 50); r.c.pointerUp(1, x - 80f, y, r.t + 100)
        assertTrue(r.editor.cursor < r.text.length, "cursor moved left of the end")
    }

    @Test fun swiftFacadeCreatesAWorkingControllerAndFieldsCanBeSetByName() {
        val ed = FakeEditor(); val h = H()
        val c = KeyboardFactory.create(ed, h, globe = true, compatibleEditor = true)
        c.setViewport(820f, 1180f, true)
        c.setFieldNamed("PASSWORD", "DONE", false)
        assertEquals(app.vaakboard.core.privacy.FieldKind.PASSWORD, c.session.fieldKind)
        c.setFieldNamed("TEXT", "RETURN", false)
        assertTrue(c.keys.isNotEmpty() && c.keys.any { it.id == "globe" })
        assertFalse(c.palette == app.vaakboard.core.theme.Themes.light, "dark mode palette")
    }

    @Test fun staleHostChangesAreDetectedButOurOwnEditsAreNot() {
        val r = Rigged(); r.type("namas")
        assertTrue(r.c.isConsistent(r.text))                 // what the proxy shows is exactly what we composed
        assertFalse(r.c.isConsistent("something else"))      // the user moved or the host rewrote the field
    }

    @Test fun dictionaryRoundTripsThroughTheFacade() {
        val r = Rigged(); r.type("abhinandan ")
        val tsv = r.c.dictionaryTsv(); assertTrue(tsv.contains("H\t"))
        val r2 = Rigged(); r2.c.loadDictionary(tsv)
        assertTrue(r2.c.user.historySize() > 0)
    }

    @Test fun enterKeyLabelFollowsTheFieldsReturnKey() {
        val r = Rigged(); r.c.setField(FieldKind.SEARCH.ordinal, app.vaakboard.core.privacy.EnterAction.SEARCH.ordinal, false)
        assertEquals("Search", r.key("enter").label)
    }
}
