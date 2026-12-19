package app.vaakboard.core.grammar

import app.vaakboard.core.unicode.Dev
import app.vaakboard.core.unicode.UnicodeText

/**
 * Sanskrit external sandhi: joins two words the way they are written together (राम + ईश्वर → रामेश्वर, नमः + ते → नमस्ते).
 *
 * Implemented rules (Pāṇinian names in brackets), applied at the junction only, directly on Devanagari:
 *  * vowel + vowel — dīrgha (a+a → ā, i+i → ī, u+u → ū, ṛ+ṛ → ṝ), guṇa (a+i → e, a+u → o, a+ṛ → ar), vṛddhi (a+e → ai, a+o → au),
 *    yaṇ (i/u/ṛ + unlike vowel → y/v/r), e/o + a → e/o + avagraha (pūrvarūpa), ai/au + vowel → āy/āv (ayādi);
 *  * visarga — aḥ + a → o' ; aḥ + voiced consonant → o ; other vowel + ḥ + vowel/voiced → r ; ḥ + c/ch → ś, + ṭ/ṭh → ṣ, + t/th → s;
 *  * consonants — t/k/ṭ/p + vowel or voiced → d/g/ḍ/b; t + c/ch → c, + j/jh → j, + l → l, + n/m → n; m + consonant → anusvāra;
 *    any final consonant + vowel simply joins (kim + api → kimapi).
 *
 * Returns null when no rule covers the junction or when the joined form would be identical to plain concatenation with a space
 * removed and no change (nothing to teach). It never guesses: an unknown ending returns null rather than an invented form.
 * This is not a full Aṣṭādhyāyī implementation (no internal sandhi, no optional variants beyond the standard one, no ṇatva/ṣatva).
 */
object Sandhi {
    private enum class V(val indep: Char, val matra: Char?) {
        A('अ', null), AA('आ', 'ा'), I('इ', 'ि'), II('ई', 'ी'), U('उ', 'ु'), UU('ऊ', 'ू'), R('ऋ', 'ृ'), RR('ॠ', 'ॄ'),
        E('ए', 'े'), AI('ऐ', 'ै'), O('ओ', 'ो'), AU('औ', 'ौ');
    }

    private val byIndep = V.entries.associateBy { it.indep }
    private val byMatra = V.entries.filter { it.matra != null }.associateBy { it.matra!! }
    private const val VOICED = "गघङजझञडढणदधनबभमयरलवह"

    fun join(first: String, second: String): String? {
        val a = UnicodeText.normalize(first.trim()); val b = UnicodeText.normalize(second.trim())
        if (a.isEmpty() || b.isEmpty() || !Dev.containsDevanagari(a) || !Dev.containsDevanagari(b)) return null
        if (a.any { it.isWhitespace() } || b.any { it.isWhitespace() }) return null
        val out = when {
            a.last() == Dev.VISARGA -> visarga(a.dropLast(1), b)
            a.last() == Dev.VIRAMA && a.length >= 2 && Dev.isConsonant(a[a.length - 2]) -> consonant(a.dropLast(2), a[a.length - 2], b)
            else -> vowel(a, b)
        } ?: return null
        return if (out == a + b) null else out
    }

    // ---- vowel junctions --------------------------------------------------------------------------------------------------------

    /** Splits the final vowel off [w]: (stem without it, the vowel, whether the stem ends in a consonant that takes a matra). */
    private fun finalVowel(w: String): Triple<String, V, Boolean>? {
        val last = w.last()
        byMatra[last]?.let { v -> return if (w.length >= 2 && Dev.isConsonant(w[w.length - 2])) Triple(w.dropLast(1), v, true) else null }
        byIndep[last]?.let { v -> return Triple(w.dropLast(1), v, false) }
        if (Dev.isConsonant(last)) return Triple(w, V.A, true)        // inherent a
        return null
    }

    private fun initialVowel(w: String): Pair<V, String>? = byIndep[w.first()]?.let { it to w.drop(1) }

    /** Writes vowel [v] after [stem] (as a matra if the stem ends in a consonant), then [rest]. */
    private fun put(stem: String, onConsonant: Boolean, v: V, rest: String): String =
        if (onConsonant) stem + (v.matra?.toString() ?: "") + rest else stem + v.indep + rest

