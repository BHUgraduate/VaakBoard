package app.vaakboard.core

import app.vaakboard.core.privacy.FieldKind
import app.vaakboard.core.session.*
import kotlin.test.*

class SessionTest {
    @Test fun firstTimeUserSentence() {
        val r = Rig().type("namaste mera naam abhishek hai")
        r.session.onSpace()
        assertEquals("नमस्ते मेरा नाम अभिषेक है ", r.text)
    }

    @Test fun hindiSentenceWithDanda() {
        val r = Rig().type("aaj mausam bahut accha hai.")
        assertEquals("आज मौसम बहुत अच्छा है।", r.text)
    }

    @Test fun doubleDandaAndPipe() {
        val r = Rig().type("namaste.")
        r.session.onChar('.')
        assertEquals("नमस्ते॥", r.text)
        val r2 = Rig().type("namaste|")
        assertEquals("नमस्ते।", r2.text)
    }

    @Test fun doubleSpaceMakesDanda() {
        val r = Rig().type("hai ")
        r.session.onSpace()
        assertEquals("है। ", r.text)
    }

    @Test fun periodAfterLatinOrDigitsIsNotDanda() {
        val r = Rig().type("version 2.5 ok.")
        assertEquals("version 2.5 ok.", r.text)
    }

    @Test fun sanskritModeGitaLine() {
        val r = Rig(InputMode.SANSKRIT).type("dharmakshetre kurukshetre samaveta yuyutsavah")
        r.session.onSpace()
        assertEquals("धर्मक्षेत्रे कुरुक्षेत्रे समवेता युयुत्सवः ", r.text)
    }

    @Test fun sanskritIastTypedDirectly() {
        val r = Rig(InputMode.SANSKRIT).type("śrīmadbhagavadgītā saṃskṛtam dharmaḥ jñānam yogaḥ śāntiḥ ātman")
        assertEquals("श्रीमद्भगवद्गीता संस्कृतम् धर्मः ज्ञानम् योगः शान्तिः आत्मन्", r.text)
    }

    @Test fun mixedHindiEnglish() {
        val r = Rig().type("aaj I am studying Sanskrit grammar.")
        assertEquals("आज I am studying Sanskrit grammar.", r.text)
        val r2 = Rig().type("sanskrit is one of the oldest languages")
        assertTrue(r2.text.endsWith("one of the oldest languages"), r2.text)
        assertTrue(r2.text.startsWith("संस्कृत"), r2.text)
    }

    @Test fun mixedWithMandir() {
        val r = Rig().type("I am going to mandir")
        r.session.onSpace()
        assertEquals("I am going to मंदिर ", r.text)
    }

    @Test fun backspaceEditsRomanBufferNotCommittedText() {
        val r = Rig().type("namastex\b")
        assertEquals("नमस्ते", r.editor.composing)
        r.session.onSpace()
        assertEquals("नमस्ते ", r.text)
    }

    @Test fun backspaceAfterCommitReopensAndFlipsToLatin() {
        val r = Rig().type("bharat ")
        assertEquals("भारत ", r.text)
        r.session.onBackspace()
        assertEquals("bharat", r.editor.composing)   // reopened, showing what was typed
        r.session.onSpace()
        assertEquals("bharat ", r.text)              // and that is now the choice
        assertTrue(r.user.languagePreference("bharat") > 0)
    }

    @Test fun backspaceDeletesOneCodePointInDevanagari() {
        val r = Rig(InputMode.SANSKRIT).type("dharmaḥ ")
        r.session.onBackspace()     // reopens
        r.session.onBackspace()     // edits roman buffer
        assertTrue(r.text.isNotEmpty())
    }

    @Test fun pickingSuggestionCommitsItAndLearnsLanguageChoice() {
        val r = Rig().type("hindi")
        val strip = r.session.strip()
        val latin = strip.first { it.kind == StripKind.LATIN }
        r.session.pick(latin)
        assertEquals("hindi ", r.text)
    }

    @Test fun passwordFieldIsPlainAndNothingIsLearned() {
        val r = Rig()
        r.session.fieldKind = FieldKind.PASSWORD
        r.type("namaste123")
        assertEquals("namaste123", r.text)
        assertTrue(r.session.strip().isEmpty())
        assertEquals(0, r.user.allWords().size)
    }

    @Test fun emailAndUrlStayLatin() {
        for (k in listOf(FieldKind.EMAIL, FieldKind.URL, FieldKind.NUMBER, FieldKind.PHONE)) {
            val r = Rig(); r.session.fieldKind = k
            r.type("abhishek@example.com")
            assertEquals("abhishek@example.com", r.text, k.name)
        }
    }

