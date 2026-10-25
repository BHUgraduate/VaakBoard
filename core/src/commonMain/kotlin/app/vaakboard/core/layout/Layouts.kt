package app.vaakboard.core.layout

import app.vaakboard.core.privacy.EnterAction
import app.vaakboard.core.privacy.FieldKind
import app.vaakboard.core.session.InputMode

/** What the focused field needs from the keyboard beyond letters: an "@" or "/" key, and the right Enter label. */
data class FieldLayoutContext(
    val field: FieldKind = FieldKind.TEXT,
    val enter: EnterAction = EnterAction.RETURN,
    /** Scholar mode: a key on the bottom row opens the IAST layer (ā ī ū ṛ ṝ ḷ ḹ ṅ ñ ṭ ḍ ṇ ś ṣ ṃ ḥ). */
    val scholar: Boolean = false,
    /** Show the small Devanagari equivalent on Latin keys in Hindi/Sanskrit mode. */
    val devanagariHints: Boolean = true,
    /** iOS: add the globe key that switches to the next system keyboard. */
    val globe: Boolean = false,
) {
    val enterLabel: String get() = when (enter) {
        EnterAction.RETURN -> "↵"; EnterAction.GO -> "Go"; EnterAction.SEARCH -> "Search"
        EnterAction.SEND -> "Send"; EnterAction.NEXT -> "Next"; EnterAction.DONE -> "Done"
    }
    val enterA11y: String get() = when (enter) { EnterAction.RETURN -> "Return"; else -> enterLabel }
}

/** Builds the key layers. Pure data: the same definitions drive rendering, hit-testing, accessibility and tests. */
object Layouts {
    /** The Devanagari a plain Latin key produces in Hindi/Sanskrit mode — shown small so newcomers never wonder which key to press. */
    private val devHint = mapOf(
        "a" to "अ", "b" to "ब", "c" to "च", "d" to "द", "e" to "ए", "f" to "फ़", "g" to "ग", "h" to "ह", "i" to "इ", "j" to "ज",
        "k" to "क", "l" to "ल", "m" to "म", "n" to "न", "o" to "ओ", "p" to "प", "q" to "क़", "r" to "र", "s" to "स", "t" to "त",
        "u" to "उ", "v" to "व", "w" to "व", "x" to "क्ष", "y" to "य", "z" to "ज़",
    )

    private fun letter(c: String, mode: InputMode, shift: Boolean, hint: String? = null, showDev: Boolean = true): KeyDef {
        val out = if (shift) c.uppercase() else c
        val sub = if (showDev && (mode == InputMode.HINDI || mode == InputMode.SANSKRIT)) devHint[c] else null
        return KeyDef(
            id = "k_$c", label = out, action = KeyAction.Text(out), longPress = LongPress.forKey(c, mode, shift, hint),
            hint = hint, subHint = sub, a11yLabel = out,
        )
    }

    private fun fn(id: String, label: String, action: KeyAction, w: Float = 1.5f, a11y: String = label) =
        KeyDef(id, label, action, w, KeyStyle.FUNCTION, a11yLabel = a11y)

    private val topRowDigits = "1234567890"

    fun alpha(mode: InputMode, shift: Boolean, numberRow: Boolean, fc: FieldLayoutContext = FieldLayoutContext()): LayerDef {
        val r1 = "qwertyuiop".mapIndexed { i, c -> letter(c.toString(), mode, shift, if (!numberRow) topRowDigits[i].toString() else null, fc.devanagariHints) }
        val r2 = "asdfghjkl".map { letter(it.toString(), mode, shift, null, fc.devanagariHints) }
        val r3 = "zxcvbnm".map { letter(it.toString(), mode, shift, null, fc.devanagariHints) }
        val rows = ArrayList<RowDef>()
        if (numberRow) rows += RowDef(topRowDigits.map { KeyDef("n_$it", it.toString(), KeyAction.Text(it.toString()), style = KeyStyle.LETTER) })
        rows += RowDef(r1)
        rows += RowDef(r2, 0.5f, 0.5f)
        rows += RowDef(
            listOf(fn("shift", if (shift) "⇧" else "⇧", KeyAction.Shift, 1.5f, "Shift")) + r3 + fn("bksp", "⌫", KeyAction.Backspace, 1.5f, "Delete"),
        )
        rows += bottomRow(mode, Layer.NUMBERS, "123", "Numbers and symbols", fc)
        return LayerDef(Layer.ALPHA, rows)
    }

