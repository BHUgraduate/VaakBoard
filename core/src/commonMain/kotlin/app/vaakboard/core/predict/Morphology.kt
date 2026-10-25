package app.vaakboard.core.predict

import app.vaakboard.core.lexicon.Lexicon
import app.vaakboard.core.unicode.Dev

/** Coarse grammatical class of a Sanskrit word form. A heuristic, not a full analyser. */
enum class GClass { NOM, ACC, INS, DAT, ABL, GEN, LOC, VOC, VERB, ADV, IND, PRON, ADJ, CMP, OTHER }

/**
 * Cheap, dictionary-independent guess of a word's case/verb class from its ending, used only to rank
 * continuations ("a nominative is usually followed by an object or a verb"). Where the lexicon carries an
 * explicit tag, that wins. The endings are the ordinary textbook paradigms (nominative -ः, accusative -म्, instrumental
 * -ेन, genitive -स्य, third-person verbs -ति/-न्ति …). Note: ashtadhyayi.com — the suggested Aṣṭādhyāyī reference — was
 * not reachable from the build sandbox, so none of its content was consulted or used; a rule-based vibhakti/sandhi
 * engine derived from the Aṣṭādhyāyī is a roadmap item (docs/ROADMAP.md).
 *
 * Known limits: ambiguity is real (nom.pl and acc.pl share forms; -े is loc.sg and nom.du…). We return a
 * distribution, not a verdict, and the ranker treats it as one weak signal among several.
 */
object Morphology {
    private val tagMap = mapOf(
        "nom" to GClass.NOM, "acc" to GClass.ACC, "ins" to GClass.INS, "dat" to GClass.DAT, "abl" to GClass.ABL,
        "gen" to GClass.GEN, "loc" to GClass.LOC, "voc" to GClass.VOC, "verb" to GClass.VERB, "adv" to GClass.ADV,
        "ind" to GClass.IND, "pron" to GClass.PRON, "adj" to GClass.ADJ, "cmp" to GClass.CMP,
    )

    fun fromTags(tags: Set<String>): Map<GClass, Double> {
        val cs = tags.mapNotNull { tagMap[it] }
        return if (cs.isEmpty()) emptyMap() else cs.associateWith { 1.0 / cs.size }
    }

    fun classify(word: String, lexicon: Lexicon? = null): Map<GClass, Double> {
        lexicon?.get(word)?.let { e -> fromTags(e.tags).takeIf { it.isNotEmpty() }?.let { return it } }
        val w = word.trimEnd(Dev.ZWNJ, Dev.ZWJ)
        return when {
            w.isEmpty() -> mapOf(GClass.OTHER to 1.0)
            w.endsWith("न्ति") || w.endsWith("ति") || w.endsWith("ते") || w.endsWith("मि") || w.endsWith("सि") ||
                w.endsWith("ामः") && w.length >= 6 || w.endsWith("न्तु") || w.endsWith("तु") -> mapOf(GClass.VERB to 0.8, GClass.NOM to 0.1, GClass.OTHER to 0.1)
            w.endsWith("स्य") || w.endsWith("स्याः") || w.endsWith("ानाम्") -> mapOf(GClass.GEN to 0.8, GClass.OTHER to 0.2)
            w.endsWith("ेन") || w.endsWith("ेण") || w.endsWith("या") && w.length > 3 -> mapOf(GClass.INS to 0.8, GClass.NOM to 0.1, GClass.OTHER to 0.1)
            w.endsWith("ाय") || w.endsWith("वे") -> mapOf(GClass.DAT to 0.8, GClass.OTHER to 0.2)
            w.endsWith("ात्") || w.endsWith("ाद्") -> mapOf(GClass.ABL to 0.8, GClass.OTHER to 0.2)
            w.endsWith("म्") || w.endsWith("ं") -> mapOf(GClass.ACC to 0.7, GClass.NOM to 0.2, GClass.OTHER to 0.1)
            w.endsWith("ः") -> mapOf(GClass.NOM to 0.65, GClass.GEN to 0.1, GClass.ABL to 0.1, GClass.VERB to 0.05, GClass.OTHER to 0.1)
            w.endsWith("े") || w.endsWith("ि") -> mapOf(GClass.LOC to 0.6, GClass.NOM to 0.2, GClass.OTHER to 0.2)
            w.endsWith("ा") || w.endsWith("ी") || w.endsWith("ू") -> mapOf(GClass.NOM to 0.55, GClass.INS to 0.15, GClass.OTHER to 0.3)
            w.endsWith("ु") || w.endsWith("र्") -> mapOf(GClass.NOM to 0.4, GClass.OTHER to 0.6)
            w.endsWith(Dev.VIRAMA) -> mapOf(GClass.NOM to 0.3, GClass.ADV to 0.2, GClass.OTHER to 0.5)
            else -> mapOf(GClass.CMP to 0.4, GClass.OTHER to 0.6)
        }
    }

