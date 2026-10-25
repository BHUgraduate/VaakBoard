package app.vaakboard.core

import app.vaakboard.core.privacy.*
import app.vaakboard.core.session.*
import kotlin.test.*

class FieldAndCompatTest {
    // values straight from android.text.InputType / EditorInfo documentation
    private val text = 1; private val number = 2; private val phone = 3; private val datetime = 4
    private fun t(v: Int, flags: Int = 0) = text or v or flags

    @Test fun androidInputTypesMapToTheRightKinds() {
        assertEquals(FieldKind.TEXT, FieldKind.TEXT.let { FieldKindMapper.fieldKind(t(0)) })
        assertEquals(FieldKind.PASSWORD, FieldKindMapper.fieldKind(t(0x80)))       // TEXT_VARIATION_PASSWORD
        assertEquals(FieldKind.PASSWORD, FieldKindMapper.fieldKind(t(0x90)))       // VISIBLE_PASSWORD
        assertEquals(FieldKind.PASSWORD, FieldKindMapper.fieldKind(t(0xe0)))       // WEB_PASSWORD
        assertEquals(FieldKind.EMAIL, FieldKindMapper.fieldKind(t(0x20)))          // EMAIL_ADDRESS
        assertEquals(FieldKind.EMAIL, FieldKindMapper.fieldKind(t(0xd0)))          // WEB_EMAIL_ADDRESS
        assertEquals(FieldKind.URL, FieldKindMapper.fieldKind(t(0x10)))            // URI
        assertEquals(FieldKind.NUMBER, FieldKindMapper.fieldKind(number))
        assertEquals(FieldKind.PASSWORD, FieldKindMapper.fieldKind(number or 0x10)) // NUMBER_VARIATION_PASSWORD
        assertEquals(FieldKind.PHONE, FieldKindMapper.fieldKind(phone))
        assertEquals(FieldKind.PHONE, FieldKindMapper.fieldKind(datetime))
        assertEquals(FieldKind.MULTILINE, FieldKindMapper.fieldKind(t(0, 0x20000)))
        assertEquals(FieldKind.NO_SUGGESTIONS, FieldKindMapper.fieldKind(t(0, 0x80000)))
        assertEquals(FieldKind.NO_SUGGESTIONS, FieldKindMapper.fieldKind(0))      // TYPE_NULL
        assertEquals(FieldKind.SEARCH, FieldKindMapper.fieldKind(t(0), imeOptions = 3))
        assertEquals(FieldKind.TEXT, FieldKindMapper.fieldKind(t(0x60)))           // PERSON_NAME: transliteration allowed
    }

    @Test fun everyPasswordVariantIsLockedDown() {
        for (v in listOf(0x80, 0x90, 0xe0)) for (flags in listOf(0, 0x20000, 0x8000, 0x80000, 0x4000)) {
            val k = FieldKindMapper.fieldKind(t(v, flags))
            assertEquals(FieldKind.PASSWORD, k, "variation 0x${v.toString(16)} flags 0x${flags.toString(16)}")
            assertFalse(FieldPolicy.of(k).learn)
        }
    }

    @Test fun incognitoAndEnterActions() {
        assertTrue(FieldKindMapper.isIncognito(0x1000000))
        assertFalse(FieldKindMapper.isIncognito(6))
        assertEquals(EnterAction.SEARCH, FieldKindMapper.enterAction(3)); assertEquals(EnterAction.SEND, FieldKindMapper.enterAction(4))
        assertEquals(EnterAction.GO, FieldKindMapper.enterAction(2)); assertEquals(EnterAction.NEXT, FieldKindMapper.enterAction(5))
        assertEquals(EnterAction.DONE, FieldKindMapper.enterAction(6)); assertEquals(EnterAction.RETURN, FieldKindMapper.enterAction(0))
        assertEquals(EnterAction.RETURN, FieldKindMapper.enterAction(4 or 0x40000000))   // IME_FLAG_NO_ENTER_ACTION
    }

    /** Compatibility mode must be indistinguishable to the user: same text, but no composing region ever used. */
    @Test fun compatModeProducesTheSameTextWithoutComposing() {
        val sentence = "namaste mera naam abhishek hai. kal main mandir jaunga\nsanskrit is easy"
        val normal = Rig().type(sentence).text
        val ed = FakeEditor()
        var composingUsed = false
        val spy = object : EditorGateway by ed {
            override fun setComposing(text: String) { composingUsed = true; ed.setComposing(text) }
        }
        val user = app.vaakboard.core.personal.UserDictionary()
        val s = InputSession(CompatEditor(spy), app.vaakboard.core.translit.TransliterationEngine(user = user),
            app.vaakboard.core.predict.PredictionEngine.bundled(user), app.vaakboard.core.autocorrect.AutoCorrector(user = user), user)
        for (c in sentence) when (c) { ' ' -> s.onSpace(); '\n' -> s.onEnter(); else -> s.onChar(c) }
        assertEquals(normal, ed.value)
        assertFalse(composingUsed)
        assertEquals("", ed.composing)
    }
}
