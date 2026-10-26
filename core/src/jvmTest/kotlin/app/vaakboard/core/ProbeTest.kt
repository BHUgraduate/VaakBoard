package app.vaakboard.core

import app.vaakboard.core.session.InputMode
import kotlin.test.Test

class ProbeTest {
    private fun run(mode: InputMode, w: String): String { val r = Rig(mode).type(w); r.session.onSpace(); return r.text.trimEnd() }
    @Test fun probe() {
        val words = java.io.File("/tmp/probe.in").readText(Charsets.UTF_8).split(",", "\n").map { it.trim() }.filter { it.isNotBlank() }
        val sb = StringBuilder()
        for (w in words) sb.append("%-18s HI=%-16s SA=%-16s IA=%s\n".format(w, run(InputMode.HINDI, w), run(InputMode.SANSKRIT, w), run(InputMode.IAST, w)))
        java.io.File("/tmp/probe.out").writeText(sb.toString(), Charsets.UTF_8)
    }
}
