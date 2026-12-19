package app.vaakboard.core

import app.vaakboard.core.layout.*
import app.vaakboard.core.session.InputMode
import kotlin.test.*

class LayoutTest {
    private data class Dev(val name: String, val w: Float, val h: Float)

    private val devices = listOf(
        Dev("iPhone SE portrait", 375f, 667f), Dev("iPhone SE landscape", 667f, 375f),
        Dev("small Android 320x568", 320f, 568f), Dev("Pixel portrait", 412f, 915f), Dev("Pixel landscape", 915f, 412f),
        Dev("iPhone 15 Pro Max", 430f, 932f), Dev("Fold inner portrait", 673f, 841f),
        Dev("iPad mini portrait", 744f, 1133f), Dev("iPad Pro 12.9 landscape", 1366f, 1024f),
        Dev("iPad portrait", 820f, 1180f), Dev("Android tablet landscape", 1280f, 800f), Dev("Android tablet portrait", 800f, 1280f),
    )
    private val fontScales = listOf(1f, 1.3f, 1.6f)

    private fun allLayers(): List<LayerDef> {
        val out = ArrayList<LayerDef>()
        for (mode in InputMode.entries) for (shift in listOf(false, true)) for (nr in listOf(false, true))
            out += Layouts.alpha(mode, shift, nr)
        for (mode in InputMode.entries) { out += Layouts.numbers(mode); out += Layouts.symbols(mode) }
        out += Layouts.iast(false); out += Layouts.iast(true); out += Layouts.inscript(false); out += Layouts.inscript(true)
        return out
    }

    @Test fun everyLayerFitsEveryDeviceWithSaneKeys() {
        var checked = 0
        for (d in devices) for (fs in fontScales) for (layer in allLayers()) for (hand in HandMode.entries) {
            val m = DeviceMetrics(d.w, d.h, fs, insetBottomDp = 16f)
            val l = LayoutEngine.compute(layer, m, LayoutPrefs(handMode = hand))
            val ctx = "${d.name} fs=$fs ${layer.layer} $hand"
            for (k in l.keys) {
                assertTrue(k.rect.left >= -0.01f && k.rect.right <= d.w + 0.01f, "$ctx key ${k.def.id} out of window: ${k.rect}")
                assertTrue(k.rect.height >= (if (m.orientation == Orientation.LANDSCAPE && m.deviceClass == DeviceClass.PHONE) 32f else LayoutEngine.MIN_KEY_HEIGHT) - 0.01f, "$ctx key height ${k.rect.height}")
                val minW = if (d.w < 360f) 20f else 22f
                assertTrue(k.rect.width >= minW, "$ctx key ${k.def.id} width ${k.rect.width}")
            }
            // keys of the same row never overlap
            for (row in l.keys.groupBy { it.row }.values) {
                val s = row.sortedBy { it.rect.left }
                for (i in 1 until s.size) assertTrue(s[i].rect.left >= s[i - 1].rect.right - 0.01f, "$ctx overlap in row")
            }
            checked++
        }
        assertTrue(checked > 3000, "checked $checked")
    }

    @Test fun keyboardNeverEatsTheScreen() {
        for (d in devices) {
            val m = DeviceMetrics(d.w, d.h, insetBottomDp = 0f)
            val l = LayoutEngine.compute(Layouts.alpha(InputMode.HINDI, false, false), m)
            val landscape = d.w > d.h
            val limit = if (landscape) 0.72f else 0.50f   // the floor on key height may push small landscape windows slightly above the target
            assertTrue(l.heightDp <= d.h * limit, "${d.name}: ${l.heightDp} of ${d.h}")
        }
    }

    @Test fun tabletsCapKeyWidthAndCentre() {
        val m = DeviceMetrics(1366f, 1024f)
        val l = LayoutEngine.compute(Layouts.alpha(InputMode.ENGLISH, false, false), m, LayoutPrefs(allowSplit = false))
        val widest = l.keys.maxOf { it.rect.width }
        assertTrue(widest <= 84f * 4.1f, "no stretched space bar")           // space bar weight 4
        assertTrue(l.keys.filter { it.def.style == KeyStyle.LETTER }.all { it.rect.width <= 84.5f })
        assertTrue(l.originXDp > 0f, "centred")
        assertFalse(l.split)
    }

    @Test fun tabletLandscapeCanSplit() {
        val m = DeviceMetrics(1180f, 820f)
        val l = LayoutEngine.compute(Layouts.alpha(InputMode.ENGLISH, false, false), m)
        assertTrue(l.split)
        val row1 = l.keys.filter { it.row == 0 }.sortedBy { it.rect.left }
        val gaps = (1 until row1.size).map { row1[it].rect.left - row1[it - 1].rect.right }
        assertTrue(gaps.max() > gaps.min() * 3, "a clear central gap: $gaps")
        val noSplit = LayoutEngine.compute(Layouts.alpha(InputMode.ENGLISH, false, false), m, LayoutPrefs(allowSplit = false))
        assertFalse(noSplit.split)
    }

