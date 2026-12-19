package app.vaakboard.core.lexicon

import app.vaakboard.core.translit.RomanFold
import app.vaakboard.core.unicode.UnicodeText
import kotlin.math.ln

data class LexEntry(
    val word: String,
    val freq: Int,
    val tags: Set<String>,
    val fine: String,
    val coarse: String,
    /** Number of doubled consonants in the written form (उत्तर = 1, उतरा = 0). Spelling folds ignore doubling; ranking does not. */
    val gem: Int = 0,
)

data class LexMatch(val entry: LexEntry, val distance: Double)

/**
 * Immutable in-memory word list with three indexes:
 *  - by exact word                       (membership, protection from autocorrect)
 *  - by folded-Roman key + 1-deletion    (typo- and spelling-tolerant Latin → Devanagari lookup)
 *  - by sorted word                      (prefix completion in Devanagari)
 *
 * Designed so that a 100k-word dictionary loads in well under a second; the seed lists shipped in the
 * repository are small and meant to be replaced or extended (see docs/DICTIONARIES.md).
 */
class Lexicon(val name: String, entries: List<LexEntry>, indexRoman: Boolean = true) {
    val size: Int get() = all.size
    private val all: List<LexEntry> = entries
    private val byWord = HashMap<String, LexEntry>(entries.size * 2)
    private val deleteIndex = HashMap<String, MutableList<LexEntry>>(entries.size * 4)
    private val sortedWords: Array<String>
    val maxFreq: Int = (entries.maxOfOrNull { it.freq } ?: 1).coerceAtLeast(1)

    init {
        for (e in entries) {
            val prev = byWord[e.word]
            if (prev == null || prev.freq < e.freq) byWord[e.word] = e
            if (indexRoman) for (k in deleteVariants(e.coarse)) deleteIndex.getOrPut(k) { ArrayList(2) }.add(e)
        }
    }

    init { sortedWords = byWord.keys.sorted().toTypedArray() }

    operator fun contains(word: String) = byWord.containsKey(UnicodeText.normalize(word))
    fun get(word: String): LexEntry? = byWord[UnicodeText.normalize(word)]
    fun entries(): List<LexEntry> = all

    /** Normalised log-frequency in 0..1. */
    fun weight(e: LexEntry): Double = if (maxFreq <= 1) 0.5 else ln(1.0 + e.freq) / ln(1.0 + maxFreq)

    /** Entries whose folded Roman form is within a small edit distance of [typedFine]. */
    fun lookupRoman(typedFine: String, maxDistance: Double, limit: Int = 12, stripFinalSchwa: Boolean = false, schwaCost: Double = 0.35): List<LexMatch> {
        if (typedFine.isEmpty()) return emptyList()
        val coarse = RomanFold.coarse(typedFine)
        val seen = HashSet<LexEntry>()
        val out = ArrayList<LexMatch>()
        val tf = if (stripFinalSchwa) typedFine.removeSuffix("a") else typedFine
        for (k in deleteVariants(coarse)) {
            val bucket = deleteIndex[k] ?: continue
            for (e in bucket) {
                if (!seen.add(e)) continue
                val ef = if (stripFinalSchwa) e.fine.removeSuffix("a") else e.fine
                var d = RomanFold.distance(tf, ef, schwaCost)
                // Hinglish drops a final nasal (mai/मैं, nahi/नहीं, hu/हूँ) and adds a final h after a vowel (toh/तो): cheap, not free.
                if (e.word.endsWith('ं') || e.word.endsWith('ँ')) if (ef.endsWith("n")) d = minOf(d, RomanFold.distance(tf, ef.dropLast(1), schwaCost) + 0.1)
                if (tf.endsWith("h") && tf.length > 2 && tf[tf.length - 2] in "aeiou" && !ef.endsWith("h")) d = minOf(d, RomanFold.distance(tf.dropLast(1), ef, schwaCost) + 0.12)
                // a typed final "a" is evidence of an -ā ending: kehna is कहना, not कहाँ
                if (stripFinalSchwa && typedFine.endsWith("a") && !e.fine.endsWith("a")) d += 0.25
                if (d <= maxDistance) out += LexMatch(e, d)
            }
        }
        out.sortWith(compareBy<LexMatch> { it.distance }.thenByDescending { it.entry.freq })
        return if (out.size > limit) out.subList(0, limit).toList() else out
    }

