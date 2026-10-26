package app.vaakboard.core

import app.vaakboard.core.session.InputMode
import kotlin.test.Test

class BenchProbe {
    @Test fun bench() {
        val out = StringBuilder()
        for (mode in listOf(InputMode.HINDI, InputMode.SANSKRIT)) {
            val t0 = System.nanoTime()
            val r = Rig(mode)
            val load = (System.nanoTime() - t0) / 1e6
            val text = "dharmakshetre kurukshetre samaveta yuyutsavah mamakah pandavashchaiva kimakurvata sanjaya "
            // warm
            repeat(2) { for (c in text) { r.session.onChar(c.let { if (it == ' ') ' ' else it }); r.session.strip() } }
            val n = 3
            val t1 = System.nanoTime(); var keys = 0
            repeat(n) { for (c in text) { if (c == ' ') r.session.onSpace() else r.session.onChar(c); r.session.strip(); keys++ } }
            val per = (System.nanoTime() - t1) / 1e6 / keys
            val sk = System.nanoTime(); repeat(200) { r.session.strip() }
            val strip = (System.nanoTime() - sk) / 1e6 / 200
            out.append("$mode rig-load=%.0fms perKey(onChar+strip)=%.2fms stripOnly=%.2fms\n".format(load, per, strip))
        }
        java.io.File("/tmp/bench.out").writeText(out.toString())
    }
}
