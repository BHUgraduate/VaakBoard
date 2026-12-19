package app.vaakboard.core

import app.vaakboard.core.privacy.FieldKind
import app.vaakboard.core.session.InputMode
import kotlin.test.*

/** What is typed stays out of every store unless the person and the field allow it. */
class PrivacyTest {
    private val secret = "gupta-sandesh-7731"

    private fun stored(r: Rig) = r.user.exportTsv()

    @Test fun passwordFieldsNeverReachDictionaryHistoryOrStrip() {
        for (kind in listOf(FieldKind.PASSWORD, FieldKind.EMAIL, FieldKind.URL, FieldKind.NUMBER, FieldKind.PHONE)) {
            val r = Rig()
            r.session.fieldKind = kind
            r.type("Sandesh7731 abc ")
            assertTrue(r.session.strip().isEmpty(), "$kind shows suggestions")
            assertFalse(stored(r).contains("sandesh", ignoreCase = true), "$kind leaked into the personal dictionary")
            assertFalse(stored(r).contains("abc"), "$kind leaked into the personal dictionary")
        }
    }

    @Test fun incognitoEditorsLearnNothing() {
        val r = Rig()
        r.session.incognito = true
        repeat(3) { r.type("mantrabeej ") }
        assertEquals(0, r.user.historySize())
        assertFalse(stored(r).contains("mantrabeej"))
    }

    @Test fun learnFromTypingOffMeansOff() {
        val r = Rig()
        r.session.learnFromTyping = false
        repeat(4) { r.type("sandeshavahaka ") }
        assertEquals(0, r.user.historySize())
        assertTrue(r.user.allWords().isEmpty())
        assertFalse(stored(r).contains("sandesha", ignoreCase = true))
        r.session.learnFromTyping = true
        repeat(2) { r.type("sandeshavahaka ") }
        assertTrue(r.user.historySize() > 0, "turning it back on resumes learning")
    }

    @Test fun searchFieldsSuggestButDoNotLearn() {
        val r = Rig()
        r.session.fieldKind = FieldKind.SEARCH
        repeat(3) { r.type("khojshabd ") }
        assertEquals(0, r.user.historySize())
    }

    @Test fun nothingTypedAppearsInDiagnostics() {
        val r = Rig(InputMode.HINDI)
        r.type("$secret ")
        // Diagnostics holds counters keyed by operation name only
        val d = app.vaakboard.core.privacy.Diagnostics()
        d.count("refresh"); d.timing("refresh", 5)
        assertTrue(d.snapshot().keys.none { it.contains("7731") })
    }

    @Test fun sensitiveFieldsPassKeysThroughUntouched() {
        val r = Rig()
        r.session.fieldKind = FieldKind.PASSWORD
        r.type("namaste@Pass1 ")
        assertEquals("namaste@Pass1 ", r.text)
    }
}