    /** Words starting with [prefix] (Devanagari or Latin script as stored), most frequent first. */
    fun completions(prefix: String, limit: Int = 8): List<LexEntry> {
        if (prefix.isEmpty()) return emptyList()
        val p = UnicodeText.normalize(prefix)
        var lo = 0; var hi = sortedWords.size                       // first word >= p (binary search over the sorted word array)
        while (lo < hi) { val mid = (lo + hi) ushr 1; if (sortedWords[mid] < p) lo = mid + 1 else hi = mid }
        val found = ArrayList<LexEntry>()
        var i = lo
        while (i < sortedWords.size && sortedWords[i].startsWith(p)) { if (sortedWords[i] != p) found += byWord.getValue(sortedWords[i]); i++ }
        return found.sortedByDescending { it.freq }.take(limit)
    }

    private val byLength: Map<Int, List<LexEntry>> by lazy { all.groupBy { it.word.length } }
    /** Entries whose written form has exactly [length] UTF-16 units (candidate pool for one-edit spelling checks). */
    fun withLength(length: Int): List<LexEntry> = byLength[length].orEmpty()

    private val byTag = HashMap<String, List<LexEntry>>()

    /** Entries carrying [tag], most frequent first. The (sorted) list per tag is built once, not on every call. */
    fun withTag(tag: String, limit: Int = 50): List<LexEntry> {
        val all = byTag.getOrPut(tag) { this.all.filter { tag in it.tags }.sortedByDescending { it.freq } }
        return if (all.size <= limit) all else all.subList(0, limit)
    }

    companion object {
        fun deleteVariants(key: String): List<String> {
            val out = ArrayList<String>(key.length + 1)
            out += key
            for (i in key.indices) out += key.removeRange(i, i + 1)
            return out
        }

        fun entry(word: String, freq: Int, tags: Set<String> = emptySet(), fold: Boolean = true): LexEntry {
            val w = UnicodeText.normalize(word)
            if (!fold) return LexEntry(w, freq, tags, "", "")
            val fine = RomanFold.fine(w)
            return LexEntry(w, freq, tags, fine, RomanFold.coarse(fine), RomanFold.geminates(w))
        }

        /** TSV: `word<TAB>frequency<TAB>tag,tag`. `#` starts a comment. Frequency and tags are optional. */
        fun parseTsv(name: String, text: String, romanIndex: Boolean = true): Lexicon {
            val list = ArrayList<LexEntry>()
            for (raw in text.lineSequence()) {
                val line = raw.trim()
                if (line.isEmpty() || line.startsWith("#")) continue
                val parts = line.split('\t')
                val freq = parts.getOrNull(1)?.trim()?.toIntOrNull() ?: 1
                val tags = parts.getOrNull(2)?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }?.toSet() ?: emptySet()
                list += entry(parts[0].trim(), freq, tags, fold = romanIndex)
            }
            return Lexicon(name, list, indexRoman = romanIndex)
        }

        /** Merge lists; when a word appears twice the higher frequency wins. */
        fun merge(name: String, vararg parts: Lexicon): Lexicon {
            val best = LinkedHashMap<String, LexEntry>()
            // the higher frequency wins, but tags are united: a corpus frequency must not strip a curated word's grammar tags
            for (l in parts) for (e in l.entries()) {
                val p = best[e.word]
                best[e.word] = when {
                    p == null -> e
                    p.tags == e.tags -> if (p.freq < e.freq) e else p
                    else -> (if (p.freq < e.freq) e else p).copy(tags = p.tags + e.tags)
                }
            }
            return Lexicon(name, best.values.toList())
        }

        /** @param romanIndex false for word lists that are only looked up by exact word or prefix (English). */
        fun fromResource(name: String, path: String, romanIndex: Boolean = true): Lexicon =
            parseTsv(name, app.vaakboard.core.unicode.Resources.readText(path), romanIndex)
    }
}
