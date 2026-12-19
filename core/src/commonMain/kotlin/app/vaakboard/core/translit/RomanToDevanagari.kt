package app.vaakboard.core.translit

import app.vaakboard.core.unicode.Dev
import app.vaakboard.core.unicode.UnicodeText

/** How strictly Roman letters are mapped, and how the inherent vowel ("schwa") is treated. */
enum class TranslitStyle {
    /** Hindi-style: word-final consonants stay bare (no virama); n/m before stops become anusvara. */
    HINDI,
    /** Sanskrit-style: final consonants take virama; explicit "a" required; "h" after a vowel → visarga. */
    SANSKRIT,
}

private enum class VowelId(val independent: String, val matra: String) {
    A("अ", ""), AA("आ", "ा"), I("इ", "ि"), II("ई", "ी"), U("उ", "ु"), UU("ऊ", "ू"),
    RI("ऋ", "ृ"), RII("ॠ", "ॄ"), LI("ऌ", "ॢ"), LII("ॡ", "ॣ"),
    E("ए", "े"), AI("ऐ", "ै"), O("ओ", "ो"), AU("औ", "ौ"),
}

/**
 * One unit of the word. [src] is the exact piece of the typed text the unit came from ("" for a unit a rule inserted, or for the
 * second letter of a digraph such as "ksh"), so the conversion can explain itself (see [RomanToDevanagari.explain]).
 */
private sealed interface Unit {
    val src: String
    /** [loose]: the letter came from a plain-ASCII digraph ("sh") rather than an explicit IAST/ITRANS letter, so spelling rules may refine it. */
    data class Cons(val deva: String, val roman: String, val loose: Boolean = false, override val src: String = "") : Unit
    data class Vow(val id: VowelId, override val src: String = "") : Unit
    data class Mark(val ch: Char, override val src: String = "") : Unit
    data class Lit(val text: String, override val src: String = "") : Unit
}

private fun Unit.withSrc(s: String): Unit = when (this) {
    is Unit.Cons -> copy(src = s); is Unit.Vow -> copy(src = s); is Unit.Mark -> copy(src = s); is Unit.Lit -> copy(src = s)
}

/** One written syllable (akṣara) of the output and the typed letters that produced it: "ste" → "स्ते". */
data class Mapping(val roman: String, val devanagari: String)

/**
 * Lenient Roman → Devanagari transliteration of a single word.
 *
 * Accepts, in the same word and without any mode switch: IAST (ā ṭ ś ṃ ḥ …), ITRANS-style capitals
 * (T D N Sh M H), and everyday spellings (aa/ee/oo, sh, chh, kh, ksh, jn, gy). The output is always
 * canonical Unicode (see [UnicodeText.normalize]).
 *
 * With [hindiHeuristics] (HINDI style only) three Hinglish conventions that no letter-by-letter scheme can express
 * are applied, because they cover the great majority of unknown words people type:
 *  - a final single "a" is long: mera → मेरा, accha → अच्छा, kya → क्या;
 *  - Hindi verb endings drop the inner schwa: karna → करना, lagta → लगता, usne → उसने;
 *  - nasal endings: hain → हैं, mein → में, hoon → हूँ, doston → दोस्तों.
 * The literal reading remains available as a lower-ranked alternative.
 */
class RomanToDevanagari(private val style: TranslitStyle, private val hindiHeuristics: Boolean = true) {

    fun convertWord(raw: String): String = explain(raw).joinToString("") { it.devanagari }

    /**
     * The same conversion as [convertWord], returned syllable by syllable with the typed letters behind each one, after every
     * spelling rule has run — so "namaste" explains itself as na → न, ma → म, ste → स्ते, and "karna" as ka → क, r → र, na → ना
     * (the Hindi verb rule shows up as a bare र). Joining the [Mapping.devanagari] parts gives exactly [convertWord]'s result.
     */
    fun explain(raw: String): List<Mapping> {
        val word = prepare(UnicodeText.normalize(raw))
        val iast = hasIastLetters(word)
        val strict = word.any { it in STRICT_IAST_LETTERS }          // letters that name one exact phoneme; ṃ / ḥ alone do not make a word "strict"
        var units = tokenize(word, iast)
        if (!strict) units = applyRetroflexHarmony(units)
        if (style == TranslitStyle.HINDI && hindiHeuristics && !iast) units = applyHindiHeuristics(units)
        return build(applyNasalRules(applyVocalicR(units, iast), iast), iast)
    }

