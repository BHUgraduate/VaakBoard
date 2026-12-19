package app.vaakboard.core.unicode

/** Code points and character classes for Devanagari. All output of VaakBoard is plain Unicode. */
object Dev {
    const val CANDRABINDU = 'ँ'
    const val ANUSVARA = 'ं'
    const val VISARGA = 'ः'
    const val AVAGRAHA = 'ऽ'
    const val NUKTA = '़'
    const val VIRAMA = '्'
    const val DANDA = '।'
    const val DOUBLE_DANDA = '॥'
    const val ZWNJ = '‌'
    const val ZWJ = '‍'

    fun isConsonant(c: Char) = c in 'क'..'ह' || c in 'क़'..'य़' || c in 'ॸ'..'ॿ'
    fun isIndependentVowel(c: Char) = c in 'ऄ'..'औ' || c == 'ॠ' || c == 'ॡ' || c in 'ॲ'..'ॷ'
    fun isMatra(c: Char) = c in 'ऺ'..'ौ' && c != NUKTA && c != AVAGRAHA ||
        c in 'ॕ'..'ॗ' || c == 'ॢ' || c == 'ॣ'
    fun isVedicMark(c: Char) = c in '॑'..'॔' || c in '᳐'..'ᳺ' || c in '꣠'..'꣱'
    fun isSign(c: Char) = c == CANDRABINDU || c == ANUSVARA || c == VISARGA || c == 'ऀ'
    fun isDevanagari(c: Char) = c in 'ऀ'..'ॿ' || c in '꣠'..'ꣿ' || c in '᳐'..'᳿'
    fun isDigit(c: Char) = c in '०'..'९'

    /** A character that carries meaning inside a Devanagari word (letters, vowel signs, marks). */
    fun isWordChar(c: Char) = isDevanagari(c) && c != DANDA && c != DOUBLE_DANDA && !isDigit(c) || c == ZWJ || c == ZWNJ
    fun isDevanagariDanda(c: Char) = c == DANDA || c == DOUBLE_DANDA

    fun containsDevanagari(s: CharSequence) = s.any { isDevanagari(it) }

    private val ASCII_TO_DEV_DIGIT = "०१२३४५६७८९"
    fun toDevanagariDigits(s: String) = s.map { if (it in '0'..'9') ASCII_TO_DEV_DIGIT[it - '0'] else it }.joinToString("")
    fun toAsciiDigits(s: String) = s.map { if (isDigit(it)) '0' + (it - '०') else it }.joinToString("")
}

object UnicodeText {
    /**
     * Canonical form used everywhere internally. NFC composes IAST letters (ṛ, ṝ, ś, …) and
     * decomposes the Devanagari nukta "composition exclusions" (क़ → क + ़), which is the form
     * recommended by the Unicode Standard for interchange.
     */
    fun normalize(s: String): String = platformNfc(s)

    fun isCombining(c: Char): Boolean = when (c.category) {
        CharCategory.NON_SPACING_MARK, CharCategory.COMBINING_SPACING_MARK, CharCategory.ENCLOSING_MARK -> true
        else -> false
    }

    // UTF-16 helpers (kotlin-common has no Character.* code-point API)
    private fun isHigh(c: Char) = c in '\uD800'..'\uDBFF'
    private fun isLow(c: Char) = c in '\uDC00'..'\uDFFF'
    private fun charCount(cp: Int) = if (cp >= 0x10000) 2 else 1
    private fun codePointBefore(s: CharSequence, index: Int): Int {
        val lo = s[index - 1]
        if (isLow(lo) && index >= 2 && isHigh(s[index - 2])) return 0x10000 + ((s[index - 2].code - 0xD800) shl 10) + (lo.code - 0xDC00)
        return lo.code
    }

    /**
     * How many UTF-16 units one Backspace removes from the end of [before].
     * - Emoji (surrogate pairs, ZWJ sequences, skin tones, flags, variation selectors) go as a whole.
     * - Devanagari deletes one *editing unit*: a vowel sign, anusvara, candrabindu or visarga alone (so a user can fix
     *   just the matra), but a consonant together with the virama (and any ZWJ/ZWNJ) that joined it to the letter before,
     *   and a nukta together with its base. Backspace therefore never leaves a dangling virama or a bare nukta:
     *   क्ष → क, शान्तिः → शान्ति → शान्त → शान → शा → श.
     * - Latin with combining diacritics deletes the base letter together with its marks.
     */
    fun backspaceLength(before: CharSequence): Int {
        if (before.isEmpty()) return 0
        var end = before.length
        val last = before[end - 1]
        if (Dev.isDevanagari(last) || last == Dev.ZWJ || last == Dev.ZWNJ) return devanagariUnit(before)
        var start = end
        // Walk back over one emoji/grapheme-like unit.
        while (start > 0) {
            val cp = codePointBefore(before, start)
            val len = charCount(cp)
            val isModifier = cp == 0xFE0F || cp == 0xFE0E || cp in 0x1F3FB..0x1F3FF || cp == 0x20E3 || isCombiningCp(cp)
            if (isModifier) { start -= len; continue }
            start -= len
            // ZWJ joiner before this base → keep consuming the sequence.
            if (start > 0 && before[start - 1] == Dev.ZWJ && isEmojiCp(cp)) { start -= 1; continue }
            // Regional indicator pair (flags).
            if (cp in 0x1F1E6..0x1F1FF && start > 0) {
                val prev = codePointBefore(before, start)
                if (prev in 0x1F1E6..0x1F1FF && regionalRun(before, start) % 2 == 1) start -= charCount(prev)
            }
            break
        }
        return end - start
    }

