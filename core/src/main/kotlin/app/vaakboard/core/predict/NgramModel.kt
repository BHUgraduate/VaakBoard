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
                uni.merge(toks[i], 1, Int::plus); total++
                bi.getOrPut(toks[i - 1]) { HashMap() }.merge(toks[i], 1, Int::plus)
                if (i >= 2) tri.getOrPut(toks[i - 2] + " " + toks[i - 1]) { HashMap() }.merge(toks[i], 1, Int::plus)
            }
        }
    }

    /** Scores in 0..1: trigram evidence is exact (≤1), bigram is discounted 0.4, unigram 0.16. */
    fun next(prev: List<String>, prefix: String = "", limit: Int = 10): List<Pair<String, Double>> {
        val p1 = prev.lastOrNull() ?: BOS
        val p2 = prev.getOrNull(prev.size - 2) ?: (if (prev.size == 1) BOS else null)
        val scores = HashMap<String, Double>()
        fun feed(map: Map<String, Int>?, discount: Double) {
            if (map == null) return
            val sum = map.values.sum().toDouble()
            for ((w, c) in map) if (w.startsWith(prefix)) scores.merge(w, discount * c / sum, ::maxOf)
        }
        if (p2 != null) feed(tri["$p2 $p1"], 1.0)
        feed(bi[p1], 0.4)
        if (prefix.isNotEmpty() || prev.isEmpty()) {
            for ((w, c) in uni) if (w.startsWith(prefix) && w != prefix) scores.merge(w, 0.16 * c / total * 20, ::maxOf)
        }
        return scores.entries.filter { it.key != prefix }.sortedByDescending { it.value }.take(limit).map { it.key to it.value.coerceAtMost(1.0) }
    }

    fun count(word: String) = uni[UnicodeText.normalize(word)] ?: 0

    companion object {
        const val BOS = "<s>"
        fun fromResource(path: String, loader: ClassLoader = NgramModel::class.java.classLoader): NgramModel =
            NgramModel(loader.getResourceAsStream(path)?.use { String(it.readBytes(), Charsets.UTF_8) } ?: "")
    }
}
