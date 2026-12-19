package app.vaakboard.core

import app.vaakboard.core.gesture.*
import app.vaakboard.core.layout.*
import app.vaakboard.core.session.InputMode
import kotlin.test.*

class GestureTest {
    private val layout = LayoutEngine.compute(Layouts.alpha(InputMode.SANSKRIT, false, false), DeviceMetrics(412f, 915f))
    private fun key(id: String) = layout.keys.first { it.def.id == id }
    private fun ctl(modes: List<String> = listOf("हिन्दी", "संस्कृतम्", "English", "IAST")) = KeyGestureController({ layout }, { modes })

    @Test fun tapProducesPreviewThenPress() {
        val c = ctl(); val k = key("k_a")
        val d = c.down(k.rect.centerX, k.rect.centerY, 0)
        assertTrue(d.single() is GestureOutput.Preview)
        val u = c.up(k.rect.centerX, k.rect.centerY, 80)
        assertEquals(KeyAction.Text("a"), (u.first() as GestureOutput.Press).action)
        assertTrue(u.last() is GestureOutput.Preview && (u.last() as GestureOutput.Preview).key == null)
    }

    @Test fun longPressOpensPopupAndSlideSelectsAlternate() {
        val c = ctl(); val k = key("k_s")                     // s → ś ṣ
        c.down(k.rect.centerX, k.rect.centerY, 0)
        assertTrue(c.tick(200).isEmpty())
        val open = c.tick(400).filterIsInstance<GestureOutput.PopupOpen>().single()
        assertEquals(listOf("ś", "ṣ"), open.items)
        val moved = c.move(k.rect.centerX + 40f, k.rect.centerY, 450)
        assertEquals(GestureOutput.PopupMove(1), moved.single())
        val up = c.up(k.rect.centerX + 40f, k.rect.centerY, 500)
        assertEquals(GestureOutput.Press(KeyAction.Text("ṣ")), up.first())
        assertTrue(up.contains(GestureOutput.PopupClose))
    }

    @Test fun releaseWithoutSlidingPicksTheFirstAlternate() {
        val c = ctl(); val k = key("k_a")
        c.down(k.rect.centerX, k.rect.centerY, 0); c.tick(500)
        assertEquals(GestureOutput.Press(KeyAction.Text("ā")), c.up(k.rect.centerX, k.rect.centerY, 600).first())
    }

    @Test fun popupStaysInsideTheWindow() {
        val c = ctl(); val k = key("k_q")                      // far left key
        c.down(k.rect.centerX, k.rect.centerY, 0)
        val open = c.tick(500).filterIsInstance<GestureOutput.PopupOpen>().single()
        assertTrue(open.anchor.left >= 0f && open.anchor.right <= layout.widthDp)
    }

    @Test fun spaceBarSwipeMovesTheCursorInSteps() {
        val c = ctl(); val k = key("space")
        c.down(k.rect.centerX, k.rect.centerY, 0)
        val out = c.move(k.rect.centerX + 70f, k.rect.centerY, 100)
        val total = out.filterIsInstance<GestureOutput.CursorMove>().sumOf { it.delta }
        assertTrue(total in 4..6, "moved $total")
        val back = c.move(k.rect.centerX, k.rect.centerY, 200).filterIsInstance<GestureOutput.CursorMove>().sumOf { it.delta }
        assertTrue(back in -6..-4, "back $back")
        assertTrue(c.up(k.rect.centerX, k.rect.centerY, 300).none { it is GestureOutput.Press }, "no space typed after a cursor swipe")
    }

    @Test fun spaceTapTypesSpace() {
        val c = ctl(); val k = key("space")
        c.down(k.rect.centerX, k.rect.centerY, 0)
        assertEquals(GestureOutput.Press(KeyAction.Space), c.up(k.rect.centerX + 3f, k.rect.centerY, 60).single())
    }

    @Test fun backspaceTapHoldRepeatAndWordDelete() {
        val c = ctl(); val k = key("bksp")
        c.down(k.rect.centerX, k.rect.centerY, 0)
        val outs = ArrayList<GestureOutput>()
        var t = 0L
        while (t < 1800) { t += 16; outs += c.tick(t) }
        val presses = outs.count { it is GestureOutput.Press }
        val words = outs.count { it is GestureOutput.DeleteWord }
        assertTrue(presses in 10..16, "single repeats $presses")
        assertTrue(words >= 1, "accelerates to word deletes")
        assertTrue(c.up(k.rect.centerX, k.rect.centerY, t).isEmpty(), "release after repeating adds nothing")
    }

    @Test fun backspaceSwipeLeftDeletesWords() {
        val c = ctl(); val k = key("bksp")
        c.down(k.rect.centerX, k.rect.centerY, 0)
        val a = c.move(k.rect.centerX - 60f, k.rect.centerY, 50)
        assertEquals(listOf(GestureOutput.DeleteWord), a)
        val b = c.move(k.rect.centerX - 120f, k.rect.centerY, 100)
        assertEquals(listOf(GestureOutput.DeleteWord), b)
        assertTrue(c.up(k.rect.centerX - 120f, k.rect.centerY, 150).isEmpty())
    }

