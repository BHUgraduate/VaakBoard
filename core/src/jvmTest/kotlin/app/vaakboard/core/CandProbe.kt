package app.vaakboard.core

import app.vaakboard.core.translit.*
import kotlin.test.Test

class CandProbe {
    @Test fun probe() {
        val words = java.io.File("/tmp/cand.in").readText(Charsets.UTF_8).split(",", "\n").map { it.trim() }.filter { it.isNotBlank() }
        val e = TransliterationEngine()
        val sb = StringBuilder()
        for (w in words) for (st in listOf(TranslitStyle.HINDI, TranslitStyle.SANSKRIT)) {
            val c = e.candidates(w, TranslitContext(st), 8)
            sb.append("$w [$st]: " + c.joinToString("  ") { "${it.text}(${it.source.name.take(3)} %.2f)".format(it.score) } + "\n")
        }
        java.io.File("/tmp/cand.out").writeText(sb.toString(), Charsets.UTF_8)
    }
}
