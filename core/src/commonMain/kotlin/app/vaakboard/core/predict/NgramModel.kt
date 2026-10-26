package app.vaakboard.core.predict

import app.vaakboard.core.unicode.UnicodeText

/** Splits running text into words, treating danda and sentence punctuation as boundaries. */
object WordSplitter {
    private val boundary = Regex("[\\s\\u0964\\u0965.,;:!?()\\[\\]\"“”‘’«»—–-]+")
    fun sentences(text: String): List<List<String>> =
        text.split(Regex("[\\u0964\\u0965.!?\\n]+")).map { s -> s.split(boundary).filter { it.isNotEmpty() }.map(UnicodeText::normalize) }
            .filter { it.isNotEmpty() }
    fun words(text: String): List<String> = text.split(boundary).filter { it.isNotEmpty() }.map(UnicodeText::normalize)
}

/**
 * Word trigram model with stupid-backoff scoring, built from a plain-text corpus (one sentence per line).
 * Small and exact on purpose: it is the "memory" for idioms, verses and set phrases; the grammar source
 * handles everything the corpus has never seen.
 */
class NgramModel(corpus: String) {
    private val uni = HashMap<String, Int>()
    private val bi = HashMap<String, HashMap<String, Int>>()
    private val tri = HashMap<String, HashMap<String, Int>>()
    private var total = 0
    val vocabulary: Set<String> get() = uni.keys

    init {
        for (sentence in WordSplitter.sentences(corpus)) {
            val toks = listOf(BOS) + sentence
            for (i in 1 until toks.size) {
                uni[toks[i]] = (uni[toks[i]] ?: 0) + 1; total++
                bi.getOrPut(toks[i - 1]) { HashMap() }.let { m -> m[toks[i]] = (m[toks[i]] ?: 0) + 1 }
                if (i >= 2) tri.getOrPut(toks[i - 2] + " " + toks[i - 1]) { HashMap() }.let { m -> m[toks[i]] = (m[toks[i]] ?: 0) + 1 }
            }
        }
    }

    /**
     * Interpolated trigram/bigram/unigram score in 0..1: 0.6·P(w|a,b) + 0.3·P(w|b) + 0.1·P(w). Interpolation (rather
     * than "first model that has evidence wins") lets a word seen after the previous word *and* in the longer
     * context outrank one seen only in the longer context.
     */
    fun next(prev: List<String>, prefix: String = "", limit: Int = 10): List<Pair<String, Double>> {
        val p1 = prev.lastOrNull() ?: BOS
        val p2 = prev.getOrNull(prev.size - 2) ?: (if (prev.size == 1) BOS else null)
        val triMap = p2?.let { tri["$it $p1"] }
        val biMap = bi[p1]
        val triSum = triMap?.values?.sum()?.toDouble() ?: 0.0
        val biSum = biMap?.values?.sum()?.toDouble() ?: 0.0
        // No evidence about what follows this word: say nothing rather than offering the corpus's most common words.
        if (prefix.isEmpty() && triSum == 0.0 && biSum == 0.0) return emptyList()
        val cands = HashSet<String>()
        triMap?.keys?.let(cands::addAll); biMap?.keys?.let(cands::addAll)
        if (prefix.isNotEmpty() || cands.isEmpty()) uni.keys.filterTo(cands) { it.startsWith(prefix) }
        val scores = HashMap<String, Double>()
        for (w in cands) {
            if (!w.startsWith(prefix) || w == prefix) continue
            val p3 = if (triSum > 0) (triMap!![w] ?: 0) / triSum else 0.0
            val p2s = if (biSum > 0) (biMap!![w] ?: 0) / biSum else 0.0
            val pu = (uni[w] ?: 0).toDouble() / total
            val weights = if (triSum > 0) Triple(0.6, 0.3, 0.1) else if (biSum > 0) Triple(0.0, 0.8, 0.2) else Triple(0.0, 0.0, 1.0)
            val s = weights.first * p3 + weights.second * p2s + weights.third * minOf(1.0, pu * 20)
            if (s > 0) scores[w] = s
        }
        return scores.entries.sortedByDescending { it.value }.take(limit).map { it.key to it.value.coerceAtMost(1.0) }
    }

    fun count(word: String) = uni[UnicodeText.normalize(word)] ?: 0

    companion object {
        const val BOS = "<s>"
        /** Several corpus files are one model: the first is the main text, the rest add everyday sentences. */
        fun fromResources(vararg paths: String): NgramModel =
            NgramModel(paths.joinToString("\n") { app.vaakboard.core.unicode.Resources.readText(it) })
        fun fromResource(path: String): NgramModel = fromResources(path)
    }
}
