package app.vaakboard.core.translit

import app.vaakboard.core.unicode.Dev

/** Devanagari → IAST (with a few ISO 15919 choices for Vedic/nasal marks). */
object DevanagariToIast {
    private val consonants = mapOf(
        'क' to "k", 'ख' to "kh", 'ग' to "g", 'घ' to "gh", 'ङ' to "ṅ",
        'च' to "c", 'छ' to "ch", 'ज' to "j", 'झ' to "jh", 'ञ' to "ñ",
        'ट' to "ṭ", 'ठ' to "ṭh", 'ड' to "ḍ", 'ढ' to "ḍh", 'ण' to "ṇ",
        'त' to "t", 'थ' to "th", 'द' to "d", 'ध' to "dh", 'न' to "n",
        'प' to "p", 'फ' to "ph", 'ब' to "b", 'भ' to "bh", 'म' to "m",
        'य' to "y", 'र' to "r", 'ल' to "l", 'व' to "v", 'श' to "ś", 'ष' to "ṣ", 'स' to "s", 'ह' to "h",
        'ळ' to "ḻ", 'ऩ' to "n", 'ऱ' to "r", 'ऴ' to "ḻ",
    )
    private val vowels = mapOf(
        'अ' to "a", 'आ' to "ā", 'इ' to "i", 'ई' to "ī", 'उ' to "u", 'ऊ' to "ū", 'ऋ' to "ṛ", 'ॠ' to "ṝ",
        'ऌ' to "ḷ", 'ॡ' to "ḹ", 'ए' to "e", 'ऐ' to "ai", 'ओ' to "o", 'औ' to "au",
        'ऑ' to "ŏ", 'ऍ' to "ĕ", 'ऎ' to "e", 'ऒ' to "o",
    )
    private val matras = mapOf(
        'ा' to "ā", 'ि' to "i", 'ी' to "ī", 'ु' to "u", 'ू' to "ū", 'ृ' to "ṛ", 'ॄ' to "ṝ", 'ॢ' to "ḷ", 'ॣ' to "ḹ",
        'े' to "e", 'ै' to "ai", 'ो' to "o", 'ौ' to "au", 'ॉ' to "ŏ", 'ॅ' to "ĕ", 'ॆ' to "e", 'ॊ' to "o",
    )
    private val digits = "0123456789"

    /**
     * @param keepFinalSchwa true for Sanskrit (rāma); false drops a final inherent "a" (Hindi rām).
     * @param asciiDigits    convert Devanagari digits to ASCII.
     */
    fun convert(text: String, keepFinalSchwa: Boolean = true, asciiDigits: Boolean = false): String {
        val sb = StringBuilder()
        var i = 0
        var pendingA = false // a consonant was just written and may need its inherent 'a'
        fun flushA(atEnd: Boolean) {
            if (pendingA) { if (!atEnd || keepFinalSchwa) sb.append('a'); pendingA = false }
        }
        while (i < text.length) {
            val c = text[i]
            val next = text.getOrNull(i + 1)
            when {
                Dev.isConsonant(c) -> {
                    flushA(false)
                    var roman = consonants[c] ?: ""
                    if (next == Dev.NUKTA) { roman = nuktaForm(c, roman); i++ }
                    sb.append(roman); pendingA = true
                }
                c == Dev.VIRAMA -> pendingA = false
                c == Dev.NUKTA -> {}
                matras.containsKey(c) -> { pendingA = false; sb.append(matras[c]) }
                vowels.containsKey(c) -> { flushA(false); sb.append(vowels[c]) }
                c == Dev.ANUSVARA -> { pendingA = flushInline(sb, pendingA); sb.append('ṃ') }
                c == Dev.CANDRABINDU -> { pendingA = flushInline(sb, pendingA); sb.append("m̐") }
                c == Dev.VISARGA -> { pendingA = flushInline(sb, pendingA); sb.append('ḥ') }
                c == Dev.AVAGRAHA -> { flushA(false); sb.append('\'') }
                c == Dev.DANDA -> { flushA(true); sb.append('|') }
                c == Dev.DOUBLE_DANDA -> { flushA(true); sb.append("||") }
                c == 'ॐ' -> { flushA(false); sb.append("oṃ") }
                Dev.isDigit(c) -> { flushA(true); sb.append(if (asciiDigits) digits[c - '०'] else c) }
                c == Dev.ZWJ || c == Dev.ZWNJ -> {}
                Dev.isVedicMark(c) -> {}
                else -> { flushA(true); sb.append(c) }
            }
            i++
        }
        flushA(true)
        return sb.toString()
    }

    private fun flushInline(sb: StringBuilder, pendingA: Boolean): Boolean {
        if (pendingA) sb.append('a')
        return false
    }

    private fun nuktaForm(c: Char, base: String) = when (c) {
        'क' -> "q"; 'ख' -> "kh"; 'ग' -> "ġ"; 'ज' -> "z"; 'ड' -> "ḍ"; 'ढ' -> "ḍh";  // IAST has no letter for ड़/ढ़; ṛ would collide with ऋ 'फ' -> "f"; 'य' -> "y"
        else -> base
    }
}
