package app.vaakboard.core.symbols

/**
 * Organised character sets for the picker: a few labelled groups per category instead of one giant grid.
 * Every entry is real Unicode text (tests verify each code point is assigned and combining marks are marks).
 */
data class SymbolGroup(val title: String, val items: List<String>)
data class SymbolCategory(val id: String, val title: String, val groups: List<SymbolGroup>)

object SymbolSets {
    private fun g(title: String, s: String) = SymbolGroup(title, s.trim().split(Regex("\\s+")).filter { it.isNotEmpty() })

    // Combining marks are shown on a dotted circle in the UI; here they are stored bare.
    val indic = SymbolCategory("indic", "Indic & Sanskrit", listOf(
        g("Punctuation & signs", "। ॥ ॰ ऽ ॐ ꣸ ꣹ ꣺ ꣻ"),
        g("Nasal & visarga", "ं ँ ः ꣳ ꣲ ꣴ ꣵ ꣶ ꣷ"),
        g("Vedic accents", "॑ ॒ ॓ ॔ ᳐ ᳑ ᳒ ᳚ ᳛ ᳜ ᳝ ᳞ ᳟ ᳠"),
        g("Vedic signs", "᳡ ᳢ ᳣ ᳤ ᳥ ᳦ ᳧ ᳨ ᳩ ᳪ ᳫ ᳬ ᳭ ᳮ ᳯ ᳰ ᳱ ᳲ ᳳ ᳵ ᳶ"),
        g("Vowels (rare)", "ऌ ॡ ऍ ऑ ॲ ऄ ॳ ॴ ॵ ॶ ॷ"),
        g("Digits", "० १ २ ३ ४ ५ ६ ७ ८ ९"),
    ))

    val iast = SymbolCategory("iast", "IAST & transliteration", listOf(
        g("Vowels", "ā ī ū ṛ ṝ ḷ ḹ ē ō ai au"),
        g("Consonants", "ṅ ñ ṭ ḍ ṇ ś ṣ ṃ ṁ ḥ m̐"),
        g("Capitals", "Ā Ī Ū Ṛ Ṝ Ḷ Ḹ Ṅ Ñ Ṭ Ḍ Ṇ Ś Ṣ Ṃ Ḥ"),
        g("ISO 15919 / regional", "r̥ ṟ ḻ ṉ ĕ ŏ ê ô ẖ ḫ"),
        g("Separators", "· ʼ ’ ‐ - ‑"),
    ))

    val punctuation = SymbolCategory("punct", "Punctuation", listOf(
        g("Basic", ". , ? ! : ; … ·"),
        g("Quotes", "“ ” ‘ ’ „ « » ‹ › \" '"),
        g("Brackets", "( ) [ ] { } < > ⟨ ⟩ ⟦ ⟧ 〈 〉"),
        g("Dashes", "- – — ― ‐"),
        g("Editorial", "† ‡ § ¶ ※ ° ′ ″ * ‖ ¦"),
    ))

    val math = SymbolCategory("math", "Mathematics", listOf(
        g("Operators", "+ − × ÷ = ≠ ≈ ≡ ± ∓ < > ≤ ≥ ≪ ≫"),
        g("Calculus & algebra", "√ ∛ ∞ ∑ ∏ ∫ ∮ ∂ ∆ ∇ ∝ % ‰ π"),
        g("Sets & logic", "∈ ∉ ∪ ∩ ⊂ ⊃ ⊆ ⊇ ∅ ∀ ∃ ∧ ∨ ¬ ⇒ ⇔ ∴ ∵"),
        g("Fractions", "½ ⅓ ⅔ ¼ ¾ ⅛ ⅜ ⅝ ⅞"),
    ))

    val arrows = SymbolCategory("arrows", "Arrows", listOf(
        g("Simple", "← → ↑ ↓ ↔ ↕ ↖ ↗ ↘ ↙"),
        g("Double & other", "⇐ ⇒ ⇔ ⇑ ⇓ ↦ ↩ ↪ ↺ ↻ ⟵ ⟶ ⟷"),
    ))

    val greek = SymbolCategory("greek", "Greek", listOf(
        g("Lowercase", "α β γ δ ε ζ η θ ι κ λ μ ν ξ ο π ρ σ ς τ υ φ χ ψ ω"),
        g("Uppercase", "Α Β Γ Δ Ε Ζ Η Θ Ι Κ Λ Μ Ν Ξ Ο Π Ρ Σ Τ Υ Φ Χ Ψ Ω"),
    ))

    val phonetic = SymbolCategory("phonetic", "Phonetic (IPA)", listOf(
        g("Vowels", "ə ɛ ɔ ɪ ʊ æ ɑ ɒ ʌ ɜ ɐ"),
        g("Consonants", "ʃ ʒ ŋ ɲ ɳ ɖ ʈ ɡ ɣ θ ð ʂ ʐ ç x χ ɦ ʔ"),
        g("Modifiers", "ʰ ʱ ʷ ʲ ː ˈ ˌ ˑ ̃ ̥ ̬"),
    ))

    val currency = SymbolCategory("currency", "Currency", listOf(
        g("Common", "₹ $ € £ ¥ ¢ ₩ ₽ ₪ ₺ ฿ ₱ ₫ ₦ ₨ ₿"),
    ))

    val scripts = SymbolCategory("scripts", "Super & subscripts", listOf(
        g("Superscripts", "⁰ ¹ ² ³ ⁴ ⁵ ⁶ ⁷ ⁸ ⁹ ⁺ ⁻ ⁼ ⁽ ⁾ ⁿ ⁱ"),
        g("Subscripts", "₀ ₁ ₂ ₃ ₄ ₅ ₆ ₇ ₈ ₉ ₊ ₋ ₌ ₍ ₎"),
    ))

    val all: List<SymbolCategory> = listOf(indic, iast, punctuation, currency, math, arrows, greek, phonetic, scripts)
}

/** A small most-recently-used list (symbols, emoji). Local only; the host decides whether to persist it. */
class RecentList(private val max: Int = 24) {
    private val items = ArrayList<String>()
    fun use(item: String) { items.remove(item); items.add(0, item); while (items.size > max) items.removeAt(items.size - 1) }
    fun all(): List<String> = items.toList()
    fun clear() = items.clear()
    fun load(saved: List<String>) { items.clear(); items.addAll(saved.take(max)) }
}
