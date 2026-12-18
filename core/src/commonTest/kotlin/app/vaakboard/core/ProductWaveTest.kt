package app.vaakboard.core

import app.vaakboard.core.personal.UserDictionary
import app.vaakboard.core.session.BufferEditor
import app.vaakboard.core.session.InputMode
import app.vaakboard.core.theme.Themes
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Regressions for the product-transformation wave (docs/PRODUCT_AUDIT.md A1, A7, A8). */
class ProductWaveTest {
    @Test fun shortcutsExpandInEnglishModeToo() {
        val r = Rig(InputMode.ENGLISH); r.user.addShortcut("brb", "be right back"); r.session.autoCapitalize = false
        r.type("so brb ")
        assertEquals("so be right back ", r.text)
        assertTrue(r.user.historyFor("brb").isEmpty(), "an expanded shortcut is not learned as a typed word")
    }

    @Test fun shortcutsStillExpandInHindi() {
        val r = Rig(InputMode.HINDI); r.user.addShortcut("oms", "ॐ शान्तिः")
        r.type("oms ")
        assertEquals("ॐ शान्तिः ", r.text)
    }

    @Test fun importObeysTheDictionaryBudget() {
        val big = buildString { for (i in 0 until 26_000) append("W\tशब्द").append(i).append("\t1\t0\n") }
        val d = UserDictionary()
        d.importTsv(big)
        assertTrue(d.allWords().size <= 20_000, "${d.allWords().size}")
        // words the person added explicitly are never evicted
        val e = UserDictionary(); e.importTsv(buildString { for (i in 0 until 21_000) append("W\tनाम").append(i).append("\t5\t1\n") })
        assertEquals(21_000, e.allWords().size)
    }

    @Test fun bufferEditorModelsComposing() {
        val b = BufferEditor()
        b.setComposing("नम"); b.setComposing("नमस्ते"); assertEquals("नमस्ते", b.composing)
        b.commit("नमस्ते "); assertEquals("नमस्ते ", b.text); assertEquals("", b.composing)
        b.deleteBefore(1); assertEquals("नमस्ते", b.text)
        assertEquals("स्ते", b.textBefore(4))
    }

    @Test fun designPaletteIsTheWarmIdentity() {
        val l = Themes.light
        assertEquals(0xFFAD4A26.toInt(), l.accent)            // terracotta
        assertEquals(0xFFF3EBDF.toInt(), l.background)        // ivory
        assertTrue(Themes.contrast(l.accent, l.background) >= 4.5, "accent is legible as bold text on the page")
        assertTrue(Themes.contrast(Themes.dark.accent, Themes.dark.background) >= 7.0)
    }
}