    // ---- preprocessing --------------------------------------------------------------------------------

    private fun hasIastLetters(s: String) = s.any { it in IAST_LETTERS } || s.contains('̐')

    /** Capitals are ITRANS shortcuts only *inside* a word; the first letter and ALL-CAPS words are plain. */
    private fun prepare(s: String): String {
        if (s.isEmpty()) return s
        if (style == TranslitStyle.HINDI) return s.lowercase()
        val letters = s.filter { it.isLetter() }
        if (letters.length > 1 && letters.all { it.isUpperCase() }) return s.lowercase()
        return s.substring(0, 1).lowercase() + s.substring(1)
    }

    // ---- tokenizer ------------------------------------------------------------------------------------

    private fun tokenize(s: String, iast: Boolean): List<Unit> {
        val out = ArrayList<Unit>()
        var i = 0
        while (i < s.length) {
            // Hindi: word-initial "gy" is ज्ञ (gyān, gyānī).
            if (style == TranslitStyle.HINDI && i == 0 && s.startsWith("gy")) {
                out += cons("ज", "j").withSrc("gy"); out += cons("ञ", "ñ"); i += 2; continue
            }
            // Sanskrit: "jn"/"jñ" before a vowel is ज्ञ (jnānam).
            if (style == TranslitStyle.SANSKRIT && s.startsWith("jn", i) && s.getOrNull(i + 2)?.let { it in "aāiīuūeoṛ" } == true) {
                out += cons("ज", "j").withSrc(s.substring(i, i + 2)); out += cons("ञ", "ñ"); i += 2; continue
            }
            val hit = longestMatch(s, i, iast)
            if (hit != null) {
                val key = s.substring(i, i + hit.first)
                hit.second.forEachIndexed { k, u -> out += u.withSrc(if (k == 0) key else "") }
                i += hit.first
            } else {
                out += Unit.Lit(s[i].toString(), s[i].toString()); i++
            }
        }
        return out
    }

    private fun longestMatch(s: String, at: Int, iast: Boolean): Pair<Int, List<Unit>>? {
        val maxLen = minOf(4, s.length - at)
        for (len in maxLen downTo 1) {
            val key = s.substring(at, at + len)
            val special = specialUnits(key, iast)
            if (special != null) return len to special
            val u = TABLE[key]
            if (u != null) return len to listOf(u)
        }
        return null
    }

    private fun specialUnits(key: String, iast: Boolean): List<Unit>? = when {
        key == "ch" && iast -> listOf(cons("छ", "chh"))                    // IAST: ch is aspirated c
        key == "ei" && style == TranslitStyle.HINDI -> listOf(Unit.Vow(VowelId.E))              // mein, dein, lein
        key == "cch" -> listOf(cons("च", "c"), cons("छ", "chh"))               // gacchati, accha: always च्छ
        key == "ksh" -> listOf(cons("क", "k"), cons("ष", "ṣ"))
        key == "x" -> listOf(cons("क", "k"), cons("ष", "ṣ"))
        else -> null
    }

    private fun cons(d: String, r: String) = Unit.Cons(d, r)

