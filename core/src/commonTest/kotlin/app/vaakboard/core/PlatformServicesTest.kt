package app.vaakboard.core

import app.vaakboard.core.autocorrect.CorrectionLevel
import app.vaakboard.core.layout.HandMode
import app.vaakboard.core.personal.UserDictionary
import app.vaakboard.core.privacy.*
import app.vaakboard.core.session.InputMode
import app.vaakboard.core.settings.*
import app.vaakboard.core.symbols.*
import app.vaakboard.core.theme.*
import app.vaakboard.core.translit.TextConverter
import app.vaakboard.core.translit.TranslitStyle
import kotlin.test.*

class PlatformServicesTest {
    // ---- privacy ------------------------------------------------------------------------------------------------
    @Test fun sensitiveFieldsAreLockedDown() {
        for (k in listOf(FieldKind.PASSWORD, FieldKind.EMAIL, FieldKind.URL, FieldKind.NUMBER, FieldKind.PHONE)) {
            val p = FieldPolicy.of(k)
            assertFalse(p.transliterate, k.name); assertFalse(p.suggest, k.name); assertFalse(p.learn, k.name)
            assertFalse(p.autocorrect, k.name); assertFalse(p.captureClipboard, k.name)
        }
        assertTrue(FieldPolicy.of(FieldKind.TEXT).learn)
        assertFalse(FieldPolicy.of(FieldKind.SEARCH).learn)
        assertFalse(FieldPolicy.of(FieldKind.TEXT, incognito = true).learn)
        assertFalse(FieldPolicy.of(FieldKind.NO_SUGGESTIONS).suggest)
    }

    @Test fun diagnosticsRecordCountsNeverText() {
        val d = Diagnostics(); d.count("a"); d.count("a"); d.timing("t", 2_000_000)
        assertEquals(2L, d.snapshot()["a"]); assertEquals(2.0, d.worstMillis("t"), 0.001)
    }

    // ---- clipboard ----------------------------------------------------------------------------------------------
    @Test fun clipboardIsOffByDefaultAndFiltersSecrets() {
        val c = ClipboardHistory()
        assertFalse(c.add("hello", 0))
        c.enabled = true
        assertTrue(c.add("नमस्ते दुनिया", 0))
        assertFalse(c.add("123456", 1))                           // OTP
        assertFalse(c.add("4111 1111 1111 1111", 2))              // card (Luhn)
        assertFalse(c.add("sk_live_4eC39HqLyjWDarjtT1zdp7dc", 3)) // token
        assertFalse(c.add("hunter2", 4, sensitive = true))        // OS-flagged
        assertFalse(c.add("-----BEGIN PRIVATE KEY-----", 5))
        assertTrue(c.add("https://example.com/a/very/long/path?x=1", 6))
        assertEquals(2, c.visible(10).size)
    }

    @Test fun clipboardExpiresPinsAndLimits() {
        val c = ClipboardHistory(enabled = true, maxItems = 3, ttlMs = 1000)
        c.add("a", 0); c.add("b", 10); c.add("c", 20); c.add("d", 30)
        assertEquals(listOf("d", "c", "b"), c.visible(40).map { it.text })
        c.pin("b")
        assertEquals("b", c.visible(40).first().text)
        assertEquals(listOf("b"), c.visible(5000).map { it.text })   // others expired, pinned stays
        c.clearUnpinned(); c.clearAll(); assertTrue(c.visible(0).isEmpty())
    }

    // ---- voice --------------------------------------------------------------------------------------------------
    @Test fun voiceIsHonestAboutSanskrit() {
        val googleLike = setOf("en-US", "en-IN", "hi-IN")
        val sa = VoicePlanner.plan(InputMode.SANSKRIT, googleLike)
        assertEquals("hi-IN", sa.localeTag); assertNotNull(sa.notice); assertTrue(sa.notice!!.contains("Sanskrit"))
        val native = VoicePlanner.plan(InputMode.SANSKRIT, googleLike + "sa-IN")
        assertEquals("sa-IN", native.localeTag); assertNull(native.notice)
        assertEquals("en-IN", VoicePlanner.plan(InputMode.ENGLISH, googleLike).localeTag)
        assertEquals("hi-IN", VoicePlanner.plan(InputMode.HINDI, googleLike).localeTag)
        assertTrue(VoicePlanner.plan(InputMode.IAST, googleLike).convertToIast)
    }

