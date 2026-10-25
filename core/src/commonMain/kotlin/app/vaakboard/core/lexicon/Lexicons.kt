package app.vaakboard.core.lexicon

/** The bundled dictionaries. Loaded lazily; a missing resource degrades to an empty list, never a crash. */
class Lexicons(
    val hindi: Lexicon,
    val sanskrit: Lexicon,
    val names: Lexicon,
    val english: Lexicon,
) {
    companion object {
        val bundled: Lexicons by lazy {
            Lexicons(
                hindi = Lexicon.merge("hindi", Lexicon.fromResource("hindi", "lexicon/hindi.tsv"), Lexicon.fromResource("hindi-verbs", "lexicon/hindi_verbs.tsv"), Lexicon.fromResource("hindi-more", "lexicon/hindi_more.tsv")),
                sanskrit = Lexicon.fromResource("sanskrit", "lexicon/sanskrit.tsv"),
                names = Lexicon.fromResource("names", "lexicon/names.tsv"),
                english = Lexicon.fromResource("english", "lexicon/english.tsv", romanIndex = false),
            )
        }
    }

    fun isKnownDevanagari(word: String) = word in hindi || word in sanskrit || word in names
}