    /**
     * How many UTF-16 units the cursor passes when it moves one position right over [after]: a whole akshara (consonant,
     * nukta, virama-joined consonants, vowel signs, nasal/visarga) or a whole emoji / base letter with its marks.
     * Used when the host does not honour DPAD key events and the cursor has to be placed explicitly.
     */
    fun forwardLength(after: CharSequence): Int {
        if (after.isEmpty()) return 0
        var i = 0
        val n = after.length
        fun cp(at: Int): Int = if (after[at] in '\uD800'..'\uDBFF' && at + 1 < n && after[at + 1] in '\uDC00'..'\uDFFF')
            0x10000 + ((after[at].code - 0xD800) shl 10) + (after[at + 1].code - 0xDC00) else after[at].code
        if (Dev.isConsonant(after[0]) || Dev.isIndependentVowel(after[0])) {
            i = 1
            while (i < n) {
                val c = after[i]
                when {
                    c == Dev.NUKTA || Dev.isMatra(c) || Dev.isSign(c) || Dev.isVedicMark(c) -> i++
                    c == Dev.VIRAMA -> { i++; if (i < n && isJoiner(after[i])) i++; if (i < n && Dev.isConsonant(after[i])) i++ else break }
                    else -> break
                }
            }
            return i
        }
        i = if (cp(0) >= 0x10000) 2 else 1
        while (i < n) {                                   // marks, variation selectors, skin tones, ZWJ sequences
            val c = cp(i)
            val len = if (c >= 0x10000) 2 else 1
            val joinsNext = after[i - 1] == Dev.ZWJ
            if (isCombiningCp(c) || c == 0xFE0F || c == 0xFE0E || c in 0x1F3FB..0x1F3FF || c == 0x20E3 || after[i] == Dev.ZWJ || joinsNext) i += len else break
        }
        return i
    }

    private fun isJoiner(c: Char) = c == Dev.ZWJ || c == Dev.ZWNJ

    /** Length of the Devanagari editing unit that ends [s]; see [backspaceLength]. */
    private fun devanagariUnit(s: CharSequence): Int {
        var i = s.length
        var c = s[i - 1]
        // a joiner on its own (or after a virama) belongs to the letter it modifies
        if (isJoiner(c) && !(i >= 2 && s[i - 2] == Dev.VIRAMA)) return 1
        if (c == Dev.NUKTA && i >= 2 && Dev.isConsonant(s[i - 2])) { i -= 1; c = s[i - 1] }     // consonant + nukta is one letter
        else if (!Dev.isConsonant(c)) return 1                       // matra, sign, virama, vowel, digit, danda: one code point
        i -= 1                                                       // the consonant itself
        var j = i                                                    // …plus the virama (and joiner) that fused it to the previous letter
        if (j >= 1 && isJoiner(s[j - 1])) j -= 1
        if (j >= 2 && s[j - 1] == Dev.VIRAMA && (Dev.isConsonant(s[j - 2]) || s[j - 2] == Dev.NUKTA)) i = j - 1
        return s.length - i
    }

    private fun regionalRun(s: CharSequence, endExclusive: Int): Int {
        var i = endExclusive; var n = 0
        while (i > 0) {
            val cp = codePointBefore(s, i)
            if (cp !in 0x1F1E6..0x1F1FF) break
            n++; i -= charCount(cp)
        }
        return n
    }

    private fun isCombiningCp(cp: Int): Boolean =
        cp < 0x10000 && (cp.toChar().category == CharCategory.NON_SPACING_MARK || cp.toChar().category == CharCategory.ENCLOSING_MARK)

    private fun isEmojiCp(cp: Int) = if (cp < 0x10000) cp >= 0x2190 && !cp.toChar().isLetterOrDigit() else cp in 0x1F000..0x1FAFF
}
