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
    val hindi: Lexicon,
    val sanskrit: Lexicon,
    val names: Lexicon,
    val english: Lexicon,
) {
    companion object {
        const val MANIFEST = "lexicon/manifest.tsv"

        val bundled: Lexicons by lazy { fromManifest(Resources.readText(MANIFEST)) }

        fun fromManifest(manifest: String): Lexicons {
            val groups = LinkedHashMap<String, MutableList<Lexicon>>()
            for (raw in manifest.lineSequence()) {
                val line = raw.trim()
                if (line.isEmpty() || line.startsWith("#")) continue
                val cols = line.split('\t').map { it.trim() }
                if (cols.size < 2) continue
                val (group, file) = cols
                groups.getOrPut(group) { ArrayList() } += Lexicon.fromResource(file, "lexicon/$file", romanIndex = group != "english")
            }
            fun group(name: String): Lexicon {
                val parts = groups[name].orEmpty()
                return when (parts.size) { 0 -> Lexicon(name, emptyList(), indexRoman = name != "english"); 1 -> parts[0]; else -> Lexicon.merge(name, *parts.toTypedArray()) }
            }
            return Lexicons(group("hindi"), group("sanskrit"), group("names"), group("english"))
        }
    }

    fun isKnownDevanagari(word: String) = word in hindi || word in sanskrit || word in names
}