    private fun bottomRow(mode: InputMode, goLayer: Layer, goLabel: String, goA11y: String, fc: FieldLayoutContext = FieldLayoutContext()): RowDef {
        val indic = mode == InputMode.HINDI || mode == InputMode.SANSKRIT || mode == InputMode.DEVANAGARI
        val punct = if (fc.field == FieldKind.EMAIL) KeyDef("at", "@", KeyAction.Text("@"), 1f, KeyStyle.LETTER, listOf(".", "_", "-", ".com", "+"), a11yLabel = "At sign")
        else if (fc.field == FieldKind.URL) KeyDef("slash", "/", KeyAction.Text("/"), 1f, KeyStyle.LETTER, listOf(".com", ".in", ".org", ":", "-", "_", "?", "&", "="), a11yLabel = "Slash")
        else if (indic) KeyDef("danda", "।", KeyAction.Text("।"), 1f, KeyStyle.LETTER, listOf("॥", ".", ",", "?", "!", "ऽ"), a11yLabel = "Danda")
        else KeyDef("period", ".", KeyAction.Text("."), 1f, KeyStyle.LETTER, listOf(",", "?", "!", "'", "\"", ":", ";", "-"))
        val scholarKey = if (fc.scholar && fc.field in setOf(FieldKind.TEXT, FieldKind.MULTILINE, FieldKind.SEARCH))
            listOf(fn("iast", "ā", KeyAction.GoLayer(Layer.IAST), 1f, "IAST letters"))
        else emptyList()
        val globeKey = if (fc.globe) listOf(fn("globe", "🌐", KeyAction.NextKeyboard, 1f, "Next keyboard")) else emptyList()
        return RowDef(listOf(
            fn("layer", goLabel, KeyAction.GoLayer(goLayer), 1.4f, goA11y),
            fn("mode", mode.nativeLabel.take(2), KeyAction.ModeSwitch, 1.2f, "Switch language. Current: ${mode.label}"),
            fn("emoji", "☺", KeyAction.GoPanel(Panel.EMOJI), 1f, "Emoji, symbols and clipboard"),
        ) + globeKey + scholarKey + listOf(
            KeyDef("space", mode.nativeLabel, KeyAction.Space, if (scholarKey.isEmpty() && globeKey.isEmpty()) 4f else if (scholarKey.isNotEmpty() && globeKey.isNotEmpty()) 2f else 3f, KeyStyle.SPACE, a11yLabel = "Space"),
            punct,
            KeyDef("enter", fc.enterLabel, KeyAction.Enter, if (fc.enter == EnterAction.RETURN) 1.6f else 2.0f, KeyStyle.PRIMARY_ACTION, a11yLabel = fc.enterA11y),
        ))
    }

    fun numbers(mode: InputMode, fc: FieldLayoutContext = FieldLayoutContext()): LayerDef {
        val t = { s: String -> KeyDef("t_$s", s, KeyAction.Text(s), longPress = LongPress.symbolAlternates(s)) }
        val rows = listOf(
            RowDef("1234567890".map { t(it.toString()) }),
            RowDef(listOf("-", "/", ":", ";", "(", ")", "₹", "&", "@", "\"").map(t)),
            RowDef(listOf(fn("sym", "#+=", KeyAction.GoLayer(Layer.SYMBOLS), 1.5f, "More symbols")) +
                listOf(".", ",", "?", "!", "'").map(t) + fn("bksp", "⌫", KeyAction.Backspace, 1.5f, "Delete")),
            bottomRow(mode, Layer.ALPHA, "ABC", "Letters", fc),
        )
        return LayerDef(Layer.NUMBERS, rows)
    }

    fun symbols(mode: InputMode, fc: FieldLayoutContext = FieldLayoutContext()): LayerDef {
        val t = { s: String -> KeyDef("t_$s", s, KeyAction.Text(s), longPress = LongPress.symbolAlternates(s)) }
        val rows = listOf(
            RowDef(listOf("[", "]", "{", "}", "#", "%", "^", "*", "+", "=").map(t)),
            RowDef(listOf("_", "\\", "|", "~", "<", ">", "$", "€", "£", "¥").map(t)),
            RowDef(listOf(fn("num", "123", KeyAction.GoLayer(Layer.NUMBERS), 1.4f, "Numbers")) +
                listOf("`", "।", "॥", "…", "•", "°").map(t) +
                fn("picker", "Ω", KeyAction.GoPanel(Panel.SYMBOL_PICKER), 1.1f, "More symbols, Vedic marks and scholarly characters") +
                fn("bksp", "⌫", KeyAction.Backspace, 1.4f, "Delete")),
            bottomRow(mode, Layer.ALPHA, "ABC", "Letters", fc),
        )
        return LayerDef(Layer.SYMBOLS, rows)
    }