    /**
     * ASCII Sanskrit has no letter for ṛ: people write "krtam", "prthvi", "amrta". An "r" squeezed between two
     * consonants cannot be a consonant (no Sanskrit syllable is built that way), so it is the vowel ṛ (Sanskrit style only).
     * In both styles the common spelling "ri" is ṛ when a consonant stands on each side (kripa, krishna, prakriti, drishti)
     * unless it is one of the prefixes tri- / pri- / shri- or is followed by "y" (kriya, priya): those are r + i.
     * Words containing any IAST letter (ā ṭ ś ṃ ḥ …) are never reinterpreted: their writer marks ṛ explicitly.
     */
    private fun applyVocalicR(units: List<Unit>, iast: Boolean): List<Unit> {
        if (iast) return units          // anyone typing IAST marks (ṃ ḥ ā …) writes ṛ explicitly, so a plain r is a consonant
        val sanskrit = style == TranslitStyle.SANSKRIT
        val out = ArrayList<Unit>(units.size + 1)
        var idx = 0
        while (idx < units.size) {
            val u = units[idx]
            val prev = units.getOrNull(idx - 1); val next = units.getOrNull(idx + 1); val after = units.getOrNull(idx + 2)
            when {
                sanskrit && u is Unit.Cons && u.roman == "r" && prev is Unit.Cons && next is Unit.Cons && prev.roman != "r" && next.roman != "y" -> { out += Unit.Vow(VowelId.RI, u.src); idx++ }
                // "ri" between a consonant and another consonant is ṛ (kṛṣṇa, prakṛti, dṛṣṭi, sṛṣṭi) — except the prefixes
                // tri-/pri-/śri- and "-riy-" (kriyā, priya), which really are r + i.
                u is Unit.Cons && u.roman == "r" && prev is Unit.Cons && next is Unit.Vow && next.id == VowelId.I &&
                    after is Unit.Cons && after.roman != "y" && prev.roman !in NO_VOCALIC_BEFORE_RI -> { out += Unit.Vow(VowelId.RI, u.src + next.src); idx += 2 }
                else -> { out += u; idx++ }
            }
        }
        return out
    }

    /**
     * Sanskrit-origin words write ष (not श) before a dental ट-class stop it turns retroflex: drishti → दृष्टि, ashtami →
     * अष्टमी, vishnu → विष्णु, krishna → कृष्ण, rashtra → राष्ट्र. Only a plain "sh" is refined; an explicit ś or ṣ is
     * trusted as typed. "prashna" (प्रश्न) is the one common exception.
     */
    private fun applyRetroflexHarmony(units: List<Unit>): List<Unit> {
        if (units.size < 2) return units
        val out = ArrayList(units)
        for (i in 0 until out.size - 1) {
            val u = out[i] as? Unit.Cons ?: continue
            if (!u.loose || u.deva != "श") continue
            val next = out[i + 1] as? Unit.Cons ?: continue
            val retroflex = when (next.roman) {
                "t" -> cons("ट", "ṭ")
                "th" -> cons("ठ", "ṭh")
                "n" -> if (isPrashna(out, i)) null else cons("ण", "ṇ")
                else -> null
            } ?: continue
            out[i] = cons("ष", "ṣ").withSrc(u.src); out[i + 1] = retroflex.withSrc(next.src)
        }
        return out
    }

    private fun isPrashna(u: List<Unit>, shIndex: Int): Boolean =
        shIndex == 3 && (u[2] as? Unit.Vow)?.id == VowelId.A && (u[1] as? Unit.Cons)?.roman == "r" && (u[0] as? Unit.Cons)?.roman == "p"

    // ---- Hinglish heuristics ---------------------------------------------------------------------------------------