    @Test fun oneHandedShrinksAndAnchorsToTheCorrectSide() {
        val m = DeviceMetrics(412f, 915f)
        val both = LayoutEngine.compute(Layouts.alpha(InputMode.HINDI, false, false), m)
        val left = LayoutEngine.compute(Layouts.alpha(InputMode.HINDI, false, false), m, LayoutPrefs(handMode = HandMode.LEFT))
        val right = LayoutEngine.compute(Layouts.alpha(InputMode.HINDI, false, false), m, LayoutPrefs(handMode = HandMode.RIGHT))
        assertTrue(left.keyAreaWidthDp < both.keyAreaWidthDp)
        assertEquals(0f, left.originXDp, 0.01f)
        assertEquals(412f, right.originXDp + right.keyAreaWidthDp, 0.01f)
    }

    @Test fun insetsAreRespected() {
        val m = DeviceMetrics(915f, 412f, insetLeftDp = 48f, insetRightDp = 48f)
        val l = LayoutEngine.compute(Layouts.alpha(InputMode.HINDI, false, false), m)
        assertTrue(l.keys.minOf { it.rect.left } >= 48f)
        assertTrue(l.keys.maxOf { it.rect.right } <= 915f - 48f + 0.01f)
    }

    @Test fun heightPreferencesScaleRows() {
        val m = DeviceMetrics(412f, 915f)
        val normal = LayoutEngine.compute(Layouts.alpha(InputMode.HINDI, false, false), m)
        val tall = LayoutEngine.compute(Layouts.alpha(InputMode.HINDI, false, false), m, LayoutPrefs(heightScale = 1.2f))
        val large = LayoutEngine.compute(Layouts.alpha(InputMode.HINDI, false, false), m, LayoutPrefs(largeKeys = true))
        assertTrue(tall.rowHeightDp > normal.rowHeightDp)
        assertTrue(large.rowHeightDp > normal.rowHeightDp)
    }

    @Test fun hitTestFindsKeysAndForgivesTheGutter() {
        val l = LayoutEngine.compute(Layouts.alpha(InputMode.HINDI, false, false), DeviceMetrics(412f, 915f))
        for (k in l.keys) assertSame(k, LayoutEngine.hitTest(l, k.rect.centerX, k.rect.centerY))
        val a = l.keys.first { it.def.id == "k_q" }; val b = l.keys.first { it.def.id == "k_w" }
        val gutterX = (a.rect.right + b.rect.left) / 2
        assertNotNull(LayoutEngine.hitTest(l, gutterX, a.rect.centerY))
        assertNull(LayoutEngine.hitTest(l, -50f, -50f))
    }

    @Test fun layersContainWhatTheBriefRequires() {
        fun texts(l: LayerDef) = l.rows.flatMap { it.keys }.mapNotNull { (it.action as? KeyAction.Text)?.text }.toSet()
        val iast = texts(Layouts.iast(false))
        for (c in listOf("ā", "ī", "ū", "ṛ", "ṝ", "ḷ", "ḹ", "ṅ", "ñ", "ṭ", "ḍ", "ṇ", "ś", "ṣ", "ṃ", "ḥ", "।", "॥")) assertTrue(c in iast, c)
        val iastUpper = texts(Layouts.iast(true))
        for (c in listOf("Ā", "Ī", "Ū", "Ṛ", "Ṝ", "Ḷ", "Ḹ", "Ṅ", "Ñ", "Ṭ", "Ḍ", "Ṇ", "Ś", "Ṣ", "Ṃ", "Ḥ")) assertTrue(c in iastUpper, c)
        val sym = texts(Layouts.numbers(InputMode.HINDI)) + texts(Layouts.symbols(InputMode.HINDI))
        for (c in listOf("@", "#", "₹", "$", "€", "£", "%", "&", "*", "+", "-", "=", "/", "\\", "_", ".", ",", "?", "!", ":", ";", "।", "॥", "(", ")", "[", "]", "\"", "'")) assertTrue(c in sym, c)
        val digits = texts(Layouts.numbers(InputMode.HINDI)); for (d in "0123456789") assertTrue(d.toString() in digits)
    }