    /** The scholar's layer: every IAST letter one tap away, plus the marks that matter in Sanskrit text. */
    fun iast(shift: Boolean): LayerDef {
        fun k(s: String): KeyDef { val o = if (shift) s.uppercase() else s; return KeyDef("i_$s", o, KeyAction.Text(o), a11yLabel = LongPress.spoken(o)) }
        val rows = listOf(
            RowDef(listOf("ā", "ī", "ū", "ṛ", "ṝ", "ḷ", "ḹ", "e", "o").map(::k)),
            RowDef(listOf("ṅ", "ñ", "ṭ", "ḍ", "ṇ", "ś", "ṣ", "ṃ", "ḥ").map(::k)),
            RowDef(listOf(fn("shift", "⇧", KeyAction.Shift, 1.5f, "Shift")) +
                listOf("m̐", "'", "-", "·").map { KeyDef("i_$it", it, KeyAction.Text(it), a11yLabel = LongPress.spoken(it)) } +
                listOf("।", "॥").map { KeyDef("i_$it", it, KeyAction.Text(it)) } + fn("bksp", "⌫", KeyAction.Backspace, 1.5f, "Delete")),
            RowDef(listOf(
                fn("layer", "ABC", KeyAction.GoLayer(Layer.ALPHA), 1.4f, "Letters"),
                fn("picker", "Ω", KeyAction.GoPanel(Panel.SYMBOL_PICKER), 1.2f, "Scholarly symbols"),
                KeyDef("space", "IAST", KeyAction.Space, 4f, KeyStyle.SPACE, a11yLabel = "Space"),
                KeyDef("enter", "↵", KeyAction.Enter, 1.6f, KeyStyle.PRIMARY_ACTION, a11yLabel = "Return"),
            )),
        )
        return LayerDef(Layer.IAST, rows)
    }

    /** Standard INSCRIPT. Keys emit the *Latin key* and the session maps it, so hardware and on-screen agree. */
    fun inscript(shift: Boolean): LayerDef {
        fun key(latin: Char): KeyDef {
            val typed = if (shift) (if (latin.isLetter()) latin.uppercaseChar() else shiftSym(latin)) else latin
            val deva = app.vaakboard.core.session.InscriptMap.map(typed)
            return KeyDef("x_$latin", deva, KeyAction.Text(typed.toString()), a11yLabel = deva)
        }
        val rows = listOf(
            RowDef("qwertyuiop[]".map(::key)),
            RowDef("asdfghjkl;'".map(::key)),
            RowDef(listOf(fn("shift", "⇧", KeyAction.Shift, 1.5f, "Shift")) + "zxcvbnm/".map(::key) +
                fn("bksp", "⌫", KeyAction.Backspace, 1.5f, "Delete")),
            bottomRow(InputMode.DEVANAGARI, Layer.NUMBERS, "123", "Numbers and symbols"),
        )
        return LayerDef(if (shift) Layer.INSCRIPT_SHIFT else Layer.INSCRIPT, rows)
    }

    private fun shiftSym(c: Char) = when (c) { ';' -> ':'; '\'' -> '"'; ',' -> '<'; '.' -> '>'; '/' -> '?'; '[' -> '{'; ']' -> '}'; else -> c }

    fun forState(mode: InputMode, layer: Layer, shift: Boolean, numberRow: Boolean, fc: FieldLayoutContext = FieldLayoutContext()): LayerDef = when (layer) {
        Layer.NUMBERS -> numbers(mode, fc)
        Layer.SYMBOLS -> symbols(mode, fc)
        Layer.IAST -> iast(shift)
        Layer.INSCRIPT, Layer.INSCRIPT_SHIFT -> inscript(shift)
        else -> if (mode == InputMode.DEVANAGARI) inscript(shift) else alpha(mode, shift, numberRow, fc)
    }
}