    private fun applyHindiHeuristics(input: List<Unit>): List<Unit> {
        var u = input
        if (u.size < 2) return u
        val last = u.last()
        val beforeLast = u[u.size - 2]
        // 1. nasal endings: -ain/-ein → ैं/ें, -oon → ूँ, -on after a consonant → ों
        if (last is Unit.Cons && last.roman == "n" && beforeLast is Unit.Vow) {
            val prior = u.getOrNull(u.size - 3)
            val mark = when {
                beforeLast.id == VowelId.AI || beforeLast.id == VowelId.E -> Unit.Mark(Dev.ANUSVARA)
                beforeLast.id == VowelId.UU -> Unit.Mark(Dev.CANDRABINDU)
                beforeLast.id == VowelId.O && prior is Unit.Cons && u.size >= 4 -> Unit.Mark(Dev.ANUSVARA)
                else -> null
            }
            if (mark != null) return u.dropLast(1) + mark.withSrc(last.src)
        }
        // 2. verb endings -na/-ne/-ta/-te after a consonant cluster:  V C1 C2 V  →  V C1 a C2 V
        if (u.size >= 4 && last is Unit.Vow && (last.id == VowelId.A || last.id == VowelId.E)) {
            val c2 = u[u.size - 2]; val c1 = u[u.size - 3]; val v0 = u[u.size - 4]
            if (c2 is Unit.Cons && c1 is Unit.Cons && v0 is Unit.Vow && c2.roman in VERB_C2 && c1.roman in VERB_C1 && !(c1.roman == "s" && c2.roman == "t")) {
                u = u.subList(0, u.size - 2) + Unit.Vow(VowelId.A) + c2 + last
            }
        }
        // 2b. a final "y" after a consonant is the English-style -ī: mummy → मम्मी, daddy → डैडी, baby → बेबी
        if (u.size >= 3 && last is Unit.Cons && last.roman == "y" && beforeLast is Unit.Cons) u = u.dropLast(1) + Unit.Vow(VowelId.II, last.src)
        // 3. a final single "a" after ONE consonant is long (mera, kya, tha, apna). After a conjunct it is the short
        //    final a of a Sanskrit-origin noun that Hindi drops (ratna → रत्न, mantra → मन्त्र, prashna → प्रश्न).
        val l2 = u.last()
        if (l2 is Unit.Vow && l2.id == VowelId.A && u.size >= 2 && u[u.size - 2] is Unit.Cons &&
            (u.size == 2 || u[u.size - 3] is Unit.Vow || isGeminateTail(u))) {
            u = u.dropLast(1) + Unit.Vow(VowelId.AA, l2.src)
        }
        return u
    }

    /** accha, bachcha, kitta: a doubled consonant is one sound, so the final "a" still counts as after a single consonant. */
    private fun isGeminateTail(u: List<Unit>): Boolean {
        val c2 = u.getOrNull(u.size - 2) as? Unit.Cons ?: return false
        val c1 = u.getOrNull(u.size - 3) as? Unit.Cons ?: return false
        val before = u.getOrNull(u.size - 4)
        return before is Unit.Vow && (c1.deva == c2.deva || (c1.roman == "c" && c2.roman == "chh") || (c1.roman == c2.roman.removeSuffix("h")))
    }

    // ---- nasal / anusvara rules -----------------------------------------------------------------------

    /**
     * Sanskrit and Hindi both write a nasal before a consonant as anusvara in everyday text
     * (संस्कृत, हंस, मंदिर). Strict IAST input never has this applied: there "n" is always न.
     */
    private fun applyNasalRules(units: List<Unit>, iast: Boolean): List<Unit> {
        if (iast) return units
        val out = ArrayList<Unit>(units.size)
        for ((idx, u) in units.withIndex()) {
            val prev = units.getOrNull(idx - 1)
            val next = units.getOrNull(idx + 1)
            // Only a nasal that is not the tail of a conjunct (prev is not a consonant) and heads one.
            if (u is Unit.Cons && next is Unit.Cons && prev !is Unit.Cons) {
                val table = when (style) {
                    TranslitStyle.HINDI -> if (u.roman == "n") N_BEFORE_HINDI else if (u.roman == "m") M_BEFORE_HINDI else null
                    TranslitStyle.SANSKRIT -> if (u.roman == "n" || u.roman == "m") BEFORE_SANSKRIT else null
                }
                if (table != null && next.roman in table) { out += Unit.Mark(Dev.ANUSVARA, u.src); continue }
            }
            out += u
        }
        return out
    }

    // ---- assembly -------------------------------------------------------------------------------------