    // ---- text conversion ------------------------------------------------------------------------------------------
    @Test fun wholeTextConversion() {
        val tc = TextConverter()
        assertEquals("नमस्ते मेरा नाम अभिषेक है।", tc.latinToDevanagari("namaste mera naam abhishek hai.", TranslitStyle.HINDI))
        assertEquals("संस्कृतम् धर्मः", tc.iastToDevanagari("saṃskṛtam dharmaḥ"))
        assertEquals("saṃskṛtam dharmaḥ śāntiḥ", tc.devanagariToIast("संस्कृतम् धर्मः शान्तिः"))
        assertEquals("आज I am studying Sanskrit grammar", tc.latinToDevanagari("aaj I am studying Sanskrit grammar", TranslitStyle.HINDI))
        assertEquals("rāma", tc.devanagariToIast("राम"))
        assertEquals("rām", tc.devanagariToIast("राम", keepFinalSchwa = false))
        assertEquals("bhārata || 1", tc.devanagariToIast("भारत ॥ 1").replace("|| ", "|| ").let { it.replace("||", "||") })
    }

    // ---- personal dictionary --------------------------------------------------------------------------------------
    @Test fun personalDictionaryRoundTrips() {
        val u = UserDictionary()
        u.addWord("अभिषेकः"); u.learnWord("लोकः"); u.learnWord("लोकः")
        u.addCustomTransliteration("abhi", "अभिषेक"); u.addShortcut("addr", "१२ गंगा मार्ग")
        u.protectFromCorrection("वेदान्त"); u.recordLanguageChoice("is", true); u.learnPair("मम", "नाम")
        val tsv = u.exportTsv()
        val v = UserDictionary(); assertTrue(v.importTsv(tsv) >= 7)
        assertTrue(v.contains("अभिषेकः")); assertEquals("अभिषेक", v.customFor("abhi")); assertEquals("१२ गंगा मार्ग", v.shortcutFor("addr"))
        assertTrue(v.isProtected("वेदान्त")); assertTrue(v.languagePreference("is") > 0); assertEquals(1, v.nextWords("मम")["नाम"])
        assertEquals(tsv, v.exportTsv())
    }

    @Test fun learnedVsExplicitAndErase() {
        val u = UserDictionary()
        u.learnWord("एकबार"); assertFalse(u.asLexicon().contains("एकबार"))      // seen once: not trusted yet
        u.learnWord("एकबार"); assertTrue(u.asLexicon().contains("एकबार"))
        u.addWord("मेरा शब्द".replace(" ", ""))
        u.clearLearned(); assertFalse(u.contains("एकबार")); assertTrue(u.contains("मेराशब्द"))
        u.clearAll(); assertTrue(u.allWords().isEmpty())
    }

    @Test fun learningTogglePreventsAnyStorage() {
        val u = UserDictionary(learningEnabled = false)
        u.learnWord("गुप्त"); u.learnPair("a", "b"); u.recordLanguageChoice("x", true)
        assertTrue(u.allWords().isEmpty()); assertTrue(u.nextWords("a").isEmpty()); assertEquals(0, u.languagePreference("x"))
    }

    @Test fun importIgnoresGarbage() {
        val u = UserDictionary()
        assertEquals(1, u.importTsv("garbage\nW\tok\t3\t1\nW\tbad\tx\n\n#c\nZ\t1\n"))
        assertTrue(u.contains("ok"))
    }

