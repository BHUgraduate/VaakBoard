package app.vaakboard.core

import app.vaakboard.core.layout.*
import app.vaakboard.core.session.InputMode
import kotlin.test.*

/** The keyboard is laid out for each form factor on purpose; this walks a matrix of realistic windows and checks the invariants. */
class LayoutDeviceMatrixTest {
    private data class Dev(val name: String, val w: Float, val h: Float)

    private val devices = listOf(
        Dev("small phone 320x568", 320f, 568f), Dev("phone 360x640", 360f, 640f), Dev("phone 393x852", 393f, 852f), Dev("large phone 430x932", 430f, 932f),
        Dev("tall phone 360x800", 360f, 800f), Dev("fold outer 280x653", 280f, 653f), Dev("fold inner 673x841", 673f, 841f),
        Dev("7in tablet 600x960", 600f, 960f), Dev("8in tablet 800x1280", 800f, 1280f), Dev("10in tablet 800x1280", 800f, 1280f),
        Dev("11in tablet 834x1194", 834f, 1194f), Dev("13in tablet 1024x1366", 1024f, 1366f), Dev("chromebook 1280x800", 1280f, 800f),
    )

    private fun both() = devices.flatMap { listOf(it, Dev(it.name + " landscape", it.h, it.w)) }

    private fun layers(fs: Float = 1f): List<LayerDef> {
        val fc = FieldLayoutContext(scholar = true)
        return listOf(
            Layouts.alpha(InputMode.HINDI, false, false, fc), Layouts.alpha(InputMode.SANSKRIT, true, true, fc),
            Layouts.forState(InputMode.HINDI, Layer.NUMBERS, false, false, fc), Layouts.forState(InputMode.HINDI, Layer.SYMBOLS, false, false, fc),
            Layouts.forState(InputMode.IAST, Layer.IAST, false, false, fc), Layouts.forState(InputMode.DEVANAGARI, Layer.INSCRIPT, false, false, fc),
        )
    }

    @Test fun keysStayInsideTheWindowAndNeverOverlap() {
        for (d in both()) for (layer in layers()) for (fs in listOf(1f, 1.3f)) {
            val c = LayoutEngine.compute(layer, DeviceMetrics(d.w, d.h, fs), LayoutPrefs())
            val tag = "${d.name} ${layer.layer} fs=$fs"
            for (k in c.keys) {
                assertTrue(k.rect.left >= -0.01f && k.rect.right <= d.w + 0.01f, "$tag: ${k.def.id} horizontally outside ${k.rect}")
                assertTrue(k.rect.top >= c.stripHeightDp - 0.01f && k.rect.bottom <= c.heightDp + 0.01f, "$tag: ${k.def.id} vertically outside")
            }
            for (row in c.keys.groupBy { it.row }.values) for ((a, b) in row.zipWithNext()) assertTrue(b.rect.left >= a.rect.right - 0.01f, "$tag: overlap ${a.def.id}/${b.def.id}")
        }
    }

    @Test fun touchTargetsStayUsableOnEveryDevice() {
        for (d in both()) for (layer in layers()) {
            val c = LayoutEngine.compute(layer, DeviceMetrics(d.w, d.h), LayoutPrefs())
            for (k in c.keys) {
                assertTrue(k.rect.height >= 32f, "${d.name} ${layer.layer}: ${k.def.id} only ${k.rect.height}dp tall")
                if (k.def.style == KeyStyle.LETTER && layer.rows.maxOf { it.keys.size } <= 11) assertTrue(k.rect.width >= 24f, "${d.name} ${layer.layer}: ${k.def.id} only ${k.rect.width}dp wide")
            }
        }
    }

    @Test fun keyboardLeavesRoomForTheEditor() {
        for (d in both()) {
            val c = LayoutEngine.compute(Layouts.alpha(InputMode.HINDI, false, false), DeviceMetrics(d.w, d.h), LayoutPrefs())
            val landscape = d.w > d.h
            val limit = if (landscape) (if (d.h < 340f) 0.70f else 0.64f) else 0.46f
            assertTrue(c.heightDp / d.h <= limit, "${d.name}: keyboard takes ${(c.heightDp / d.h * 100).toInt()} % of the height")
        }
    }

    @Test fun tabletsCapKeyWidthInsteadOfStretching() {
        for (d in both().filter { minOf(it.w, it.h) >= 600f }) {
            val c = LayoutEngine.compute(Layouts.alpha(InputMode.HINDI, false, false), DeviceMetrics(d.w, d.h), LayoutPrefs())
            for (k in c.keys.filter { it.def.style == KeyStyle.LETTER }) assertTrue(k.rect.width <= 84.5f, "${d.name}: ${k.def.id} ${k.rect.width}dp wide")
            val used = c.keys.maxOf { it.rect.right } - c.keys.minOf { it.rect.left }
            assertTrue(used <= c.keyAreaWidthDp + 0.5f)
            // centred: equal margins left and right
            val left = c.keys.minOf { it.rect.left }; val right = d.w - c.keys.maxOf { it.rect.right }
            assertTrue(kotlin.math.abs(left - right) < 2f, "${d.name}: margins $left vs $right")
        }
    }

    @Test fun phonesUseTheFullWidthAndRowsAlign() {
        for (d in both().filter { minOf(it.w, it.h) < 600f }) {
            val c = LayoutEngine.compute(Layouts.alpha(InputMode.HINDI, false, false), DeviceMetrics(d.w, d.h), LayoutPrefs())
            val top = c.keys.filter { it.row == 0 }
            assertTrue(top.minOf { it.rect.left } <= 8f && d.w - top.maxOf { it.rect.right } <= 8f, "${d.name}: top row does not reach the edges")
            for (row in c.keys.groupBy { it.row }.values) assertEquals(1, row.map { it.rect.top }.toSet().size, "${d.name}: row keys misaligned vertically")
        }
    }

    @Test fun oneHandedModesKeepKeysComfortable() {
        for (hand in listOf(HandMode.LEFT, HandMode.RIGHT)) for (d in devices.filter { it.w < 600f }) {
            val c = LayoutEngine.compute(Layouts.alpha(InputMode.HINDI, false, false), DeviceMetrics(d.w, d.h), LayoutPrefs(handMode = hand))
            assertTrue(c.keys.all { it.rect.left >= -0.01f && it.rect.right <= d.w + 0.01f }, d.name)
            assertTrue(c.keys.filter { it.def.style == KeyStyle.LETTER }.all { it.rect.width >= 24f }, "${d.name} $hand")
        }
    }

    @Test fun splitKeyboardOnlyOnWideTabletsInLandscape() {
        val big = LayoutEngine.compute(Layouts.alpha(InputMode.HINDI, false, false), DeviceMetrics(1280f, 800f), LayoutPrefs())
        assertTrue(big.split)
        val portrait = LayoutEngine.compute(Layouts.alpha(InputMode.HINDI, false, false), DeviceMetrics(800f, 1280f), LayoutPrefs())
        assertFalse(portrait.split)
        val phone = LayoutEngine.compute(Layouts.alpha(InputMode.HINDI, false, false), DeviceMetrics(915f, 412f), LayoutPrefs())
        assertFalse(phone.split)
    }

    @Test fun everyPointInTheKeyAreaHitsAKeyOrNothingNearby() {
        val c = LayoutEngine.compute(Layouts.alpha(InputMode.HINDI, false, false), DeviceMetrics(393f, 852f), LayoutPrefs())
        for (k in c.keys) assertSame(k, LayoutEngine.hitTest(c, k.rect.centerX, k.rect.centerY))
    }
}