    private fun vowel(a: String, b: String): String? {
        val (stem, v1, onCons) = finalVowel(a) ?: return null
        val (v2, rest) = initialVowel(b) ?: return null
        fun merged(v: V) = put(stem, onCons, v, rest)
        val aLike = v1 == V.A || v1 == V.AA
        return when {
            aLike && (v2 == V.A || v2 == V.AA) -> merged(V.AA)
            (v1 == V.I || v1 == V.II) && (v2 == V.I || v2 == V.II) -> merged(V.II)
            (v1 == V.U || v1 == V.UU) && (v2 == V.U || v2 == V.UU) -> merged(V.UU)
            v1 == V.R && v2 == V.R -> merged(V.RR)
            aLike && (v2 == V.I || v2 == V.II) -> merged(V.E)
            aLike && (v2 == V.U || v2 == V.UU) -> merged(V.O)
            aLike && (v2 == V.R || v2 == V.RR) -> if (onCons && rest.isNotEmpty() && Dev.isConsonant(rest.first())) stem + "र्" + rest else null
            aLike && (v2 == V.E || v2 == V.AI) -> merged(V.AI)
            aLike && (v2 == V.O || v2 == V.AU) -> merged(V.AU)
            // yaṇ: the first vowel becomes its semivowel, which joins the following vowel
            v1 == V.I || v1 == V.II -> semivowel(stem, onCons, 'य', v2, rest)
            v1 == V.U || v1 == V.UU -> semivowel(stem, onCons, 'व', v2, rest)
            v1 == V.R -> semivowel(stem, onCons, 'र', v2, rest)
            (v1 == V.E || v1 == V.O) && v2 == V.A -> a + Dev.AVAGRAHA + rest
            v1 == V.AI -> semivowel(put(stem, onCons, V.AA, ""), true, 'य', v2, rest, afterVowel = true)
            v1 == V.AU -> semivowel(put(stem, onCons, V.AA, ""), true, 'व', v2, rest, afterVowel = true)
            else -> null
        }
    }

    private fun semivowel(stem: String, onCons: Boolean, y: Char, v2: V, rest: String, afterVowel: Boolean = false): String? {
        if (!onCons) return null                                         // a bare initial i/u word (इ, उ) is not joined
        val base = if (afterVowel) stem else stem + Dev.VIRAMA            // C + ् + य …  or  …ā + य …
        return base + y + (v2.matra?.toString() ?: "") + rest
    }

    // ---- visarga ------------------------------------------------------------------------------------------------------------------

    private fun visarga(stem: String, b: String): String? {
        if (stem.isEmpty()) return null
        val first = b.first()
        when (first) {                                                       // before a voiceless stop: the matching sibilant
            'च', 'छ' -> return stem + "श्" + b                                // रामः + च → रामश्च
            'ट', 'ठ' -> return stem + "ष्" + b
            'त', 'थ' -> return stem + "स्" + b                                // नमः + ते → नमस्ते
        }
        val (_, before, onCons) = finalVowel(stem) ?: return null
        val start = byIndep[first]
        return when (before) {
            V.A -> when {
                first == 'अ' -> put(stem, onCons, V.O, "") + Dev.AVAGRAHA + b.drop(1)   // रामः + अत्र → रामोऽत्र
                first in VOICED -> put(stem, onCons, V.O, "") + b                        // मनः + रथ → मनोरथ
                else -> null                                                             // aḥ + other vowel: visarga drops, words stay apart
            }
            V.AA -> null                                                                 // āḥ + vowel/voiced: visarga drops
            else -> when {
                start != null -> stem + "र" + (start.matra?.toString() ?: "") + b.drop(1) // हरिः + अयम् → हरिरयम्
                first in VOICED && first != 'र' -> stem + "र्" + b                        // गुरुः + देवः → गुरुर्देवः
                else -> null
            }
        }
    }

    // ---- final consonants ---------------------------------------------------------------------------------------------------------

    private fun consonant(stem: String, c: Char, b: String): String? {
        val first = b.first()
        val vowelStart = byIndep[first]
        val voicedStart = vowelStart != null || first in VOICED
        val replaced: Char = when {
            c == 'त' && (first == 'च' || first == 'छ') -> 'च'
            c == 'त' && (first == 'ज' || first == 'झ') -> 'ज'
            c == 'त' && first == 'ल' -> 'ल'
            (c == 'त' || c == 'द') && (first == 'न' || first == 'म') -> 'न'
            c == 'त' && voicedStart -> 'द'
            c == 'क' && voicedStart -> 'ग'
            c == 'ट' && voicedStart -> 'ड'
            c == 'प' && voicedStart -> 'ब'
            else -> c
        }
        if (c == 'म' && vowelStart == null) return stem + Dev.ANUSVARA + b       // m + consonant → anusvāra
        return if (vowelStart != null) stem + replaced + (vowelStart.matra?.toString() ?: "") + b.drop(1)
        else stem + replaced + Dev.VIRAMA + b
    }
}
