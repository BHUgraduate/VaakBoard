package app.vaakboard.core

import app.vaakboard.core.lexicon.Lexicons
import app.vaakboard.core.predict.PredictionContext
import app.vaakboard.core.predict.PredictionEngine
import app.vaakboard.core.predict.PredictLang
import app.vaakboard.core.translit.TranslitContext
import app.vaakboard.core.translit.TranslitStyle
import app.vaakboard.core.translit.TransliterationEngine
import app.vaakboard.core.unicode.Resources
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Regression for the on-device ANR (PRODUCT_AUDIT §6): while a dictionary is being loaded on a background thread, the keyboard's
 * main thread must not wait for it.
 */
class NonBlockingLoadTest {
    @Test fun aKeystrokeNeverWaitsForALoadingDictionary() {
        val gate = CountDownLatch(1)
        val real = Lexicons.fromManifest(Resources.readText(Lexicons.MANIFEST))
        // a Hindi group whose loading takes as long as the test wants (a slow phone)
        val slow = lazy { gate.await(10, TimeUnit.SECONDS); real.hindi }
        val lex = Lexicons(slow, lazyOf(real.sanskrit), lazyOf(real.names), lazyOf(real.english)).also { it.nonBlocking = true }
        val loader = thread { lex.preload() }                       // the warm-up thread holds the group's lock now
        Thread.sleep(100)

        val engine = TransliterationEngine(lex)
        val t0 = System.nanoTime()
        val best = engine.candidates("namaste", TranslitContext(TranslitStyle.HINDI)).first()
        val ms = (System.nanoTime() - t0) / 1_000_000
        assertTrue(ms < 1000, "keystroke waited $ms ms for the loading dictionary")
        assertEquals("नमस्ते", best.text)                             // the rules alone still give the right word
        assertTrue(!lex.ready)

        gate.countDown(); loader.join(10_000)
        assertTrue(lex.ready)
        assertTrue(lex.hindi.size > 100, "the real group is used once loaded")
    }

    @Test fun predictionStaysQuietUntilLoadedThenWorks() {
        val p = PredictionEngine.bundled().also { it.nonBlocking = true }
        val ctx = PredictionContext(previousWords = listOf("मेरा"), prefix = "", language = PredictLang.HINDI)
        if (!Lexicons.bundled.ready) assertEquals(emptyList(), p.predict(ctx))   // not loaded: nothing, and no waiting
        p.preload(); Lexicons.bundled.preload()
        assertTrue(p.predict(ctx).isNotEmpty(), "suggestions appear once loading has finished")
    }

}

class DegradedModeTest {
    @Test fun whileIndicDictionariesLoadTheRulesBeatEnglishEvidence() {
        val gate = CountDownLatch(1)
        val real = Lexicons.fromManifest(Resources.readText(Lexicons.MANIFEST))
        val slow = lazy { gate.await(10, TimeUnit.SECONDS); real.sanskrit }
        val lex = Lexicons(lazyOf(real.hindi), slow, lazyOf(real.names), lazyOf(real.english)).also { it.nonBlocking = true }
        val loader = thread { lex.preload() }
        Thread.sleep(100)
        val ctx = TranslitContext(TranslitStyle.SANSKRIT, prevScript = app.vaakboard.core.translit.PrevScript.DEVANAGARI)
        assertEquals("ते", TransliterationEngine(lex).candidates("te", ctx).first().text)
        gate.countDown(); loader.join(10_000)
        assertEquals("ते", TransliterationEngine(lex).candidates("te", ctx).first().text)
    }
}