    @Test fun languageKeyTapSwipeAndMenu() {
        val k = key("mode")
        val tap = ctl(); tap.down(k.rect.centerX, k.rect.centerY, 0)
        assertEquals(GestureOutput.Press(KeyAction.ModeSwitch), tap.up(k.rect.centerX, k.rect.centerY, 50).single())
        val swipe = ctl(); swipe.down(k.rect.centerX, k.rect.centerY, 0)
        assertEquals(GestureOutput.ModeStep(1), swipe.move(k.rect.centerX + 60f, k.rect.centerY, 40).single())
        val menu = ctl(); menu.down(k.rect.centerX, k.rect.centerY, 0)
        val open = menu.tick(500).filterIsInstance<GestureOutput.PopupOpen>().single()
        assertEquals(4, open.items.size)
        menu.move(k.rect.centerX + 85f, k.rect.centerY, 600)
        val chosen = menu.up(k.rect.centerX + 85f, k.rect.centerY, 700).filterIsInstance<GestureOutput.ModeChosen>().single()
        assertTrue(chosen.index in 1..3)
    }

    @Test fun slidingOffAKeyFollowsTheFingerToTheCorrectKey() {
        val c = ctl(); val a = key("k_a"); val s = key("k_s")
        c.down(a.rect.centerX, a.rect.centerY, 0)
        c.move(s.rect.centerX, s.rect.centerY, 30)
        assertEquals(GestureOutput.Press(KeyAction.Text("s")), c.up(s.rect.centerX, s.rect.centerY, 60).first())
    }

    @Test fun twoFingersDoNotInterfere() {
        val f1 = ctl(); val f2 = ctl(); val a = key("k_a"); val l = key("k_l")
        f1.down(a.rect.centerX, a.rect.centerY, 0); f2.down(l.rect.centerX, l.rect.centerY, 10)
        assertEquals(KeyAction.Text("l"), (f2.up(l.rect.centerX, l.rect.centerY, 50).first() as GestureOutput.Press).action)
        assertEquals(KeyAction.Text("a"), (f1.up(a.rect.centerX, a.rect.centerY, 60).first() as GestureOutput.Press).action)
    }

    @Test fun cancelCleansUp() {
        val c = ctl(); val k = key("k_a")
        c.down(k.rect.centerX, k.rect.centerY, 0); c.tick(500)
        assertTrue(c.cancel().contains(GestureOutput.PopupClose))
        assertFalse(c.isActive)
        assertNull(c.nextWakeupMs())
    }

    @Test fun shiftStateMachine() {
        val s = ShiftState()
        assertFalse(s.isUpper)
        s.tap(0); assertTrue(s.isUpper); s.charTyped(); assertFalse(s.isUpper)
        s.tap(1000); s.tap(1200); assertEquals(ShiftState.Mode.LOCK, s.mode); s.charTyped(); assertTrue(s.isUpper)
        s.tap(5000); assertFalse(s.isUpper)
    }
}

class PopupGeometryTest {
    @Test fun everyLongPressPopupFitsEveryWindowWidth() {
        val fc = app.vaakboard.core.layout.FieldLayoutContext(scholar = true)
        for (w in listOf(280f, 320f, 360f, 412f)) {
            for (mode in listOf(app.vaakboard.core.session.InputMode.HINDI, app.vaakboard.core.session.InputMode.SANSKRIT, app.vaakboard.core.session.InputMode.IAST)) {
                for (shift in listOf(false, true)) {
                    val def = app.vaakboard.core.layout.Layouts.alpha(mode, shift, true, fc)
                    val layout = app.vaakboard.core.layout.LayoutEngine.compute(def, app.vaakboard.core.layout.DeviceMetrics(w, 640f))
                    for (k in layout.keys.filter { it.def.longPress.isNotEmpty() }) {
                        val c = KeyGestureController({ layout }, { listOf("A", "B", "C") }, GestureConfig())
                        c.down(k.rect.centerX, k.rect.centerY, 0)
                        val open = c.tick(600).filterIsInstance<GestureOutput.PopupOpen>().singleOrNull() ?: continue
                        val tag = "w=$w $mode shift=$shift key=${k.def.id} items=${open.items.size}"
                        assertTrue(open.anchor.left >= 0f && open.anchor.right <= w + 0.01f, "$tag horizontally outside: ${open.anchor}")
                        assertTrue(open.anchor.top >= 0f, "$tag above the window")
                        assertTrue(open.itemWidthDp >= 30f, "$tag items too narrow: ${open.itemWidthDp}")
                        assertEquals(open.items.size * open.itemWidthDp, open.anchor.width, 0.01f)
                    }
                }
            }
        }
    }
}
