package app.vaakboard.core.translit

/**
 * The companion app's spelling guide: what to type for each letter. Every entry is computed by the real rules when shown, and
 * `SpellingGuideTest` checks each one produces [expected] — so the guide can never teach a spelling the keyboard does not accept.
 *
 * ITRANS capitals (T D N Sh) are shortcuts *inside* a word only (a capital first letter is ordinary capitalisation), so the guide
 * teaches the IAST letter for a word-initial retroflex and shows the capital in a word (kaNTha).
 */
object SpellingGuide {
    data class Entry(val label: String, val typed: String, val expected: String)

    val entries: List<Entry> = listOf(
        Entry("a", "a", "अ"), Entry("aa · ā", "aa", "आ"), Entry("i", "i", "इ"), Entry("ee · ī", "ee", "ई"),
        Entry("u", "u", "उ"), Entry("oo · ū", "oo", "ऊ"), Entry("e", "e", "ए"), Entry("ai", "ai", "ऐ"),
        Entry("o", "o", "ओ"), Entry("au", "au", "औ"), Entry("ri · ṛ", "ṛ", "ऋ"),
        Entry("ka", "ka", "क"), Entry("kha", "kha", "ख"), Entry("ga", "ga", "ग"), Entry("gha", "gha", "घ"),
        Entry("cha · ca", "ca", "च"), Entry("chha", "chha", "छ"), Entry("ja", "ja", "ज"), Entry("jha", "jha", "झ"),
        Entry("ṭa", "ṭa", "ट"), Entry("ṭha", "ṭha", "ठ"), Entry("ḍa", "ḍa", "ड"), Entry("ḍha", "ḍha", "ढ"), Entry("ṇa", "ṇa", "ण"),
        Entry("kaNTha (capitals inside a word)", "kaNTha", "कण्ठ"),
        Entry("ta", "ta", "त"), Entry("tha", "tha", "थ"), Entry("da", "da", "द"), Entry("dha", "dha", "ध"), Entry("na", "na", "न"),
        Entry("pa", "pa", "प"), Entry("pha", "pha", "फ"), Entry("ba", "ba", "ब"), Entry("bha", "bha", "भ"), Entry("ma", "ma", "म"),
        Entry("ya", "ya", "य"), Entry("ra", "ra", "र"), Entry("la", "la", "ल"), Entry("va", "va", "व"),
        Entry("sha · śa", "śa", "श"), Entry("ṣa · shha", "shha", "ष"), Entry("sa", "sa", "स"), Entry("ha", "ha", "ह"),
        Entry("ksha", "ksha", "क्ष"), Entry("jna · jña", "jña", "ज्ञ"),
        Entry("aM · aṃ", "aṃ", "अं"), Entry("aH · aḥ", "aḥ", "अः"), Entry("a.N", "a.N", "अँ"), Entry("so'ham", "so'ham", "सोऽहम्"),
    )
}
