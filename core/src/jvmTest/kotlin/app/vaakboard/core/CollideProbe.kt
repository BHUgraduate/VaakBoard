package app.vaakboard.core

import app.vaakboard.core.lexicon.Lexicons
import app.vaakboard.core.translit.RomanFold
import kotlin.test.Test

class CollideProbe {
    @Test fun probe() {
        val l = Lexicons.bundled
        val keys = HashMap<String, String>()
        for (lex in listOf(l.hindi, l.sanskrit, l.names)) for (e in lex.entries()) keys.putIfAbsent(e.fine, e.word)
        val sb = StringBuilder()
        for (e in l.english.entries()) {
            val f = RomanFold.fine(e.word)
            val hit = keys[f] ?: continue
            sb.append("${e.word}\t${e.freq}\t$hit\n")
        }
        java.io.File("/tmp/collide.out").writeText(sb.toString())
    }
}
