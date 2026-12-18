package app.vaakboard.core.predict

import app.vaakboard.core.lexicon.LexEntry
import app.vaakboard.core.lexicon.Lexicon
import app.vaakboard.core.lexicon.Lexicons
import app.vaakboard.core.personal.UserDictionary
import app.vaakboard.core.unicode.Dev
import app.vaakboard.core.unicode.UnicodeText

enum class PredictLang { HINDI, SANSKRIT }

/**
 * @property previousWords  completed Devanagari words of the current sentence, oldest first.
 * @property prefix         the Devanagari word being typed (empty → next-word prediction).
 */
data class PredictionContext(
    val previousWords: List<String>,
    val prefix: String,
    val language: PredictLang,
)

data class Hit(val word: String, val score: Double, val source: String)
data class Suggestion(val text: String, val score: Double, val sources: Set<String>)

/** A pluggable provider of candidate words. New models (neural, remote-optional, domain) implement this. */
interface CandidateSource {
    val id: String
    fun suggest(ctx: PredictionContext, limit: Int): List<Hit>
}

/** Combines sources with per-source weights and a small agreement bonus. Weights are data, not code. */
class Ranker(private val weights: Map<String, Double>) {
    fun rank(hits: List<Hit>, limit: Int): List<Suggestion> {
        val acc = LinkedHashMap<String, Pair<Double, MutableSet<String>>>()
        for (h in hits) {
            val w = weights[h.source] ?: 0.5
            val e = acc.getOrPut(h.word) { 0.0 to mutableSetOf() }
            acc[h.word] = (e.first + w * h.score) to e.second.also { it += h.source }
        }
        return acc.map { (word, v) ->
            val agree = 1.0 + 0.08 * (v.second.size - 1)
            Suggestion(word, v.first * agree, v.second)
        }.sortedByDescending { it.score }.take(limit)
    }

    companion object {
        val DEFAULT = Ranker(mapOf("user" to 1.4, "phrase" to 1.3, "ngram" to 1.0, "grammar" to 0.7, "lexicon" to 0.5, "compound" to 0.3))
    }
}

class PredictionEngine(
    private val sourceProvider: Lazy<List<CandidateSource>>,
    private val ranker: Ranker = Ranker.DEFAULT,
    private val englishProvider: Lazy<Lexicon?> = lazyOf(null),
    /** Whether the data the sources index is loaded; see [nonBlocking]. */
    private val dataReady: () -> Boolean = { true },
) {
    constructor(sources: List<CandidateSource>, ranker: Ranker = Ranker.DEFAULT, english: Lexicon? = null) :
        this(lazyOf(sources), ranker, lazyOf(english))

    private val sources by sourceProvider
    private val english by englishProvider

    /**
     * On the keyboard's main thread: while the models or dictionaries are still loading in the background, predict nothing
     * rather than wait (or build lasting indexes from a half-loaded dictionary). Suggestions appear as soon as loading ends.
     */
    @kotlin.concurrent.Volatile var nonBlocking: Boolean = false

    private val usable: Boolean get() = !nonBlocking || (sourceProvider.isInitialized() && englishProvider.isInitialized() && dataReady())

    /** Builds the models now (reads the corpora). Call from a background thread at start-up. */
    fun preload() { sources; english }

    fun englishCompletions(prefix: String, limit: Int): List<String> =
        if (!usable) emptyList() else english?.completions(prefix.lowercase(), limit)?.map { e ->
            if (prefix.firstOrNull()?.isUpperCase() == true) e.word.replaceFirstChar { it.uppercase() } else e.word
        } ?: emptyList()

    /** Never throws: a failing source is skipped so a bug in one model cannot take typing down. */
    fun predict(ctx: PredictionContext, limit: Int = 5): List<Suggestion> {
        if (!usable) return emptyList()
        val hits = ArrayList<Hit>()
        for (s in sources) try { hits += s.suggest(ctx, limit * 3) } catch (_: Exception) { }
        return ranker.rank(hits.filter { it.word.isNotEmpty() && it.word != ctx.prefix }, limit)
    }

    companion object {
        fun bundled(user: UserDictionary? = null, lexicons: Lexicons = Lexicons.bundled): PredictionEngine {
            val sources = lazy {
                val hi = NgramModel.fromResources("corpus/hindi.txt", "corpus/hindi_common.txt")
                val sa = NgramModel.fromResources("corpus/sanskrit.txt", "corpus/sanskrit_basic.txt")
                val list = mutableListOf<CandidateSource>(
                    NgramSource(hi, sa), PhraseSource(), GrammarSource(lexicons), LexiconSource(lexicons), CompoundSource(lexicons),
                )
                if (user != null) list.add(0, UserSource(user))
                list.toList()
            }
            // the English provider must not capture the placeholder a non-blocking read returns: wait for the real group
            return PredictionEngine(sources, Ranker.DEFAULT, lazy { lexicons.preloadJobs()[3](); lexicons.english }, dataReady = { lexicons.ready })
        }
    }
}