    /**
     * Assembles the units into Devanagari, grouped into written syllables: a syllable is a run of consonants joined by virama,
     * then at most one vowel, then any marks (ं ः ँ). A literal is a syllable of its own.
     */
    private fun build(units: List<Unit>, iast: Boolean): List<Mapping> {
        val out = ArrayList<Mapping>()
        val sb = StringBuilder()                 // Devanagari of the current syllable
        val rb = StringBuilder()                 // typed letters of the current syllable
        fun flush() { if (sb.isNotEmpty() || rb.isNotEmpty()) out += Mapping(rb.toString(), sb.toString()); sb.setLength(0); rb.setLength(0) }
        var bare = false          // last written thing is a consonant that has no vowel sign yet
        var afterVowel = false    // last written thing is a vowel (independent, matra, or inherent a)
        val finalVirama = style == TranslitStyle.SANSKRIT

        for ((idx, u) in units.withIndex()) {
            when (u) {
                is Unit.Cons -> {
                    if (u.deva == "ह" && finalVirama && afterVowel && idx == units.lastIndex && !iast) {
                        sb.append(Dev.VISARGA); rb.append(u.src); bare = false; afterVowel = false  // "dharmah" → धर्मः
                    } else {
                        if (bare) sb.append(Dev.VIRAMA) else flush()
                        sb.append(u.deva); rb.append(u.src); bare = true; afterVowel = false
                    }
                }
                is Unit.Vow -> {
                    if (bare) sb.append(u.id.matra) else { flush(); sb.append(u.id.independent) }
                    rb.append(u.src)
                    bare = false; afterVowel = true
                }
                is Unit.Mark -> {
                    sb.append(u.ch); rb.append(u.src); bare = false; afterVowel = u.ch == Dev.ANUSVARA
                }
                is Unit.Lit -> {
                    if (bare && finalVirama) sb.append(Dev.VIRAMA)
                    flush()
                    bare = false; afterVowel = false
                    sb.append(u.text); rb.append(u.src); flush()
                }
            }
        }
        if (bare && finalVirama) sb.append(Dev.VIRAMA)
        flush()
        return out
    }

