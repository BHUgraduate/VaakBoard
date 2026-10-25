package app.vaakboard.core.session

/**
 * Standard Devanagari INSCRIPT (the government-standard layout also built into Android, Windows and iOS).
 * Maps the physical US-QWERTY key to its Devanagari output so that hardware keyboards work in
 * DEVANAGARI mode and the on-screen layout can share one table. Characters not listed pass through.
 */
object InscriptMap {
    private val plain = mapOf(
        'q' to "ौ", 'w' to "ै", 'e' to "ा", 'r' to "ी", 't' to "ू", 'y' to "ब", 'u' to "ह", 'i' to "ग", 'o' to "द", 'p' to "ज",
        '[' to "ड", ']' to "़",
        'a' to "ो", 's' to "े", 'd' to "्", 'f' to "ि", 'g' to "ु", 'h' to "प", 'j' to "र", 'k' to "क", 'l' to "त",
        ';' to "च", '\'' to "ट",
        'z' to "ॆ", 'x' to "ं", 'c' to "म", 'v' to "न", 'b' to "व", 'n' to "ल", 'm' to "स", '/' to "य",
    )
    private val shifted = mapOf(
        'Q' to "औ", 'W' to "ऐ", 'E' to "आ", 'R' to "ई", 'T' to "ऊ", 'Y' to "भ", 'U' to "ङ", 'I' to "घ", 'O' to "ध", 'P' to "झ",
        '{' to "ढ", '}' to "ञ",
        'A' to "ओ", 'S' to "ए", 'D' to "अ", 'F' to "इ", 'G' to "उ", 'H' to "फ", 'J' to "ऱ", 'K' to "ख", 'L' to "थ",
        ':' to "छ", '"' to "ठ",
        'Z' to "ऎ", 'X' to "ँ", 'C' to "ण", 'V' to "ऩ", 'B' to "ऴ", 'N' to "ळ", 'M' to "श", '<' to "ष", '>' to "।", '?' to "य़",
    )

    fun map(c: Char): String = plain[c] ?: shifted[c] ?: c.toString()
    fun isMapped(c: Char) = c in plain || c in shifted
}
