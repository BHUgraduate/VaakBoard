package app.vaakboard.core.lexicon

import app.vaakboard.core.unicode.Resources

/**
 * The bundled dictionaries, assembled from `lexicon/manifest.tsv` so that vocabulary is data, not code:
 * adding a word list means adding a file and a manifest line. Lexicon groups:
 *  - **hindi**: everyday Hindi, generated plural/oblique forms, verb paradigms
 *  - **sanskrit**: Sanskrit words, generated case/verb forms, technical and scholarly terms (tag `tech`)
 *  - **names**: persons and places — never "corrected"
 *  - **english**: for mixed-language typing
 * The person's own learned vocabulary is a separate, mutable layer ([app.vaakboard.core.personal.UserDictionary]).
 * Loaded lazily; a missing resource degrades to an empty list, never a crash.
 */
class Lexicons(
    private val hindiGroup: Lazy<Lexicon>,
    private val sanskritGroup: Lazy<Lexicon>,
    private val namesGroup: Lazy<Lexicon>,
    private val englishGroup: Lazy<Lexicon>,
) {
    constructor(hindi: Lexicon, sanskrit: Lexicon, names: Lexicon, english: Lexicon) :
        this(lazyOf(hindi), lazyOf(sanskrit), lazyOf(names), lazyOf(english))

    /**
     * When true (the keyboard's main thread), a group that is still loading reads as empty instead of making the caller wait for
     * the loading thread: transliteration then falls back to its rules for those few hundred milliseconds rather than freezing
     * the keyboard (an ANR on slow phones). Tests and the companion app leave it false and get the full, blocking behaviour.
     */
    @kotlin.concurrent.Volatile var nonBlocking: Boolean = false

    private fun read(group: Lazy<Lexicon>, name: String): Lexicon =
        if (nonBlocking && !group.isInitialized()) emptyGroup(name) else group.value

    /** Each group is read and indexed on first use, so constructing [Lexicons] (and the engines holding it) costs nothing. */
    val hindi: Lexicon get() = read(hindiGroup, "hindi")
    val sanskrit: Lexicon get() = read(sanskritGroup, "sanskrit")
    val names: Lexicon get() = read(namesGroup, "names")
    val english: Lexicon get() = read(englishGroup, "english")

    /** True once every group is loaded and indexed. */
    val ready: Boolean get() = hindiGroup.isInitialized() && sanskritGroup.isInitialized() && namesGroup.isInitialized() && englishGroup.isInitialized()

    /** Loads every group now, blocking. Call from a background thread at start-up so the first keystroke finds them ready. */
    fun preload() { preloadJobs().forEach { it() } }

    /** One blocking loader per group, so a shell can load them on parallel background threads. */
    fun preloadJobs(): List<() -> Unit> = listOf({ hindiGroup.value }, { sanskritGroup.value }, { namesGroup.value }, { englishGroup.value })

    companion object {
        private val EMPTY: Map<String, Lexicon> by lazy { listOf("hindi", "sanskrit", "names", "english").associateWith { Lexicon(it, emptyList(), indexRoman = it != "english") } }
        private fun emptyGroup(name: String): Lexicon = EMPTY.getValue(name)

        const val MANIFEST = "lexicon/manifest.tsv"

        val bundled: Lexicons by lazy { fromManifest(Resources.readText(MANIFEST)) }      // cheap: the manifest only

        fun fromManifest(manifest: String): Lexicons {
            val files = LinkedHashMap<String, MutableList<String>>()
            for (raw in manifest.lineSequence()) {
                val line = raw.trim()
                if (line.isEmpty() || line.startsWith("#")) continue
                val cols = line.split('\t').map { it.trim() }
                if (cols.size < 2) continue
                files.getOrPut(cols[0]) { ArrayList() } += cols[1]
            }
            fun group(name: String): Lazy<Lexicon> = lazy {
                val parts = files[name].orEmpty().map { Lexicon.fromResource(it, "lexicon/$it", romanIndex = name != "english") }
                when (parts.size) { 0 -> Lexicon(name, emptyList(), indexRoman = name != "english"); 1 -> parts[0]; else -> Lexicon.merge(name, *parts.toTypedArray()) }
            }
            return Lexicons(group("hindi"), group("sanskrit"), group("names"), group("english"))
        }
    }

    fun isKnownDevanagari(word: String) = word in hindi || word in sanskrit || word in names
}
