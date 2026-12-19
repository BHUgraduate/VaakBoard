package app.vaakboard.core.theme

import kotlin.math.pow

/** ARGB colours as Int. The shell decides System → Light/Dark from the OS setting; the palettes live here so they are testable. */
data class Palette(
    val name: String,
    val background: Int,
    val key: Int,
    val keyPressed: Int,
    val functionKey: Int,
    val label: Int,
    val secondaryLabel: Int,
    val accent: Int,
    val onAccent: Int,
    val stripBackground: Int,
    val divider: Int,
)

enum class ThemeChoice { SYSTEM, LIGHT, DARK, OLED, HIGH_CONTRAST }

object Themes {
    // The VaakBoard design system (docs/DESIGN_SYSTEM.md): warm ivory surfaces, terracotta accent, peach for the pressed
    // state, warm brown-greys for secondary ink. Every pair below is checked against WCAG in PlatformServicesTest.
    val light = Palette("Ivory", 0xFFF3EBDF.toInt(), 0xFFFFFCF7.toInt(), 0xFFF5DCCB.toInt(), 0xFFE8DCCB.toInt(), 0xFF2B211A.toInt(), 0xFF6E5D50.toInt(), 0xFFAD4A26.toInt(), 0xFFFFFFFF.toInt(), 0xFFFAF5EC.toInt(), 0xFFD8C9B6.toInt())
    // The same identity at night: warm umber surfaces (not blue-grey), a lighter terracotta that keeps 7:1 on the tray.
    val dark = Palette("Umber", 0xFF1B1613.toInt(), 0xFF2E2622.toInt(), 0xFF4D372B.toInt(), 0xFF241D1A.toInt(), 0xFFF6EEE4.toInt(), 0xFFC2B1A2.toInt(), 0xFFE8946A.toInt(), 0xFF2A1409.toInt(), 0xFF221C18.toInt(), 0xFF3B302A.toInt())
    val oled = Palette("OLED black", 0xFF000000.toInt(), 0xFF1A1A1C.toInt(), 0xFF2C2C30.toInt(), 0xFF101012.toInt(), 0xFFFFFFFF.toInt(), 0xFFB8BCC6.toInt(), 0xFF6FA0FF.toInt(), 0xFF000000.toInt(), 0xFF0A0A0B.toInt(), 0xFF2C2C30.toInt())
    val highContrast = Palette("High contrast", 0xFF000000.toInt(), 0xFFFFFFFF.toInt(), 0xFFFFE066.toInt(), 0xFFD0D0D0.toInt(), 0xFF000000.toInt(), 0xFF202020.toInt(), 0xFFFFE066.toInt(), 0xFF000000.toInt(), 0xFFFFFFFF.toInt(), 0xFF000000.toInt())

    fun resolve(choice: ThemeChoice, systemIsDark: Boolean): Palette = when (choice) {
        ThemeChoice.SYSTEM -> if (systemIsDark) dark else light
        ThemeChoice.LIGHT -> light
        ThemeChoice.DARK -> dark
        ThemeChoice.OLED -> oled
        ThemeChoice.HIGH_CONTRAST -> highContrast
    }
    val all = listOf(light, dark, oled, highContrast)

    /** WCAG 2.x contrast ratio between two opaque ARGB colours. */
    fun contrast(a: Int, b: Int): Double {
        val la = luminance(a); val lb = luminance(b)
        return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
    }

    private fun luminance(c: Int): Double {
        fun ch(v: Int): Double { val s = v / 255.0; return if (s <= 0.03928) s / 12.92 else ((s + 0.055) / 1.055).pow(2.4) }
        return 0.2126 * ch((c shr 16) and 0xFF) + 0.7152 * ch((c shr 8) and 0xFF) + 0.0722 * ch(c and 0xFF)
    }
}
