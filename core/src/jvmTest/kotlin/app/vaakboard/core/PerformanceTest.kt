package app.vaakboard.core

import app.vaakboard.core.lexicon.Lexicons
import app.vaakboard.core.session.InputMode
import kotlin.test.*

/**
 * Budgets, not benchmarks: generous enough to be stable on a loaded CI box, tight enough to catch an accidental
 * O(n²) or a lexicon scan in the typing path. Real-device numbers go in docs/PERFORMANCE.md.
 */
class PerformanceTest {
    @Test fun coldStartLoadsEverythingQuickly() {
        val t0 = System.nanoTime()
        val r = Rig()
        r.type("namaste ")
        val ms = (System.nanoTime() - t0) / 1e6
        assertTrue(ms < 4000, "cold start (lexicons + corpora + first keystrokes): $ms ms")
    }

    @Test fun perKeystrokeLatencyStaysFarBelowAFrame() {
        val r = Rig()
        repeat(3) { r.type("namaste mera naam abhishek hai ") }          // warm the JIT
        val text = "aaj mausam bahut accha hai. kal main mandir jaunga dhanyavad bharat sanskrit "
        val times = ArrayList<Long>()
        repeat(40) {
            for (c in text) {
                val t = System.nanoTime()
                if (c == ' ') r.session.onSpace() else r.session.onChar(c)
                times += System.nanoTime() - t
            }
            r.session.strip()
        }
        times.sort()
        val p50 = times[times.size / 2] / 1e6; val p99 = times[(times.size * 0.99).toInt()] / 1e6
        assertTrue(p50 < 3.0, "p50 $p50 ms")
        assertTrue(p99 < 16.0, "p99 $p99 ms must stay inside one 60 Hz frame")
    }

    @Test fun suggestionStripIsFast() {
        val r = Rig(InputMode.SANSKRIT)
        r.type("rama vanam ")
        repeat(50) { r.session.strip() }
        val t = System.nanoTime(); repeat(200) { r.session.strip() }
        val avg = (System.nanoTime() - t) / 200 / 1e6
        assertTrue(avg < 8.0, "strip avg $avg ms")
    }

    @Test fun lexiconMemoryFootprintIsSmall() {
        System.gc()
        val before = Runtime.getRuntime().let { it.totalMemory() - it.freeMemory() }
        val l = Lexicons.bundled; Rig()
        System.gc()
        val used = (Runtime.getRuntime().let { it.totalMemory() - it.freeMemory() } - before) / 1024 / 1024
        assertTrue(l.english.size > 10000)
        assertTrue(used < 120, "bundled data + engines use ~$used MB (JVM figure, includes JIT and class data)")
    }

    @Test fun longSessionDoesNotLeakOrSlowDown() {
        val r = Rig()
        val first = timeBlock(r); repeat(30) { timeBlock(r) }; val last = timeBlock(r)
        assertTrue(last < first * 6 + 50, "block time went from $first ms to $last ms")
        assertTrue(r.user.allWords().size < 200, "learned vocabulary stays bounded by distinct words, not keystrokes")
    }

    private fun timeBlock(r: Rig): Long {
        val t = System.nanoTime()
        r.type("namaste mera naam abhishek hai bharat dharma ")
        return (System.nanoTime() - t) / 1_000_000
    }
}