    // ---- settings ---------------------------------------------------------------------------------------------------
    @Test fun settingsRoundTripAndTolerateCorruption() {
        val s = KeyboardSettings(theme = ThemeChoice.OLED, keyHeight = 1.1f, numberRow = true, handMode = HandMode.LEFT,
            autocorrect = CorrectionLevel.CONSERVATIVE, defaultMode = InputMode.SANSKRIT, haptics = HapticStrength.OFF, scholarMode = true)
        assertEquals(s, KeyboardSettings.fromMap(s.toMap()))
        val bad = KeyboardSettings.fromMap(mapOf("theme" to "NOPE", "keyHeight" to "99", "enabledModes" to "", "longPressMs" to "x", "defaultMode" to "ENGLISH", "enabledModes" to "HINDI"))
        assertEquals(ThemeChoice.SYSTEM, bad.theme); assertEquals(1.25f, bad.keyHeight); assertEquals(360, bad.longPressMs)
        assertEquals(InputMode.HINDI, bad.defaultMode, "default must be one of the enabled modes")
        assertEquals(KeyboardSettings(), KeyboardSettings.fromMap(emptyMap()))
    }

    @Test fun defaultsArePrivateAndSubtle() {
        val d = KeyboardSettings()
        // clipboard history is on so copy/paste works out of the box; its safety lives in the filters, memory-only storage and expiry
        assertTrue(d.clipboardHistory); assertFalse(d.keySound); assertEquals(HapticStrength.LIGHT, d.haptics)
        assertEquals(ThemeChoice.SYSTEM, d.theme); assertTrue(d.learnFromTyping)
    }

    @Test fun schemaCoversEveryCategoryAndRealKeys() {
        val keys = KeyboardSettings().toMap().keys
        for (cat in SettingsSchema.categories) assertTrue(SettingsSchema.items.any { it.category == cat }, cat)
        for (i in SettingsSchema.items) if (i.kind != SettingKind.ACTION) assertTrue(i.key in keys, "schema key ${i.key} not in settings")
        assertEquals(SettingsSchema.items.size, SettingsSchema.items.map { it.key }.toSet().size)
    }

    @Test fun settingsMapToSessionAndLayout() {
        val s = KeyboardSettings(defaultMode = InputMode.SANSKRIT, predictions = false, keyHeight = 1.2f, numberRow = true)
        assertEquals(InputMode.SANSKRIT, s.toSession().mode); assertFalse(s.toSession().predictions)
        assertEquals(1.2f, s.toLayoutPrefs().heightScale); assertTrue(s.toLayoutPrefs().numberRow)
    }

    // ---- themes -----------------------------------------------------------------------------------------------------
    @Test fun everyThemeMeetsWcagContrast() {
        for (p in Themes.all) {
            assertTrue(Themes.contrast(p.label, p.key) >= 7.0, "${p.name} key label ${Themes.contrast(p.label, p.key)}")
            assertTrue(Themes.contrast(p.label, p.functionKey) >= 4.5, "${p.name} function label")
            assertTrue(Themes.contrast(p.label, p.keyPressed) >= 4.5, "${p.name} pressed")
            assertTrue(Themes.contrast(p.secondaryLabel, p.key) >= 4.5, "${p.name} secondary")
            assertTrue(Themes.contrast(p.label, p.stripBackground) >= 7.0, "${p.name} strip")
            assertTrue(Themes.contrast(p.onAccent, p.accent) >= 4.5, "${p.name} accent")
        }
        assertTrue(Themes.contrast(Themes.highContrast.label, Themes.highContrast.key) >= 21.0 - 0.01)
    }

    @Test fun themeResolution() {
        assertEquals(Themes.dark, Themes.resolve(ThemeChoice.SYSTEM, true)); assertEquals(Themes.light, Themes.resolve(ThemeChoice.SYSTEM, false))
        assertEquals(Themes.oled, Themes.resolve(ThemeChoice.OLED, false))
    }

    @Test fun recentListIsMruAndBounded() {
        val r = RecentList(3); r.use("a"); r.use("b"); r.use("c"); r.use("a"); r.use("d")
        assertEquals(listOf("d", "a", "c"), r.all())
    }
}