    @Test fun longPressGivesIastOnVowelsAndConsonants() {
        val l = Layouts.alpha(InputMode.SANSKRIT, false, false)
        fun lp(id: String) = l.rows.flatMap { it.keys }.first { it.id == id }.longPress
        assertTrue("ā" in lp("k_a")); assertTrue("ī" in lp("k_i")); assertTrue("ū" in lp("k_u"))
        assertTrue("ṛ" in lp("k_r") && "ṝ" in lp("k_r")); assertTrue("ś" in lp("k_s") && "ṣ" in lp("k_s"))
        assertTrue("ṭ" in lp("k_t")); assertTrue("ḍ" in lp("k_d")); assertTrue("ṇ" in lp("k_n") && "ṅ" in lp("k_n") && "ñ" in lp("k_n"))
        assertTrue("ṃ" in lp("k_m")); assertTrue("ḥ" in lp("k_h"))
        // digits on the top row when there is no number row
        assertTrue("1" in lp("k_q"))
        val upper = Layouts.alpha(InputMode.SANSKRIT, true, false).rows.flatMap { it.keys }.first { it.id == "k_a" }.longPress
        assertTrue("Ā" in upper)
        val en = Layouts.alpha(InputMode.ENGLISH, false, false).rows.flatMap { it.keys }.first { it.id == "k_e" }.longPress
        assertTrue("é" in en)
    }

    @Test fun fieldAwareBottomRowAndEnterLabel() {
        fun ids(fc: FieldLayoutContext) = Layouts.alpha(InputMode.HINDI, false, false, fc).rows.last().keys
        val email = ids(FieldLayoutContext(app.vaakboard.core.privacy.FieldKind.EMAIL))
        assertTrue(email.any { it.id == "at" && it.longPress.contains(".com") })
        val url = ids(FieldLayoutContext(app.vaakboard.core.privacy.FieldKind.URL))
        assertTrue(url.any { it.id == "slash" && it.longPress.contains(".com") })
        assertTrue(ids(FieldLayoutContext()).any { it.id == "danda" })
        val search = ids(FieldLayoutContext(enter = app.vaakboard.core.privacy.EnterAction.SEARCH)).first { it.id == "enter" }
        assertEquals("Search", search.label); assertEquals("Search", search.a11yLabel)
        assertEquals("Return", ids(FieldLayoutContext()).first { it.id == "enter" }.a11yLabel)
        // numbers and symbols layers follow the same field context
        assertTrue(Layouts.numbers(InputMode.HINDI, FieldLayoutContext(app.vaakboard.core.privacy.FieldKind.EMAIL)).rows.last().keys.any { it.id == "at" })
    }

    @Test fun scholarModeAddsAnIastKeyOnlyWhereItBelongs() {
        fun hasIast(fc: FieldLayoutContext) = Layouts.alpha(InputMode.SANSKRIT, false, false, fc).rows.last().keys.any { it.action == KeyAction.GoLayer(Layer.IAST) }
        assertFalse(hasIast(FieldLayoutContext()))
        assertTrue(hasIast(FieldLayoutContext(scholar = true)))
        assertFalse(hasIast(FieldLayoutContext(app.vaakboard.core.privacy.FieldKind.EMAIL, scholar = true)))
        // the extra key must not break any device's layout
        val l = LayoutEngine.compute(Layouts.alpha(InputMode.SANSKRIT, false, false, FieldLayoutContext(scholar = true)), DeviceMetrics(320f, 568f))
        assertTrue(l.keys.all { it.rect.width >= 20f })
        // and the IAST layer must return to letters
        assertTrue(Layouts.iast(false).rows.flatMap { it.keys }.any { it.action == KeyAction.GoLayer(Layer.ALPHA) })
    }

    @Test fun everyActionIsReachable() {
        // no dead features: each layer, panel and the voice key is the target of at least one key somewhere
        val keys = allLayers().flatMap { l -> l.rows.flatMap { it.keys } } + Layouts.alpha(InputMode.HINDI, false, false, FieldLayoutContext(scholar = true)).rows.flatMap { it.keys }
        val layers = keys.mapNotNull { (it.action as? KeyAction.GoLayer)?.layer }.toSet()
        for (l in listOf(Layer.ALPHA, Layer.NUMBERS, Layer.SYMBOLS, Layer.IAST)) assertTrue(l in layers, l.name)
        val panels = keys.mapNotNull { (it.action as? KeyAction.GoPanel)?.panel }.toSet()
        assertTrue(Panel.EMOJI in panels && Panel.SYMBOL_PICKER in panels)
    }

    @Test fun everyKeyIsAccessible() {
        for (layer in allLayers()) for (k in layer.rows.flatMap { it.keys }) {
            assertTrue(k.a11yLabel.isNotBlank(), "${layer.layer}/${k.id}")
        }
        assertEquals("a with macron", LongPress.spoken("ā"))
        assertEquals("danda", LongPress.spoken("।"))
    }
}