    /** P(next class | previous class). Rows are rough Sanskrit word-order tendencies, tunable data not logic. */
    private val transitions: Map<GClass, Map<GClass, Double>> = mapOf(
        GClass.NOM to mapOf(GClass.ACC to .32, GClass.VERB to .25, GClass.ADV to .12, GClass.LOC to .10, GClass.INS to .08, GClass.ADJ to .05, GClass.IND to .08),
        GClass.PRON to mapOf(GClass.ACC to .25, GClass.VERB to .25, GClass.NOM to .15, GClass.ADV to .10, GClass.LOC to .10, GClass.IND to .15),
        GClass.ACC to mapOf(GClass.VERB to .45, GClass.ADV to .12, GClass.LOC to .10, GClass.INS to .10, GClass.NOM to .08, GClass.IND to .15),
        GClass.INS to mapOf(GClass.VERB to .30, GClass.ACC to .28, GClass.NOM to .17, GClass.LOC to .10, GClass.IND to .15),
        GClass.DAT to mapOf(GClass.VERB to .40, GClass.ACC to .20, GClass.NOM to .20, GClass.IND to .20),
        GClass.ABL to mapOf(GClass.VERB to .35, GClass.NOM to .25, GClass.ACC to .20, GClass.IND to .20),
        GClass.GEN to mapOf(GClass.NOM to .35, GClass.ACC to .28, GClass.LOC to .10, GClass.INS to .07, GClass.VERB to .10, GClass.IND to .10),
        GClass.LOC to mapOf(GClass.NOM to .28, GClass.ACC to .25, GClass.VERB to .25, GClass.INS to .07, GClass.IND to .15),
        GClass.VERB to mapOf(GClass.NOM to .25, GClass.IND to .25, GClass.ACC to .18, GClass.ADV to .12, GClass.LOC to .10, GClass.VERB to .10),
        GClass.ADV to mapOf(GClass.NOM to .28, GClass.ACC to .22, GClass.VERB to .25, GClass.PRON to .10, GClass.IND to .15),
        GClass.IND to mapOf(GClass.NOM to .28, GClass.ACC to .22, GClass.VERB to .22, GClass.PRON to .13, GClass.LOC to .05, GClass.IND to .10),
        GClass.ADJ to mapOf(GClass.NOM to .35, GClass.ACC to .30, GClass.LOC to .10, GClass.VERB to .10, GClass.IND to .15),
        GClass.VOC to mapOf(GClass.NOM to .25, GClass.PRON to .20, GClass.ACC to .20, GClass.VERB to .15, GClass.IND to .20),
        GClass.CMP to mapOf(GClass.NOM to .25, GClass.ACC to .25, GClass.LOC to .15, GClass.CMP to .15, GClass.VERB to .10, GClass.IND to .10),
        GClass.OTHER to mapOf(GClass.NOM to .25, GClass.ACC to .25, GClass.VERB to .2, GClass.IND to .15, GClass.LOC to .15),
    )
    val sentenceStart: Map<GClass, Double> = mapOf(
        GClass.NOM to .35, GClass.PRON to .25, GClass.IND to .12, GClass.LOC to .10, GClass.ADV to .10, GClass.ACC to .05, GClass.VOC to .03,
    )

    /** Distribution over the class of the next word, given the classes of the previous one. */
    fun nextClass(prev: Map<GClass, Double>?): Map<GClass, Double> {
        if (prev == null) return sentenceStart
        val out = HashMap<GClass, Double>()
        for ((pc, pw) in prev) for ((nc, nw) in transitions[pc] ?: transitions.getValue(GClass.OTHER)) out[nc] = (out[nc] ?: 0.0) + pw * nw
        return out
    }
}