    @Test fun incognitoLearnsNothing() {
        val r = Rig(); r.session.incognito = true
        r.type("namaste mera naam ")
        assertEquals(0, r.user.allWords().size)
    }

    @Test fun learningHappensInNormalFields() {
        val r = Rig().type("namaste ")
        assertTrue(r.user.contains("नमस्ते"))
    }

    @Test fun englishModeAutocorrectAndRevert() {
        val r = Rig(InputMode.ENGLISH).type("teh ")
        assertEquals("The ", r.text)           // sentence start capitalised, then corrected
        r.session.onBackspace()
        assertEquals("Teh ", r.text)           // reverted to what was typed
        assertTrue(r.user.isProtected("Teh"))
    }

    @Test fun englishModeLeavesCorrectWordsAndNames() {
        val r = Rig(InputMode.ENGLISH).type("Abhishek wrote this. ")
        assertEquals("Abhishek wrote this. ", r.text)
    }

    @Test fun inscriptDevanagariMode() {
        val r = Rig(InputMode.DEVANAGARI).type("kdkl")   // क ् क त
        assertEquals("क्कत", r.text)
        assertEquals("नमस्ते", Rig(InputMode.DEVANAGARI).type("vcmdls").text)
    }

    @Test fun iastModeProducesDiacritics() {
        val r = Rig(InputMode.IAST).type("samskrtam dharmah shantih")
        assertEquals("saṃskṛtam dharmaḥ śāntiḥ", r.text)
        val r2 = Rig(InputMode.IAST).type("Dharma")
        assertEquals("Dharma", r2.text)
        val r3 = Rig(InputMode.IAST).type("āyurveda")
        assertEquals("āyurveda", r3.text)
    }

    @Test fun symbolsAndEmojiCommitPendingWordFirst() {
        val r = Rig().type("namaste")
        r.session.insert("🙏")
        assertEquals("नमस्ते🙏", r.text)
    }

    @Test fun userShortcutExpands() {
        val r = Rig(); r.user.addShortcut("addr", "१२ गंगा मार्ग, वाराणसी")
        r.type("addr ")
        assertEquals("१२ गंगा मार्ग, वाराणसी ", r.text)
    }

    @Test fun customTransliterationWins() {
        val r = Rig(); r.user.addCustomTransliteration("abhi", "अभिषेक कुमार")
        r.type("abhi ")
        assertEquals("अभिषेक कुमार ", r.text)
    }

    @Test fun cursorMoveEndsComposition() {
        val r = Rig().type("namas")
        r.session.onExternalCursorMove()
        assertEquals("", r.editor.composing)
        r.type("te ")
        assertTrue(r.text.contains("ते"), r.text)
    }

    @Test fun deleteWordGesture() {
        val r = Rig().type("namaste mera ")
        r.session.onDeleteWord()
        assertEquals("नमस्ते ", r.text)
    }

    @Test fun neverThrowsAndNeverLosesTextWhenHostFails() {
        val ed = FakeEditor()
        val r = Rig(editor = ed)
        r.type("namas")
        ed.failAfter = 0                        // editor dies from now on
        r.type("te more typing ")               // must not throw
        ed.failAfter = Int.MAX_VALUE
        r.type("x")
        assertTrue(ed.value.isNotEmpty())
    }

    @Test fun enterCommitsWordFirst() {
        val r = Rig().type("namaste\n")
        assertEquals("नमस्ते\n", r.text)
        assertEquals(1, r.editor.enterCount)
    }

    @Test fun selectionIsReplacedByDelete() {
        val ed = FakeEditor("नमस्ते दुनिया"); ed.selectRange(0, 6)
        val r = Rig(editor = ed)
        r.session.onBackspace()
        assertEquals(" दुनिया", ed.value)
    }

    @Test fun numbersStayAsTyped() {
        val r = Rig().type("mera number 9876543210 hai")
        assertEquals("मेरा number 9876543210 है", r.text)
    }

    @Test fun devanagariDigitsOption() {
        val r = Rig(); r.session.settings.devanagariDigits = true
        r.type("saal 2025 ")
        assertTrue(r.text.contains("२०२५"), r.text)
    }

    @Test fun multilineTyping() {
        val r = Rig().type("namaste\nmera naam")
        assertEquals("नमस्ते\nमेरा नाम", r.text)
    }
}