class NgramSource(private val hindi: NgramModel, private val sanskrit: NgramModel) : CandidateSource {
    override val id = "ngram"
    override fun suggest(ctx: PredictionContext, limit: Int): List<Hit> {
        val primary = if (ctx.language == PredictLang.SANSKRIT) sanskrit else hindi
        return primary.next(ctx.previousWords, ctx.prefix, limit).map { Hit(it.first, it.second, id) }
    }
}

/** Known multi-word units — verses, idioms, mantras — completed word by word as the user types them. */
class PhraseSource(private val phrases: List<List<String>> = defaultPhrases()) : CandidateSource {
    override val id = "phrase"
    override fun suggest(ctx: PredictionContext, limit: Int): List<Hit> {
        if (ctx.previousWords.isEmpty()) return emptyList()
        val out = HashMap<String, Double>()
        for (ph in phrases) for (i in 1 until ph.size) {
            // how many of the already typed words match the phrase just before position i
            var k = 0
            while (k < ctx.previousWords.size && k < i && ph[i - 1 - k] == ctx.previousWords[ctx.previousWords.size - 1 - k]) k++
            // One matching word is only a trigger if it is distinctive (long); short common words need two.
            val last = ctx.previousWords.last()
            val enough = k >= 2 || ph.size <= 3 || last.length >= 8
            if (k > 0 && enough && ph[i].startsWith(ctx.prefix)) out[ph[i]] = maxOf(out[ph[i]] ?: 0.0, minOf(1.0, 0.45 + 0.2 * k))
        }
        return out.map { Hit(it.key, it.value, id) }.sortedByDescending { it.score }.take(limit)
    }

    companion object {
        fun defaultPhrases(): List<List<String>> {
            val text = app.vaakboard.core.unicode.Resources.readText("corpus/phrases.txt")
            return text.lines().map { WordSplitter.words(it) }.filter { it.size >= 2 }
        }
    }
}

/**
 * Case/verb-aware continuation: ranks lexicon words by how plausible their grammatical class is after the previous word.
 * Candidates come from indexes (a prefix range, or the most frequent words of each class), never from a scan of the whole
 * lexicon, so the cost does not grow with the dictionary.
 */
class GrammarSource(private val lexicons: Lexicons) : CandidateSource {
    override val id = "grammar"
    private val lex get() = lexicons.sanskrit
    private val classCache = HashMap<LexEntry, Map<GClass, Double>>()

    private fun classesOf(e: LexEntry): Map<GClass, Double> =
        classCache.getOrPut(e) { Morphology.fromTags(e.tags).ifEmpty { Morphology.classify(e.word) } }

    private val verbs: List<LexEntry> by lazy { lex.entries().filter { GClass.VERB in classesOf(it) }.sortedByDescending { it.freq } }

    /** The most frequent words of each class — the candidates when there is no prefix to narrow by. */
    private val topByClass: Map<GClass, List<LexEntry>> by lazy {
        val m = HashMap<GClass, MutableList<LexEntry>>()
        for (e in lex.entries().sortedByDescending { it.freq }) for (c in classesOf(e).keys) {
            val l = m.getOrPut(c) { ArrayList() }
            if (l.size < PER_CLASS) l += e
        }
        m
    }

    override fun suggest(ctx: PredictionContext, limit: Int): List<Hit> {
        if (ctx.language != PredictLang.SANSKRIT) return emptyList()
        val prev = ctx.previousWords.lastOrNull()
        val dist = Morphology.nextClass(prev?.let { Morphology.classify(it, lexicons.sanskrit) })
        val person = prev?.let { personEndings(it) }
        val pool: Collection<LexEntry> =
            if (ctx.prefix.isNotEmpty()) lex.completions(ctx.prefix, PREFIX_POOL)
            else dist.entries.filter { it.value >= 0.05 }.flatMapTo(LinkedHashSet<LexEntry>()) { topByClass[it.key].orEmpty() }.also { pool ->
                // agreement needs the verbs with the right ending even when they are rare
                if (person != null) verbs.filter { v -> person.any { v.word.endsWith(it) } }.take(PER_CLASS).forEach { pool += it }
            }
        val out = ArrayList<Hit>()
        for (e in pool) {
            if (e.word == prev || !e.word.startsWith(ctx.prefix)) continue
            var p = 0.0
            for ((c, w) in classesOf(e)) p += w * (dist[c] ?: 0.0)
            if ("cmp" in e.tags) p *= 0.3
            if (person != null && GClass.VERB in classesOf(e)) p *= if (person.any { e.word.endsWith(it) }) 1.8 else 0.55   // subject–verb agreement
            if (p > 0) out += Hit(e.word, (p * (0.35 + 0.65 * lex.weight(e))).coerceAtMost(1.0), id)
        }
        return out.sortedByDescending { it.score }.take(limit)
    }

