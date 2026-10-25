package app.vaakboard.core.layout

import app.vaakboard.core.session.InputMode

/**
 * Long-press alternates. In the transliterating modes they are IAST letters: typing "ā" into the Roman buffer
 * yields आ, so long-press is a precise override of the lenient spelling ("aa" vs "a"), not a separate system.
 */
object LongPress {
    private val iast: Map<String, List<String>> = mapOf(
        "a" to listOf("ā"), "i" to listOf("ī"), "u" to listOf("ū"), "e" to listOf("ē"), "o" to listOf("ō"),
        "r" to listOf("ṛ", "ṝ"), "l" to listOf("ḷ", "ḹ"),
        "n" to listOf("ṇ", "ṅ", "ñ"), "t" to listOf("ṭ"), "d" to listOf("ḍ"),
        "s" to listOf("ś", "ṣ"), "m" to listOf("ṃ", "m̐"), "h" to listOf("ḥ"), "c" to listOf("ch"),
    )
    private val latinAccents: Map<String, List<String>> = mapOf(
        "a" to listOf("à", "á", "â", "ä", "ã", "å", "ā"), "e" to listOf("è", "é", "ê", "ë", "ē"),
        "i" to listOf("ì", "í", "î", "ï", "ī"), "o" to listOf("ò", "ó", "ô", "ö", "õ", "ō"),
        "u" to listOf("ù", "ú", "û", "ü", "ū"), "n" to listOf("ñ"), "c" to listOf("ç"), "s" to listOf("ß", "ś"),
    )

    fun forKey(c: String, mode: InputMode, shift: Boolean, digitHint: String?): List<String> {
        val base = when (mode) {
            InputMode.HINDI, InputMode.SANSKRIT, InputMode.IAST -> iast[c].orEmpty()
            InputMode.ENGLISH -> latinAccents[c].orEmpty()
            InputMode.DEVANAGARI -> emptyList()
        }
        val cased = if (shift) base.map { it.uppercase() } else base
        return if (digitHint != null) listOf(digitHint) + cased else cased
    }

    fun symbolAlternates(s: String): List<String> = when (s) {
        "-" -> listOf("–", "—", "‐", "−")
        "." -> listOf("…", "।", "॥", "·")
        "," -> listOf("،", "‚")
        "?" -> listOf("¿")
        "!" -> listOf("¡")
        "'" -> listOf("‘", "’", "ʼ", "ऽ")
        "\"" -> listOf("“", "”", "„", "«", "»")
        "$" -> listOf("₹", "€", "£", "¥", "¢")
        "₹" -> listOf("$", "€", "£", "¥")
        "%" -> listOf("‰", "‱")
        "=" -> listOf("≠", "≈", "≡")
        "+" -> listOf("±")
        "(" -> listOf("[", "{", "⟨")
        ")" -> listOf("]", "}", "⟩")
        "0" -> listOf("०", "°", "⁰")
        "1" -> listOf("१", "¹", "½")
        "2" -> listOf("२", "²")
        "3" -> listOf("३", "³")
        "4" -> listOf("४", "⁴")
        "5" -> listOf("५", "⁵")
        "6" -> listOf("६", "⁶")
        "7" -> listOf("७", "⁷")
        "8" -> listOf("८", "⁸")
        "9" -> listOf("९", "⁹")
        "`" -> listOf("´", "ˋ", "ʼ")
        "*" -> listOf("×", "†", "‡", "★")
        "#" -> listOf("№", "♯")
        "@" -> listOf("©", "®", "™")
        "~" -> listOf("≈", "∼")
        "<" -> listOf("≤", "«", "‹", "⟨")
        ">" -> listOf("≥", "»", "›", "⟩")
        "|" -> listOf("।", "॥", "¦")
        "_" -> listOf("‾", "﹏")
        "^" -> listOf("ˆ", "∧")
        "{" -> listOf("⟦", "〈")
        "}" -> listOf("⟧", "〉")
        "&" -> listOf("§")
        "/" -> listOf("\\", "÷")
        else -> emptyList()
    }

    private val spokenNames = mapOf(
        'ā' to "a with macron", 'ī' to "i with macron", 'ū' to "u with macron", 'ṛ' to "r with dot below",
        'ṝ' to "r with dot below and macron", 'ḷ' to "l with dot below", 'ḹ' to "l with dot below and macron",
        'ṅ' to "n with dot above", 'ñ' to "n with tilde", 'ṭ' to "t with dot below", 'ḍ' to "d with dot below",
        'ṇ' to "n with dot below", 'ś' to "s with acute", 'ṣ' to "s with dot below", 'ṃ' to "m with dot below",
        'ḥ' to "h with dot below", '।' to "danda", '॥' to "double danda",
    )

    /** Screen-reader text for letters whose glyph a speech engine would read as nonsense or skip. */
    fun spoken(s: String): String = s.lowercase().firstOrNull()?.let { spokenNames[it] } ?: s
}