    companion object {
        private const val IAST_LETTERS = "āīūṛṝḷḹṅñṭḍṇśṣṃṁḥēōḻ"
        private const val STRICT_IAST_LETTERS = "āīūṛṝḷḹṅñṭḍṇśṣēōḻ"

        private val N_BEFORE_HINDI = setOf(
            "k", "kh", "g", "gh", "c", "chh", "j", "jh", "ṭ", "ṭh", "ḍ", "ḍh",
            "t", "th", "d", "dh", "p", "ph", "b", "bh", "s", "ś", "ṣ",
        )
        // first consonant of a verb-ending cluster that is *not* a conjunct (karna, lagta, dekhna, usne, bolte, sakta)
        private val VERB_C1 = setOf("r", "l", "g", "gh", "h", "kh", "m", "b", "bh", "n", "c", "chh", "jh", "dh", "k", "p", "s", "ṭ", "ḍ")
        private val VERB_C2 = setOf("n", "t", "k")
        private val NO_VOCALIC_BEFORE_RI = setOf("t", "p", "ś")
        private val M_BEFORE_HINDI = setOf("p", "ph", "b", "bh", "s")
        private val BEFORE_SANSKRIT = setOf("s", "ś", "ṣ", "h")

        private fun c(d: String, r: String) = Unit.Cons(d, r)
        private fun v(id: VowelId) = Unit.Vow(id)

        private val TABLE: Map<String, Unit> = buildMap {
            // vowels (IAST, everyday, ITRANS)
            put("a", v(VowelId.A)); put("aa", v(VowelId.AA)); put("ā", v(VowelId.AA)); put("A", v(VowelId.AA))
            put("i", v(VowelId.I)); put("ii", v(VowelId.II)); put("ee", v(VowelId.II)); put("ī", v(VowelId.II)); put("I", v(VowelId.II))
            put("u", v(VowelId.U)); put("uu", v(VowelId.UU)); put("oo", v(VowelId.UU)); put("ū", v(VowelId.UU)); put("U", v(VowelId.UU))
            put("ṛ", v(VowelId.RI)); put("R^i", v(VowelId.RI)); put("RRi", v(VowelId.RI))
            put("ṝ", v(VowelId.RII)); put("R^I", v(VowelId.RII)); put("RRI", v(VowelId.RII))
            put("ḷ", v(VowelId.LI)); put("LLi", v(VowelId.LI)); put("ḹ", v(VowelId.LII)); put("LLI", v(VowelId.LII))
            put("e", v(VowelId.E)); put("ē", v(VowelId.E)); put("ai", v(VowelId.AI))
            put("o", v(VowelId.O)); put("ō", v(VowelId.O)); put("au", v(VowelId.AU))
            // velars … labials
            put("k", c("क", "k")); put("kh", c("ख", "kh")); put("g", c("ग", "g")); put("gh", c("घ", "gh")); put("ṅ", c("ङ", "ṅ")); put("N^", c("ङ", "ṅ"))
            put("c", c("च", "c")); put("chh", c("छ", "chh")); put("ch", c("च", "c")); put("j", c("ज", "j")); put("jh", c("झ", "jh"))
            put("ñ", c("ञ", "ñ")); put("~n", c("ञ", "ñ")); put("JN", c("ञ", "ñ"))
            put("ṭ", c("ट", "ṭ")); put("ṭh", c("ठ", "ṭh")); put("ḍ", c("ड", "ḍ")); put("ḍh", c("ढ", "ḍh")); put("ṇ", c("ण", "ṇ"))
            put("T", c("ट", "ṭ")); put("Th", c("ठ", "ṭh")); put("D", c("ड", "ḍ")); put("Dh", c("ढ", "ḍh")); put("N", c("ण", "ṇ"))
            put(".D", c("ड़", "ṛ")); put(".Dh", c("ढ़", "ṛh"))
            put("t", c("त", "t")); put("th", c("थ", "th")); put("d", c("द", "d")); put("dh", c("ध", "dh")); put("n", c("न", "n"))
            put("p", c("प", "p")); put("ph", c("फ", "ph")); put("b", c("ब", "b")); put("bh", c("भ", "bh")); put("m", c("म", "m"))
            // semivowels, sibilants, h
            put("y", c("य", "y")); put("r", c("र", "r")); put("l", c("ल", "l")); put("v", c("व", "v")); put("w", c("व", "v"))
            put("ś", c("श", "ś")); put("sh", Unit.Cons("श", "ś", loose = true)); put("ṣ", c("ष", "ṣ")); put("Sh", c("ष", "ṣ")); put("shh", c("ष", "ṣ")); put("S", c("ष", "ṣ"))
            put("s", c("स", "s")); put("h", c("ह", "h")); put("ḻ", c("ळ", "ḻ")); put("L", c("ळ", "ḻ"))
            // nukta letters (Hindi loan words)
            put("q", c("क़", "q")); put("z", c("ज़", "z")); put("f", c("फ़", "f"))
            // marks
            put("ṃ", Unit.Mark(Dev.ANUSVARA)); put("ṁ", Unit.Mark(Dev.ANUSVARA)); put("M", Unit.Mark(Dev.ANUSVARA)); put(".m", Unit.Mark(Dev.ANUSVARA)); put(".n", Unit.Mark(Dev.ANUSVARA))
            put("m̐", Unit.Mark(Dev.CANDRABINDU)); put(".N", Unit.Mark(Dev.CANDRABINDU))
            put("ḥ", Unit.Mark(Dev.VISARGA)); put("H", Unit.Mark(Dev.VISARGA))
            put("'", Unit.Mark(Dev.AVAGRAHA)); put("’", Unit.Mark(Dev.AVAGRAHA)); put("ʼ", Unit.Mark(Dev.AVAGRAHA))
            put("&", Unit.Lit("&"))
        }
    }
}