    /** Verb endings that agree with a pronoun subject (present tense): अहम् → -मि, त्वम् → -सि, सः → -ति, ते → -न्ति … */
    private fun personEndings(prev: String): List<String>? = when (prev) {
        "अहम्", "अहं" -> listOf("मि")
        "वयम्" -> listOf("मः", "मसि")
        "त्वम्" -> listOf("सि")
        "यूयम्" -> listOf("थ")
        "सः", "सा", "एषः", "एषा", "कः", "का", "यः", "या", "भवान्" -> listOf("ति", "ते", "स्ति")
        "ते", "ताः", "एते", "एताः", "के", "काः", "ये", "याः" -> listOf("न्ति", "न्ते", "सन्ति")
        else -> null
    }

    private companion object { const val PER_CLASS = 40; const val PREFIX_POOL = 120 }
}

class LexiconSource(private val lexicons: Lexicons) : CandidateSource {
    override val id = "lexicon"
    override fun suggest(ctx: PredictionContext, limit: Int): List<Hit> {
        if (ctx.prefix.isEmpty()) return emptyList()
        val lex = if (ctx.language == PredictLang.SANSKRIT) listOf(lexicons.sanskrit, lexicons.hindi, lexicons.names) else listOf(lexicons.hindi, lexicons.sanskrit, lexicons.names)
        return lex.flatMapIndexed { i, l -> l.completions(ctx.prefix, limit).map { Hit(it.word, l.weight(it) * (1.0 - 0.15 * i), id) } }
    }
}

/**
 * Compound-word help for Sanskrit: when the typed prefix is itself a known word or stem, offer it joined
 * with common compound members (धर्म → धर्मशास्त्र, धर्मक्षेत्र). Joining is plain concatenation — correct for
 * prefixes ending in an inherent-a stem; full sandhi is a roadmap item, so no sandhi is applied or claimed.
 */
class CompoundSource(private val lexicons: Lexicons) : CandidateSource {
    override val id = "compound"
    override fun suggest(ctx: PredictionContext, limit: Int): List<Hit> {
        if (ctx.language != PredictLang.SANSKRIT || ctx.prefix.length < 2) return emptyList()
        val stem = ctx.prefix
        val last = stem.last()
        if (last == Dev.VIRAMA || Dev.isMatra(last) && last != 'ा' || last == Dev.VISARGA || last == Dev.ANUSVARA) return emptyList()
        if (stem !in lexicons.sanskrit && stem !in lexicons.hindi) return emptyList()
        return lexicons.sanskrit.withTag("cmp", 12).filter { it.word != stem }
            .map { Hit(stem + it.word, 0.4 * lexicons.sanskrit.weight(it), id) }.take(limit)
    }
}

class UserSource(private val user: UserDictionary) : CandidateSource {
    override val id = "user"
    override fun suggest(ctx: PredictionContext, limit: Int): List<Hit> {
        val out = ArrayList<Hit>()
        ctx.previousWords.lastOrNull()?.let { prev ->
            val m = user.nextWords(prev); val sum = m.values.sum().coerceAtLeast(1)
            for ((w, c) in m) if (w.startsWith(ctx.prefix)) out += Hit(w, minOf(1.0, 0.4 + c.toDouble() / sum), id)
        }
        if (ctx.prefix.isNotEmpty()) {
            val lex = user.asLexicon()
            for (e in lex.completions(ctx.prefix, limit)) out += Hit(e.word, 0.5 * lex.weight(e) + 0.3, id)
        }
        return out
    }
}

/** Extracts the sentence-so-far context from the text before the cursor. */
object ContextExtractor {
    data class Extracted(val previousWords: List<String>, val prefix: String)

    fun fromTextBefore(before: String, maxWords: Int = 3): Extracted {
        val text = UnicodeText.normalize(before)
        val sentenceStart = text.indexOfLast { it == Dev.DANDA || it == Dev.DOUBLE_DANDA || it == '.' || it == '?' || it == '!' || it == '\n' } + 1
        val tail = text.substring(sentenceStart)
        val endsWithSpace = tail.isEmpty() || tail.last().isWhitespace()
        val words = tail.split(Regex("[\\s,;:()\"“”]+")).filter { it.isNotEmpty() }
        val prefix = if (endsWithSpace) "" else words.lastOrNull().orEmpty()
        val done = if (endsWithSpace) words else words.dropLast(1)
        return Extracted(done.takeLast(maxWords), prefix)
    }
}
